package com.secretworld.auto.phone

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.secretworld.auto.core.data.PlaceNotes
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceReader
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarLaunch
import com.secretworld.auto.feature.car.CarSettings
import com.secretworld.auto.feature.voice.Gemma4Download
import com.secretworld.auto.feature.voice.RemoteLanguageModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Gemma 4 leyendo las fichas, si está en el teléfono y no se ha apagado en los
 * ajustes. Sin él, nada espera ni falta. Lo leído se guarda: cada lugar, una vez.
 */
internal class Reading(private val context: Context, private val scope: CoroutineScope, private val language: VoiceLanguage) {

    private val notes = PlaceNotes(context)
    // Una conexión propia al mismo proceso: soltarla no se lo quita al coche.
    private val model = RemoteLanguageModel(context)
    private val reader = PlaceReader(model)
    private var closing: Job? = null
    /** De uno en uno: dos pantallas pedían a la vez el mismo lugar y se leía dos veces. */
    private val turn = Mutex()
    private val facts = mutableStateMapOf<String, String>()

    private val available: Boolean
        get() = CarSettings.understanding(context).value && Gemma4Download.state(context).value == Gemma4Download.State.Installed

    /** El dato curioso de un lugar, si ya se leyó. */
    fun fact(place: Place): String? =
        (facts[place.id] ?: notes.fact(place.id, language)?.also { facts[place.id] = it })?.ifEmpty { null }

    /** Los que no son para niños, de lo leído hasta ahora. */
    fun unfit(): Set<String> = notes.unfit()

    /** Lo va cargando: tarda, y así está cuando haga falta. */
    fun prepare() {
        scope.launch { open() }
    }

    /** Lee los que falten, uno a uno; [fact] los va teniendo. */
    suspend fun learn(places: List<Place>) {
        for (place in places) {
            if (notes.fact(place.id, language) != null) continue
            turn.withLock {
                if (notes.fact(place.id, language) != null) return@withLock
                val found = ask("dato") { reader.fact(place, language) } ?: return
                val text = found.getOrNull().orEmpty()
                notes.fact(place.id, language, text)
                facts[place.id] = text
            }
        }
    }

    /** Si un lugar no es para niños pequeños. Sin modelo, o si no lo sabe, vale. */
    suspend fun unfit(place: Place): Boolean = turn.withLock {
        notes.unfit(place.id)?.let { return it }
        val unfit = ask("niños") { reader.unfitForChildren(place) }?.getOrNull() ?: return false
        notes.unfit(place.id, unfit)
        unfit
    }

    /**
     * `null` si no hay modelo o falló: lo que falte se lee otro día. Tampoco con el
     * coche conectado: el modelo es uno, y allí hace falta para entender la voz.
     */
    private suspend fun <T> ask(what: String, question: suspend () -> T): Result<T>? {
        if (CarLaunch.connected || !open()) return null
        closing?.cancel()
        val started = SystemClock.elapsedRealtime()
        return try {
            Result.success(question()).also { Log.i(TAG, "$what en ${SystemClock.elapsedRealtime() - started} ms") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what: $e")
            null
        } finally {
            closeLater()
        }
    }

    private suspend fun open(): Boolean {
        if (!available) return false
        closing?.cancel()
        // Preguntar si está listo es una llamada a otro proceso.
        val ready = withContext(Dispatchers.IO) { model.ready || model.load().isSuccess }
        closeLater()
        return ready
    }

    /** Son casi 3 GB: sin nada que leer, se sueltan. */
    private fun closeLater() {
        closing?.cancel()
        closing = scope.launch {
            delay(IDLE_MS)
            model.release()
        }
    }

    fun close() = model.release()

    private companion object {
        const val TAG = "SWReading"
        const val IDLE_MS = 90_000L
    }
}
