package com.secretworld.auto.feature.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * La voz del teléfono: el `TextToSpeech` de Android.
 *
 * Es la voz de Android Auto. Un móvil ya trae voces buenas en los tres idiomas
 * —la de Google, la de Samsung—, así que no hace falta descargar la nuestra.
 * Habla como lo haría un navegador: baja la música mientras dice algo y la deja
 * como estaba al acabar.
 */
class AndroidTtsSpeaker(context: Context) : LiveSpeaker {

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    private val ready = CompletableDeferred<Boolean>()

    /** `null` mientras el motor arranca; después, si arrancó. */
    @Volatile
    private var started: Boolean? = null
    private val tts = TextToSpeech(context.applicationContext) { status ->
        started = status == TextToSpeech.SUCCESS
        ready.complete(started == true)
    }.apply { setAudioAttributes(attributes) }

    /** Lo que se está diciendo, por id, para avisar a quien espera cuando acaba. */
    private val waiting = mutableMapOf<String, (Boolean) -> Unit>()

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) = finish(utteranceId, true)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finish(utteranceId, false)
            override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId, false)
            override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId, false)
        })
    }

    override val available: Boolean
        get() = started != false

    override suspend fun speak(text: String, language: VoiceLanguage): Boolean {
        if (!ready.await()) return false
        val locale = Locale.forLanguageTag(language.code)
        val supported = tts.setLanguage(locale)
        if (supported == TextToSpeech.LANG_MISSING_DATA || supported == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "el teléfono no tiene voz en ${language.code}")
            return false
        }
        audio.requestAudioFocus(focus)
        try {
            return suspendCancellableCoroutine { done ->
                val id = UUID.randomUUID().toString()
                synchronized(waiting) { waiting[id] = { ok -> if (done.isActive) done.resume(ok) } }
                done.invokeOnCancellation { tts.stop() }
                if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id) != TextToSpeech.SUCCESS) finish(id, false)
            }
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
    }

    private fun finish(id: String, ok: Boolean) {
        val callback = synchronized(waiting) { waiting.remove(id) } ?: return
        callback(ok)
    }

    override fun stop() {
        tts.stop()
        val pending = synchronized(waiting) { waiting.values.toList().also { waiting.clear() } }
        pending.forEach { it(false) }
    }

    override fun release() {
        stop()
        tts.shutdown()
    }

    private companion object {
        const val TAG = "SWTts"
    }
}
