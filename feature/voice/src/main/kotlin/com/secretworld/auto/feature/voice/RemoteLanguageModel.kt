package com.secretworld.auto.feature.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.secretworld.auto.domain.LanguageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Un modelo de lenguaje que la app puede cargar, preparar y soltar.
 *
 * Lo cumplen Gemma 3 en el propio proceso ([GemmaLanguageModel]) y Gemma 4 en
 * el suyo ([RemoteLanguageModel]); la app no necesita saber cuál tiene.
 */
interface OnDeviceLanguageModel : LanguageModel {
    /** Para el registro y la pantalla de estado. */
    val name: String

    /** Carga el modelo. Cuesta segundos o un minuto; se llama una vez, en segundo plano. */
    suspend fun load(): Result<Unit>

    /** Deja el prefijo procesado antes de la primera orden. */
    suspend fun warm(prefix: String)

    /** Suelta el modelo. Es lo que más memoria ocupa de la app. */
    fun release()
}

/**
 * Gemma 4, que vive en el proceso `:llm` ([LanguageModelService]), visto desde
 * la app como cualquier otro [LanguageModel].
 *
 * Si el proceso muere —el sistema lo mató por memoria, o el código nativo se
 * cayó—, el sistema lo vuelve a levantar y vuelve a cargar. A la segunda muerte
 * se deja: cargar 2,6 GB para volver a caer es peor que entender solo con la
 * gramática, que sigue atendiendo mientras tanto.
 */
class RemoteLanguageModel(context: Context) : OnDeviceLanguageModel {

    private val context = context.applicationContext

    override val name = "gemma 4 e2b"

    @Volatile
    private var remote: ILanguageModel? = null

    @Volatile
    private var bound = false

    @Volatile
    private var deaths = 0

    @Volatile
    private var gaveUp = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = ILanguageModel.Stub.asInterface(service)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remote = null
            deaths++
            Log.w(TAG, "el proceso del LLM murió ($deaths)")
            if (deaths >= MAX_DEATHS) {
                gaveUp = true
                release()
            }
        }
    }

    private fun state(): Int? = remote?.let { runCatching { it.state() }.getOrNull() }

    override val ready: Boolean get() = state() == LanguageModelService.READY

    override val failed: Boolean get() = gaveUp || state() == LanguageModelService.FAILED

    override suspend fun load(): Result<Unit> {
        if (!bound) {
            bound = context.bindService(Intent(context, LanguageModelService::class.java), connection, Context.BIND_AUTO_CREATE)
            if (!bound) return Result.failure(IllegalStateException("no se pudo conectar con el proceso del LLM"))
        }
        val started = System.nanoTime()
        // Cargar son de segundos a un minuto; mientras, la gramática atiende.
        val outcome = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
            var now = state()
            while (!gaveUp && now != LanguageModelService.READY && now != LanguageModelService.FAILED) {
                delay(POLL_MS)
                now = state()
            }
            now == LanguageModelService.READY
        }
        return if (outcome == true) {
            val ms = (System.nanoTime() - started) / 1_000_000
            Log.i(TAG, "Gemma 4 listo en $ms ms")
            VoiceTiming.ready("IA cargada", ms)
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("Gemma 4 no cargó"))
        }
    }

    override suspend fun warm(prefix: String) {
        withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            runCatching { remote?.warm(prefix) }
                .onSuccess { VoiceTiming.ready("IA lista", (System.nanoTime() - started) / 1_000_000) }
                .onFailure { Log.w(TAG, "no se pudo preparar el prefijo", it) }
        }
    }

    /**
     * La llamada al otro proceso bloquea su hilo y no se puede interrumpir: si
     * se hiciera aquí mismo, quien espera con un plazo
     * ([com.secretworld.auto.domain.LayeredIntentResolver]) esperaría igual
     * hasta el final. Va aparte, y lo que se cancela es la espera; al
     * cancelarla se le pide al modelo que corte.
     */
    override suspend fun complete(prefix: String, request: String, singleLine: Boolean, stopAt: Char?): String {
        val model = remote ?: error("el proceso del LLM no está conectado")
        val call = calls.async { model.complete(prefix, request, singleLine, stopAt?.toString().orEmpty()) }
        try {
            return call.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { model.cancel() }
            throw e
        }
    }

    private val calls = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    override fun release() {
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
        remote = null
    }

    private companion object {
        const val TAG = "SWVoiceLlm"
        const val MAX_DEATHS = 2
        const val POLL_MS = 500L
        /** Sin caché de pesos, en el emulador cargó en 55-60 s. */
        const val LOAD_TIMEOUT_MS = 5 * 60_000L
    }
}

/**
 * Una sola conexión con el proceso de Gemma 4 para toda la app: la actividad
 * se rehace al cambiar de idioma, y cargar otra vez son casi tres gigas.
 */
object SharedRemoteLanguageModel {
    private var instance: RemoteLanguageModel? = null

    @Synchronized
    fun get(context: Context): RemoteLanguageModel =
        instance ?: RemoteLanguageModel(context).also { instance = it }
}
