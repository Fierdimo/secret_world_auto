package com.secretworld.auto.feature.voice

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Gemma 4 en su propio proceso (`:llm`, ver el manifiesto).
 *
 * Son casi 3 GB de RAM en un coche cuya memoria no conocemos. Si el sistema
 * necesita memoria, mata primero al proceso más grande: así es este, y no el
 * de la app con la narración, el viaje y el navegador. Lo mismo si el código
 * nativo se cae: en el emulador lo hizo con SIGILL y con SIGABRT.
 *
 * Empieza a cargar en cuanto alguien se conecta, y deja de existir cuando la
 * app se desconecta ([RemoteLanguageModel.release]).
 */
class LanguageModelService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var state = LOADING

    @Volatile
    private var model: LiteRtLanguageModel? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { load() }
    }

    private suspend fun load() {
        val dir = ModelStore(this).dirFor(ModelCatalog.LLM_GEMMA4)
        if (dir == null) {
            Log.w(TAG, "Gemma 4 no está instalado")
            state = FAILED
            return
        }
        val file = File(dir, ModelCatalog.LLM_GEMMA4.marker)
        val cache = weightCache(file)
        // Si la carga con caché se cae —sin disco, XNNPack aborta el proceso—,
        // la próxima vez se carga sin ella en vez de caerse otra vez.
        val attempt = File(filesDir, ATTEMPT_MARKER)
        if (cache != null) attempt.writeText("caché de pesos en ${cache.absolutePath}")
        val loaded = LiteRtLanguageModel(file, cache)
        loaded.load()
            .onSuccess {
                attempt.delete()
                model = loaded
                state = READY
            }
            .onFailure {
                attempt.delete()
                Log.e(TAG, "no cargó Gemma 4", it)
                state = FAILED
            }
    }

    /**
     * Dónde guardar los pesos reempaquetados, o `null` para no guardarlos.
     * Con caché, la segunda carga es rápida y los pesos no ocupan RAM; pero es
     * otro fichero de tamaño parecido al modelo, y si no cabe XNNPack aborta.
     */
    private fun weightCache(model: File): File? {
        val dir = File(filesDir, "models/${ModelCatalog.LLM_GEMMA4.id}-cache")
        val attempt = File(filesDir, ATTEMPT_MARKER)
        if (attempt.isFile) {
            Log.w(TAG, "la carga anterior con caché no terminó: sin caché de pesos (${attempt.readText()})")
            dir.deleteRecursively()
            return null
        }
        // Ya creada: no hace falta sitio nuevo.
        if (dir.listFiles()?.isNotEmpty() == true) return dir
        val free = StatFs(filesDir.absolutePath).availableBytes
        return dir.takeIf { free > model.length() + CACHE_MARGIN_BYTES }
            .also { if (it == null) Log.i(TAG, "sin sitio para la caché de pesos (${free / 1_000_000} MB libres): se carga sin ella") }
    }

    private val binder = object : ILanguageModel.Stub() {
        override fun state(): Int = state

        override fun warm(prefix: String) {
            runBlocking { model?.warm(prefix) }
        }

        override fun complete(prefix: String, request: String, singleLine: Boolean, stopAt: String): String {
            val ready = model ?: throw IllegalStateException("el LLM no está cargado")
            return runBlocking { ready.complete(prefix, request, singleLine, stopAt.firstOrNull()) }
        }

        override fun cancel() {
            model?.cancel()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        runBlocking { model?.release() }
        model = null
        scope.cancel()
        super.onDestroy()
        // El proceso se queda vacío; que no retenga lo que el motor nativo no devolvió.
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    companion object {
        const val LOADING = 0
        const val READY = 1
        const val FAILED = 2
        private const val TAG = "SWVoiceLlm"
        private const val ATTEMPT_MARKER = "llm-gemma4-loading"
        /** Lo que se deja libre además de una caché del tamaño del modelo. */
        private const val CACHE_MARGIN_BYTES = 1_000_000_000L
    }
}
