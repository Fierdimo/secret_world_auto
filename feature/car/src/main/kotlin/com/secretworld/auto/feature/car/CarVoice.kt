package com.secretworld.auto.feature.car

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.media.CarAudioRecord
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.voice.ModelCatalog
import com.secretworld.auto.feature.voice.ModelStore
import com.secretworld.auto.feature.voice.OnDeviceVoiceInput
import com.secretworld.auto.feature.voice.VoiceInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Escuchar en el coche **sin tocar nada**: «Sícret, ¿qué hay cerca?».
 *
 * Es la misma escucha de Pleos ([OnDeviceVoiceInput]): un detector de voz corta
 * cada frase, el reconocedor del teléfono la escribe sin red y solo se atiende
 * la que empieza por la palabra de activación ([com.secretworld.auto.domain.WakeWord]).
 * Lo único distinto es **de dónde sale el audio**: del micrófono del coche
 * ([CarAudioRecord], API 5 del coche), que es el que oye al conductor. Con un
 * coche más antiguo, del teléfono.
 *
 * Android Auto solo da el micrófono del coche a la app que está en pantalla:
 * se vigila mientras Secret World se ve ([watch]) y se para al salir ([unwatch]).
 * Con el navegador delante, por ahora, se le habla tocando el micrófono.
 *
 * Mientras los modelos de escucha no están —la primera vez se instalan desde el
 * propio APK, unos segundos—, el micrófono de la pantalla usa el reconocedor del
 * sistema, el del asistente de Google.
 */
class CarVoice(
    private val carContext: CarContext,
    private val language: VoiceLanguage,
    private val scope: CoroutineScope,
) {

    private val models = ModelStore(carContext)

    private val input = OnDeviceVoiceInput(carContext, models, language).apply {
        externalMic = ::carMic
    }

    /** Lo oído, en todas sus lecturas. Una lista vacía es la palabra a secas. */
    var onHeard: (List<String>) -> Unit = {}

    /** Si Secret World está en la pantalla del coche: decide de qué micrófono se escucha. */
    @Volatile
    private var visible = false

    /** Si se escucha también desde detrás, con el micrófono del teléfono. */
    private val behind: Boolean get() = ListeningService.running
    private var recognizer: SpeechRecognizer? = null

    val hasPermission: Boolean
        get() = carContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Si la escucha sin manos está lista: modelos instalados y cargados. */
    val handsFree: Boolean get() = input.loaded

    init {
        scope.launch {
            input.state.collect { state ->
                if (state !is VoiceInput.State.Heard) return@collect
                input.acknowledge()
                onHeard(if (state.text.isBlank()) emptyList() else listOf(state.text) + state.alternatives)
            }
        }
    }

    /** Instala y carga los modelos de escucha. La primera vez, unos segundos. */
    fun prepare() {
        scope.launch {
            val ready = withContext(Dispatchers.IO) {
                val packs = models.listening(language) + ModelCatalog.DENOISER
                val failed = models.installBundled(packs)
                if (failed.isNotEmpty()) Log.w(TAG, "modelos sin instalar: ${failed.map { it.id }}")
                input.load().onFailure { Log.w(TAG, "escucha sin manos no disponible: $it") }.isSuccess
            }
            Log.i(TAG, "escucha sin manos: ${if (ready) "lista" else "no disponible"}")
            if (ready && (visible || behind)) input.listen(direct = false)
        }
    }

    /**
     * Secret World está en pantalla: se vigila con el micrófono del coche. Se
     * llama al conectar, así que es también cuando se puede arrancar el
     * servicio que deja seguir oyendo desde detrás.
     */
    fun watch() {
        visible = true
        if (!hasPermission) return
        if (!behind) ListeningService.start(carContext)
        restart()
    }

    /**
     * Secret World deja la pantalla —Google Maps delante—: se sigue vigilando,
     * con el micrófono del teléfono, si el servicio lo permite. Si no, se suelta.
     */
    fun unwatch() {
        visible = false
        stopRecognizer()
        if (behind) restart() else input.stopListening()
    }

    /** Vuelve a abrir el micrófono: el de dónde se decide al abrirlo. */
    private fun restart() {
        if (!input.loaded) return
        input.stopListening()
        input.listen(direct = false)
    }

    /** La app habla: no se escucha a sí misma. */
    fun speaking(now: Boolean) {
        input.speaking = now
    }

    /** Escuchar ya, sin palabra de activación: el botón, o una pregunta de la app. */
    fun listenNow() {
        if (!hasPermission) return
        if (input.loaded) {
            input.listenForAnswer()
            return
        }
        recognize()
    }

    fun release() {
        visible = false
        stopRecognizer()
        input.release()
        ListeningService.stop(carContext)
    }

    /** El micrófono del coche, o `null` para usar el del teléfono. */
    private fun carMic(): OnDeviceVoiceInput.Mic? {
        // Con la app detrás, el coche no le da su micrófono: el del teléfono.
        if (!visible || carContext.carAppApiLevel < CAR_AUDIO_API) return null
        val record = CarAudioRecord.create(carContext)
        record.startRecording()
        return object : OnDeviceVoiceInput.Mic {
            override val name = "coche"
            private val bytes = ByteArray(CarAudioRecord.AUDIO_CONTENT_BUFFER_SIZE)

            override fun read(pcm: ShortArray): Int {
                val want = minOf(bytes.size, pcm.size * 2)
                val n = record.read(bytes, 0, want)
                if (n <= 0) return n
                // PCM de 16 bits, little-endian.
                for (i in 0 until n / 2) {
                    pcm[i] = ((bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
                }
                return n / 2
            }

            override fun close() {
                runCatching { record.stopRecording() }
            }
        }
    }

    /** Sin modelos todavía: una frase con el reconocedor del sistema. */
    private fun recognize() {
        stopRecognizer()
        if (!SpeechRecognizer.isRecognitionAvailable(carContext)) return
        val speech = SpeechRecognizer.createSpeechRecognizer(carContext)
        recognizer = speech
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val readings = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    .map(String::trim).filter(String::isNotEmpty)
                Log.i(TAG, "oído (sistema): $readings")
                stopRecognizer()
                if (readings.isNotEmpty()) onHeard(readings)
            }

            override fun onError(error: Int) {
                Log.w(TAG, "reconocedor del sistema: error $error")
                stopRecognizer()
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val phone = Locale.getDefault()
        speech.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (phone.language == language.code) phone.toLanguageTag() else language.code)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_READINGS),
        )
    }

    private fun stopRecognizer() {
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
    }

    private companion object {
        const val TAG = "SWCarVoice"

        /** El micrófono del coche, desde la API 5. */
        const val CAR_AUDIO_API = 5

        const val MAX_READINGS = 5
    }
}
