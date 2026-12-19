package com.secretworld.auto.feature.car

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.voice.ModelCatalog
import com.secretworld.auto.feature.voice.ModelStore
import com.secretworld.auto.feature.voice.OnDeviceVoiceInput
import com.secretworld.auto.feature.voice.VoiceInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Escuchar en el coche **sin tocar nada**: «Sícret, ¿qué hay cerca?».
 *
 * Es la misma escucha de Pleos ([OnDeviceVoiceInput]): un detector de voz corta
 * cada frase, el reconocedor del teléfono la escribe sin red y solo se atiende
 * la que empieza por la palabra de activación ([com.secretworld.auto.domain.WakeWord]).
 * El audio sale del micrófono del teléfono, con Secret World en pantalla
 * ([watch]) o detrás, con el navegador delante, gracias a [ListeningService].
 *
 * Mientras los modelos de escucha no están —la primera vez se instalan desde el
 * propio APK, unos segundos—, el micrófono de la pantalla usa el reconocedor del
 * sistema, el del asistente de Google.
 */
class CarVoice(
    context: Context,
    private val language: VoiceLanguage,
    private val scope: CoroutineScope,
    /** Si sigue oyendo desde detrás, con su notificación. En el móvil, solo con la app delante. */
    private val background: Boolean = true,
) {

    // La de la app, no la de la pantalla: la escucha sigue con la app cerrada en el coche.
    private val carContext = context.applicationContext

    private val models = ModelStore(carContext)

    /**
     * Siempre con el micrófono del teléfono. El del coche (CarAudioRecord) es
     * para una frase tras tocar un botón: mientras está abierto, Android Auto
     * tapa la pantalla con su burbuja de «escuchando», y abierto todo el viaje
     * la app parecía colgada. Además, en el simulador llegaba casi sin señal.
     */
    private val input = OnDeviceVoiceInput(carContext, models, language)

    /** Lo oído, en todas sus lecturas. Una lista vacía es la palabra a secas. */
    var onHeard: (List<String>) -> Unit = {}

    /** Si Secret World está en la pantalla del coche: decide de qué micrófono se escucha. */
    @Volatile
    private var visible = false

    /** Si se escucha también desde detrás, con el micrófono del teléfono. */
    private val behind: Boolean get() = background && ListeningService.running
    private var recognizer: SpeechRecognizer? = null

    val hasPermission: Boolean
        get() = carContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Si la escucha sin manos está lista: modelos instalados y cargados. */
    val handsFree: Boolean get() = input.loaded

    private val _ready = MutableStateFlow(false)

    /** Lo mismo, para enseñarlo: cambia al acabar de cargar los modelos. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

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
            _ready.value = ready
            if (ready && (visible || behind)) input.listen(direct = false)
        }
    }

    /**
     * Secret World está en pantalla: se vigila. Se llama al conectar, así que es
     * también cuando se puede arrancar el servicio que deja seguir oyendo desde
     * detrás.
     */
    fun watch() {
        visible = true
        if (!hasPermission) return
        if (background && !behind) ListeningService.start(carContext)
        restart()
    }

    /**
     * Secret World deja la pantalla —Google Maps delante—: se sigue vigilando si
     * el servicio lo permite. Si no, se suelta.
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
        if (background) ListeningService.stop(carContext)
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

        const val MAX_READINGS = 5
    }
}
