package com.secretworld.auto.feature.voice

import android.content.Context
import android.util.Log
import com.secretworld.auto.domain.NarrationPrefetcher
import com.secretworld.auto.domain.NarrationTextSource
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Une las piezas que hasta ahora funcionaban por separado: instalar la voz,
 * sintetizar por delante, y **sonar**.
 *
 * Todo el estado sale por [state] para que la pantalla pueda decir la verdad en
 * cada momento en lugar de fingir que algo ocurre.
 */
class NarrationController(
    context: Context,
    private val textSource: NarrationTextSource,
    private val scope: CoroutineScope,
    private val language: VoiceLanguage = VoiceLanguage.ENGLISH,
    /**
     * La voz de la plataforma, si la hay: habla ella misma. Entonces no se
     * sintetiza ni se guarda nada, y el motor propio ni se carga.
     */
    private val speaker: LiveSpeaker? = null,
) {

    sealed interface State {
        data object Idle : State
        data class InstallingVoice(val percent: Int) : State
        data class Synthesizing(val placeName: String) : State
        data class Playing(val placeName: String, val durationMs: Int) : State
        /** Una respuesta del asistente, no un lugar del catálogo. */
        data class Speaking(val text: String, val preparing: Boolean) : State
        data class Failed(val reason: String) : State
    }

    /**
     * Respuestas ya sintetizadas, por texto. Las frases del asistente son pocas y
     * se repiten —"Yes?", "Stopped."—, y sintetizarlas cada vez es lo que hace
     * que conteste con medio segundo de retraso. Se sintetizan una vez y se
     * reproducen al instante.
     */
    private val replies = File(context.cacheDir, "replies-2").apply { mkdirs() }.also { File(context.cacheDir, "replies").deleteRecursively() }

    private val installer = VoiceInstaller(context)
    // Perezosos: con la voz de la plataforma no se llegan a crear, y así no se
    // cargan los motores nativos, que en esa versión ni van en el APK.
    private val synthesizer by lazy { PiperSpeechSynthesizer(installer) }
    private val store = DiskNarrationStore(context.filesDir)
    private val player = NarrationPlayer(context)

    private val prefetcher by lazy {
        NarrationPrefetcher(
        store = store,
        synthesizer = synthesizer,
        textSource = textSource,
        budgetBytes = 30L * 1024 * 1024,
        lookahead = 2,
        )
    }

    /** Evita que varias recomposiciones disparen prefetches simultaneos. */
    private val prefetching = AtomicBoolean(false)

    /**
     * Ultima cola conocida. Sin esto, el primer `prefetch` llega antes de que la
     * voz este instalada, sale por la puerta de atras y **nadie lo vuelve a
     * intentar**: la app se queda sin narraciones preparadas hasta que el usuario
     * pulsa algo.
     */
    @Volatile
    private var lastQueue: List<Place> = emptyList()

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    val voiceInstalled: Boolean get() = speaker != null || installer.isInstalled(language)

    private val _silent = MutableStateFlow(speaker?.available == false)

    /**
     * Sin voz: la de la plataforma no está o no habla este idioma —en la v2.1.5
     * de Pleos solo hablaba coreano—. Entonces no se intenta hablar: las
     * respuestas quedan escritas y la app se usa tocando. No es un error que
     * enseñar en cada frase.
     */
    val silent: StateFlow<Boolean> = _silent.asStateFlow()

    /**
     * Comprueba al arrancar si la voz de la plataforma habla de verdad, diciendo
     * [text]. Esperar a la primera respuesta era descubrirlo tarde: entretanto
     * se escuchaba y se prometían respuestas que nunca iban a sonar.
     *
     * Varios intentos: recién arrancado, Pleos tarda minutos en preparar sus
     * modelos, y darla por muda al primero dejaba la sesión entera sin voz.
     */
    fun probe(text: String) {
        val live = speaker ?: return
        if (_silent.value) return
        scope.launch {
            repeat(PROBE_ATTEMPTS) { attempt ->
                if (live.speak(text, language)) return@launch
                Log.w(TAG, "la voz de la plataforma no habla (intento ${attempt + 1})")
                if (attempt < PROBE_ATTEMPTS - 1) delay(PROBE_PAUSE_MS)
            }
            Log.w(TAG, "la voz de la plataforma no habla: sin voz, se usa tocando")
            _silent.value = true
        }
    }

    /** Si habla la voz de la plataforma, que puede resultar no hablar el idioma. */
    val speaksLive: Boolean get() = speaker != null

    /** Instala la voz si falta. Idempotente. */
    fun ensureVoice() {
        if (speaker != null || installer.isInstalled(language)) return
        scope.launch(Dispatchers.IO) {
            // El avance de verdad, fase a fase: antes saltaba a 100 % al empezar a
            // descomprimir y se quedaba ahí veinte segundos.
            installer.install(language, onFraction = { f -> _state.value = State.InstallingVoice((f * 100).toInt().coerceAtMost(99)) }) { progress ->
                when (progress) {
                    is VoiceInstaller.Progress.Downloading,
                    VoiceInstaller.Progress.Verifying,
                    VoiceInstaller.Progress.Extracting -> Unit
                    is VoiceInstaller.Progress.Done -> {
                        // Voz nueva: lo sintetizado con la anterior sonaría
                        // con otra voz. Se tira y se vuelve a preparar.
                        store.clear()
                        replies.listFiles()?.forEach { it.delete() }
                        _state.value = State.Idle
                        // Ya hay voz: preparar lo que estuviera esperando.
                        prefetch(lastQueue)
                    }
                    is VoiceInstaller.Progress.Failed ->
                        _state.value = State.Failed(progress.reason)
                }
            }
        }
    }

    /** Prepara por delante los siguientes lugares de la cola. */
    fun prefetch(places: List<Place>) {
        // Con la voz de la plataforma no hay nada que guardar por delante.
        if (speaker != null) return
        // Lo que habría que traducir no se prepara por delante: traducir ocupa
        // el modelo y el procesador decenas de segundos, y la voz se arrastraba
        // sin que nadie hubiera pedido nada. Se traduce cuando se pide, avisando.
        val queue = places.filterNot { textSource.needsTranslation(it, language) }
        if (queue.isEmpty()) return
        lastQueue = queue
        if (!installer.isInstalled(language)) return
        // Primero lo que hay que poder decir ya: con dos narraciones enteras
        // por delante, las respuestas fijas tardaron 50 s en estar en vez de 7.
        // Al terminar ellas se vuelve a pedir esto.
        if (!_warm.value) return
        if (!prefetching.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                val report = prefetcher.prefetch(queue, language)
                if (report.synthesized.isNotEmpty()) {
                    Log.i(TAG, "preparado por delante: ${report.synthesized.joinToString()}")
                }
            } finally {
                prefetching.set(false)
            }
        }
    }

    /** Si contar [place] exige traducirlo antes. */
    fun needsTranslation(place: Place): Boolean = textSource.needsTranslation(place, language)

    /** Si la narración de [place] ya está sintetizada y suena al instante. */
    fun isPrepared(place: Place): Boolean = speaker == null && store.has(place.id, language)

    /**
     * Narra [place]. Si ya estaba sintetizado suena al instante; si no, se
     * sintetiza **por frases** y la primera suena en cuanto está: una
     * narración de un minuto tardaba veinte segundos en empezar.
     */
    fun listen(place: Place) {
        Log.i(TAG, "listen: ${place.id} ${place.name}")
        saying?.cancel()
        if (_silent.value) return
        speaker?.let { live ->
            // Lo de antes se calla ya, y se avisa de que se prepara: traer el texto
            // (o traducirlo) tarda, y sin aviso parecía que el botón no hacía nada.
            live.stop()
            _state.value = State.Synthesizing(place.name)
            saying = scope.launch(Dispatchers.IO) {
                val text = textSource.textFor(place, language)
                if (text.isNullOrBlank()) {
                    _state.value = State.Failed("no hay texto para ${place.name}")
                    return@launch
                }
                _state.value = State.Playing(place.name, durationMs = 0)
                speakLive(live, text)
                _state.value = State.Idle
            }
            return
        }
        saying = scope.launch(Dispatchers.IO) {
            if (!installer.isInstalled(language)) {
                _state.value = State.Failed("todavia no hay voz instalada")
                return@launch
            }
            val path = store.pathFor(place.id, language)
            if (store.has(place.id, language)) {
                store.touch(place.id, language)
                withContext(Dispatchers.Main) {
                    val duration = player.play(File(path)) { _state.value = State.Idle }
                    _state.value = if (duration != null) {
                        State.Playing(place.name, duration)
                    } else {
                        State.Failed("no se pudo reproducir")
                    }
                }
                return@launch
            }

            _state.value = State.Synthesizing(place.name)
            val text = textSource.textFor(place, language)
            if (text.isNullOrBlank()) {
                _state.value = State.Failed("no hay texto para ${place.name}")
                return@launch
            }
            withContext(Dispatchers.Main) { player.stop() }
            val parts = sentences(text)
            val played = mutableListOf<File>()
            var next = async { synthesizeReply(parts[0], announce = false) }
            for (index in parts.indices) {
                val file = next.await() ?: run {
                    _state.value = State.Failed("fallo al sintetizar")
                    return@launch
                }
                if (index + 1 < parts.size) next = async { synthesizeReply(parts[index + 1], announce = false) }
                _state.value = State.Playing(place.name, durationMs = 0)
                if (!playAndAwait(file)) {
                    _state.value = State.Failed("no se pudo reproducir")
                    return@launch
                }
                played += file
            }
            _state.value = State.Idle
            // Para la próxima vez, entera y en la caché de narraciones: lo que ya
            // sonó, unido. Volver a sintetizarla ocupaba el motor más de un minuto.
            runCatching { Wav.join(played, File(path)) }.onFailure { Log.w(TAG, "no se pudo guardar ${place.id}", it) }
        }
    }

    /**
     * Dice [text] con la misma voz que narra.
     *
     * Es lo que permite **contestar** a una orden hablada y no solo obedecerla en
     * silencio: "hay tres sitios cerca", "eso todavía no lo sé hacer". El motor es
     * el mismo de la narración, así que una respuesta no depende de la red ni de
     * que Pleos publique su `TTS_SERVICE`.
     *
     * Se corta lo que hubiera sonando **antes** de sintetizar: el fichero de
     * respuesta es único y reescribirlo mientras se reproduce es pedir un chasquido.
     */
    fun say(text: String, onDone: (() -> Unit)? = null) {
        saying?.cancel()
        // Sin voz, lo que viene después de hablar sigue pasando.
        if (_silent.value) {
            scope.launch(Dispatchers.Main) { onDone?.invoke() }
            return
        }
        speaker?.let { live ->
            saying = scope.launch(Dispatchers.IO) {
                _state.value = State.Speaking(text, preparing = false)
                speakLive(live, text)
                _state.value = State.Idle
                withContext(Dispatchers.Main) { onDone?.invoke() }
            }
            return
        }
        saying = scope.launch(Dispatchers.IO) {
            if (!installer.isInstalled(language)) {
                _state.value = State.Failed("todavia no hay voz instalada")
                return@launch
            }
            withContext(Dispatchers.Main) { player.stop() }

            // Por frases, no de una vez. Medido: una respuesta de once segundos
            // tardaba siete en sintetizarse antes de sonar. Así la primera frase
            // suena en cuanto está y las demás se preparan mientras tanto.
            val parts = sentences(text)
            var next = async { synthesizeReply(parts[0], announce = true) }
            for (index in parts.indices) {
                val file = next.await()
                if (file == null) {
                    _state.value = State.Failed("fallo al sintetizar")
                    return@launch
                }
                if (index + 1 < parts.size) next = async { synthesizeReply(parts[index + 1], announce = false) }
                _state.value = State.Speaking(text, preparing = false)
                if (index == 0) VoiceTiming.startedSpeaking()
                val played = playAndAwait(file)
                if (!played) {
                    _state.value = State.Failed("no se pudo reproducir")
                    return@launch
                }
            }
            _state.value = State.Idle
            // Lo que haya que hacer **después** de hablar —abrir el turno, por
            // ejemplo— va aquí y no antes: abrir el micrófono mientras suena la
            // respuesta es transcribirse a uno mismo.
            withContext(Dispatchers.Main) { onDone?.invoke() }
        }
    }

    /** Con la voz de la plataforma, frase a frase: así "para" corta enseguida. */
    private suspend fun speakLive(live: LiveSpeaker, text: String) {
        try {
            for (sentence in sentences(text)) {
                // Un tropiezo se repite; dos seguidos son que no hay voz.
                if (!live.speak(sentence, language) && !live.speak(sentence, language)) {
                    Log.w(TAG, "la voz de la plataforma no pudo decir: «$sentence»: sin voz, se usa tocando")
                    _silent.value = true
                    break
                }
            }
        } catch (e: CancellationException) {
            live.stop()
            throw e
        }
    }

    /** La frase en curso, para poder cortarla si llega otra o un "para". */
    private var saying: Job? = null

    /**
     * Sintetiza una frase a la caché de respuestas, o la toma de ella. Solo la
     * primera [announce] que se está preparando: las siguientes se preparan
     * mientras suena la anterior, y avisarlo escondía la tarjeta con el botón
     * de parar durante toda la narración.
     */
    private fun synthesizeReply(sentence: String, announce: Boolean): File? {
        val file = replyFile(sentence)
        if (file.isFile) return file
        if (announce) _state.value = State.Speaking(sentence, preparing = true)
        return runCatching { synthesizer.synthesizeToFile(sentence, language, file.absolutePath) }
            .map { file }
            .onFailure { file.delete() }
            .getOrNull()
    }

    /** Reproduce y espera a que termine. `false` si no llegó a sonar. */
    private suspend fun playAndAwait(file: File): Boolean {
        val finished = CompletableDeferred<Unit>()
        val started = withContext(Dispatchers.Main) {
            player.play(file) { finished.complete(Unit) } != null
        }
        if (!started) return false
        try {
            finished.await()
        } catch (e: CancellationException) {
            withContext(Dispatchers.Main + NonCancellable) { player.stop() }
            throw e
        }
        return true
    }

    /**
     * Parte un texto en frases que se puedan sintetizar por separado. Corta en
     * puntuación fuerte y en punto y coma, que es como se enumera; no corta
     * en comas, que dejarían trozos sin sentido para la prosodia.
     */
    private fun sentences(text: String): List<String> =
        // También tras los dos puntos: «A tu alrededor:» suena mientras se prepara la lista.
        text.split(Regex("(?<=[.!?;:])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(text) }

    /**
     * Sintetiza por adelantado las frases fijas del asistente, para que la
     * primera vez que hagan falta ya estén. Se llama cuando la voz está instalada.
     */
    private val _warm = MutableStateFlow(false)

    /** Si la voz está cargada y las respuestas fijas, preparadas: hablar ya no espera a nada. */
    val warm: StateFlow<Boolean> = _warm.asStateFlow()

    /**
     * Prepara [texts] —lo que tiene que sonar al instante desde el principio— y,
     * con la voz ya lista, [later]: respuestas habituales que conviene tener,
     * pero que no deben retrasar las primeras.
     */
    fun prewarm(texts: List<String>, later: List<String> = emptyList()) {
        // La voz de la plataforma no se prepara aquí: está lista en cuanto existe.
        if (speaker != null) {
            _warm.value = true
            return
        }
        if (!installer.isInstalled(language)) return
        scope.launch(Dispatchers.IO) {
            // La voz, cargada ya: la primera frase que no esté preparada no
            // debe pagar además la carga del modelo.
            runCatching { synthesizer.warm(language) }
            texts.flatMap { sentences(it) }.distinct().forEach { sentence ->
                val file = replyFile(sentence)
                if (file.isFile) return@forEach
                runCatching { synthesizer.synthesizeToFile(sentence, language, file.absolutePath) }
                    .onFailure { file.delete() }
            }
            Log.i(TAG, "respuestas fijas preparadas: ${texts.size}")
            VoiceTiming.ready("voz")
            _warm.value = true
            later.flatMap { sentences(it) }.distinct().forEach { sentence ->
                val file = replyFile(sentence)
                if (file.isFile) return@forEach
                runCatching { synthesizer.synthesizeToFile(sentence, language, file.absolutePath) }
                    .onFailure { file.delete() }
            }
            prefetch(lastQueue)
        }
    }

    private fun replyFile(text: String): File {
        val digest = java.security.MessageDigest.getInstance("SHA-1")
            .digest("${language.code}:$text".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(replies, "$digest.wav")
    }

    fun stop() {
        saying?.cancel()
        speaker?.stop()
        player.stop()
        _state.value = State.Idle
    }

    /**
     * Suelta la voz al cerrar la actividad. Sin esto, cada vez que se reabre
     * —al cambiar de idioma— se quedaba otro motor de síntesis en memoria.
     */
    fun release() {
        stop()
        if (speaker != null) speaker.release() else synthesizer.release()
    }

    /** Posicion actual de la reproduccion, para que la pantalla no mienta. */
    fun positionMs(): Int = player.positionMs

    val isPlaying: Boolean get() = player.isPlaying

    private companion object {
        /** Intentos de la comprobación de la voz de la plataforma, y lo que se espera entre ellos. */
        const val PROBE_ATTEMPTS = 4
        const val PROBE_PAUSE_MS = 40_000L

        const val TAG = "SWNarration"
    }
}
