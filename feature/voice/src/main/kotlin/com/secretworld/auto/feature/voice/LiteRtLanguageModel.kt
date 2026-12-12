package com.secretworld.auto.feature.voice

import android.util.Log
import com.google.ai.edge.litertlm.ActivationDataType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.ResponseCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Session
import com.google.ai.edge.litertlm.SessionConfig
import com.secretworld.auto.domain.LanguageModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Un `.litertlm` —Gemma 4 E2B— en el dispositivo, por LiteRT-LM en CPU.
 *
 * Funciona igual que [GemmaLanguageModel]: continuación en crudo, sin
 * plantilla de chat (la [Session] no la aplica), muestreo determinista y corte
 * en la primera línea. **El prefijo se procesa una vez**: la sesión base lo
 * lee con `runPrefill` y cada petición trabaja sobre un clon, que hereda la
 * caché ya calculada. Sin esto, en el emulador de Pleos cada orden tardaba
 * 9,5 s, casi todo leyendo otra vez las mismas instrucciones.
 *
 * No se usa desde la app directamente: vive en el proceso `:llm`
 * ([LanguageModelService]), para que si el sistema lo mata por memoria —son
 * casi 3 GB— o el código nativo se cae, la app y la narración sigan.
 *
 * @param cacheDir dónde deja XNNPack los pesos reempaquetados: un fichero de
 *   tamaño parecido al modelo, que hace que la segunda carga sea rápida y que
 *   los pesos se lean del disco en vez de ocupar RAM. `null` lo desactiva
 *   (":nocache"): más RAM y cada carga reempaqueta, pero no hace falta el disco.
 * @param backend dónde corre. En la CPU, con todos los núcleos: en un
 *   Snapdragon 680, leer cada petición baja de 6,8 a 5,6 s y preparar el prefijo
 *   de 43 a 33 s respecto al valor del motor. La GPU no: con un modelo de 2,6 GB
 *   que comparte memoria con todo el teléfono, tumbó la pantalla del sistema.
 * @param activations la precisión de las cuentas; `null`, la del motor.
 */
class LiteRtLanguageModel(
    private val model: File,
    private val cacheDir: File?,
    private val backend: Backend = Backend.CPU(Runtime.getRuntime().availableProcessors()),
    private val activations: ActivationDataType? = null,
) : LanguageModel {

    @Volatile
    private var engine: Engine? = null

    /** Sesión con el prefijo ya procesado, y qué prefijo es. */
    private var base: Session? = null
    private var basePrefix: String? = null

    /** Si este motor sabe clonar sesiones. Se descubre en la primera llamada. */
    @Volatile
    private var canClone = true

    /** La sesión que está generando ahora, para poder cortarla desde fuera. */
    @Volatile
    private var generating: Session? = null

    /** LiteRT-LM no admite dos generaciones a la vez sobre el mismo motor. */
    private val lock = Mutex()

    override val ready: Boolean get() = engine != null

    @Volatile
    override var failed: Boolean = false
        private set

    suspend fun load(): Result<Unit> = withContext(engineThread) {
        if (engine != null) return@withContext Result.success(Unit)
        runCatching {
            require(model.isFile) { "falta ${model.absolutePath}" }
            val started = System.nanoTime()
            cacheDir?.mkdirs()
            val built = Engine(
                EngineConfig(
                    model.absolutePath, backend, maxNumTokens = MAX_TOKENS, cacheDir = cacheDir?.absolutePath ?: NO_CACHE,
                    activationDataType = activations,
                ),
            )
            built.initialize()
            Log.i(TAG, "LLM cargado en ${ms(started)} ms en ${backend::class.simpleName} ${activations ?: ""} (caché de pesos: ${cacheDir?.absolutePath ?: "ninguna"})")
            lock.withLock { if (engine == null) engine = built else built.close() }
        }.onFailure { failed = true }
    }

    /** Deja el prefijo procesado antes de la primera orden. */
    suspend fun warm(prefix: String) = withContext(engineThread) {
        val llm = engine ?: return@withContext
        lock.withLock {
            if (!canClone || (base != null && basePrefix == prefix)) return@withLock
            val started = System.nanoTime()
            runCatching {
                runCatching { base?.close() }
                base = newSession(llm).also { it.runPrefill(listOf(InputData.Text(prefix))) }
                basePrefix = prefix
            }
                .onSuccess { Log.i(TAG, "prefijo del LLM preparado en ${ms(started)} ms") }
                .onFailure { Log.w(TAG, "no se pudo preparar el prefijo del LLM", it) }
        }
    }

    override suspend fun complete(prefix: String, request: String, singleLine: Boolean, stopAt: Char?): String =
        withContext(engineThread) {
            val llm = engine ?: error("el LLM no está cargado")
            lock.withLock {
                val started = System.nanoTime()
                val cached = base?.takeIf { canClone && basePrefix == prefix }
                val session = cached?.let { root ->
                    runCatching { root.clone() }.getOrElse {
                        Log.w(TAG, "este motor no clona sesiones; cada petición leerá el prefijo entero", it)
                        canClone = false
                        null
                    }
                } ?: newSession(llm).also { it.runPrefill(listOf(InputData.Text(prefix))) }
                val prefixMs = ms(started)
                generating = session
                try {
                    val reply = generate(session, request, singleLine, stopAt)
                    Log.i(TAG, "LLM: ${ms(started)} ms (prefijo ${prefixMs} ms, ${if (cached != null && canClone) "clonado" else "sin caché"}) → ${reply.trim().take(120)}")
                    reply
                } finally {
                    generating = null
                    runCatching { session.close() }
                }
            }
        }

    /**
     * Corta la generación en curso, si la hay. Quien la pidió se cansó de
     * esperar: seguir solo ocupa los núcleos y retrasa la orden siguiente, que
     * espera al candado.
     */
    fun cancel() {
        generating?.let { runCatching { it.cancelProcess() } }
    }

    private fun newSession(llm: Engine): Session =
        // Determinista: elegir una herramienta no es tarea creativa.
        llm.createSession(SessionConfig(SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0)))

    /**
     * Hasta la primera línea —o [stopAt]—, y corta: el modelo seguiría
     * inventando el diálogo, y cada token son decenas de milisegundos.
     */
    private suspend fun generate(session: Session, request: String, singleLine: Boolean, stopAt: Char?): String {
        val text = StringBuilder()
        val line = CompletableDeferred<String>()
        val finished = CompletableDeferred<Unit>()
        val stops = listOfNotNull('\n', stopAt).toCharArray()
        val started = System.nanoTime()
        var pieces = 0
        session.generateContentStream(listOf(InputData.Text(request)), object : ResponseCallback {
            override fun onNext(response: String) {
                if (pieces++ == 0) Log.d(TAG, "primer token a los ${ms(started)} ms")
                val soFar = synchronized(text) { text.append(response).toString() }
                if (!singleLine || line.isCompleted) return
                // El corte que cuenta es el que sigue al texto: una respuesta que
                // empieza con un salto no está vacía.
                val begin = soFar.indexOfFirst { !it.isWhitespace() }
                val cut = if (begin < 0) -1 else soFar.indexOfAny(stops, startIndex = begin)
                if (cut >= 0) {
                    line.complete(soFar.substring(begin, cut))
                    runCatching { session.cancelProcess() }
                }
            }

            override fun onDone() {
                line.complete(synchronized(text) { text.toString() })
                finished.complete(Unit)
            }

            override fun onError(throwable: Throwable) {
                // Cancelar a propósito también llega por aquí.
                line.complete(synchronized(text) { text.toString() })
                finished.complete(Unit)
            }
        })
        val result = withTimeoutOrNull(GENERATION_TIMEOUT_MS) { line.await() } ?: run {
            runCatching { session.cancelProcess() }
            synchronized(text) { text.toString() }
        }
        // Cerrar la sesión con la generación viva es un cierre nativo.
        withTimeoutOrNull(CANCEL_GRACE_MS) { finished.await() }
        Log.d(TAG, "$pieces trozos en ${ms(started)} ms")
        Log.d(TAG, "generado en bruto: «${synchronized(text) { text.toString() }.replace("\n", "⏎").take(200)}»")
        return result
    }

    /** Suelta el modelo, después de la generación en curso si la hay. */
    suspend fun release() = withContext(engineThread) {
        lock.withLock {
            runCatching { base?.close() }
            base = null
            basePrefix = null
            runCatching { engine?.close() }
            engine = null
        }
    }

    private fun ms(since: Long) = (System.nanoTime() - since) / 1_000_000

    private companion object {
        /**
         * Todo el trabajo del modelo, en un hilo de **prioridad baja**. Con todos
         * los núcleos para él, preparar las instrucciones (40 s en un Snapdragon
         * 680) dejaba sin CPU al reconocedor: el micrófono oía y nadie procesaba
         * «Sícret». Los hilos del motor nacen de este y heredan su prioridad: el
         * modelo usa lo que la voz deja libre, y la voz va primero.
         */
        val engineThread = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
            Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                task.run()
            }, "sw-llm")
        }.asCoroutineDispatcher()

        const val TAG = "SWVoiceLlm"
        /**
         * Prefijo, lugares, conversación reciente, frase y respuesta. Con 1024
         * el prefijo dejaba unos cien tokens libres, y una petición en italiano
         * no cabía: "prefill work group size exceeds available state entries".
         */
        const val MAX_TOKENS = 2048
        /** Valor especial de LiteRT-LM: sin caché de pesos en disco. */
        const val NO_CACHE = ":nocache"
        /** Más que esto y algo va mal: lo que se pide es una línea. */
        const val GENERATION_TIMEOUT_MS = 20_000L
        const val CANCEL_GRACE_MS = 3_000L
    }
}
