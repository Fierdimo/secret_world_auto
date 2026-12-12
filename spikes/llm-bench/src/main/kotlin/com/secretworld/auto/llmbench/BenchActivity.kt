package com.secretworld.auto.llmbench

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Debug
import android.util.Log
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import com.secretworld.auto.domain.GrammarIntentResolver
import com.secretworld.auto.domain.IntentPrompt
import com.secretworld.auto.domain.IntentResolver
import com.secretworld.auto.domain.LanguageModel
import com.secretworld.auto.domain.LayeredIntentResolver
import com.secretworld.auto.domain.LlmIntentResolver
import com.secretworld.auto.feature.voice.GemmaLanguageModel
import com.secretworld.auto.feature.voice.LiteRtLanguageModel
import com.secretworld.auto.feature.voice.ModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Pasa [BenchCases] por un modelo y cuenta aciertos, tiempos y memoria.
 *
 * Un modelo por ejecución, para que la memoria medida sea la suya:
 *
 *     adb shell am start -S -n com.secretworld.auto.llmbench/.BenchActivity --es model qwen
 *     adb shell am start -S -n com.secretworld.auto.llmbench/.BenchActivity --es model gemma
 *
 * El resultado va a logcat (tag SWLlmBench) y a `files/results-<modelo>.tsv`.
 * Ver spikes/llm-bench/README.md.
 */
class BenchActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val out = StringBuilder()
    private lateinit var view: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(view) })

        val which = intent.getStringExtra("model") ?: "qwen"
        scope.launch { run(which) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun run(which: String) {
        line("=== $which · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} ===")
        val pssBefore = pssMb()

        // En el emulador de Pleos la app corre en el usuario 10 y adb no puede
        // escribir en sus carpetas: el modelo se trae del ordenador, por
        // `adb reverse`, directo a la carpeta interna.
        intent.getStringExtra("fetch")?.let { url ->
            val target = File(filesDir, intent.getStringExtra("to") ?: return fail("falta --es to"))
            fetch(url, target).getOrElse { return fail("no se pudo traer $url: $it") }
        }

        val started = System.nanoTime()
        // La gramática de la app, sin modelo: la referencia que hay que mejorar.
        val (model, release) = if (which == "grammar") null to {} else when (which) {
            "gemma" -> {
                val gemma = GemmaLanguageModel(applicationContext, ModelStore(applicationContext))
                gemma.load().getOrElse { return fail("no cargó Gemma: $it (¿falta models/llm-gemma3-1b/model.task?)") }
                line("cargado en ${ms(started)} ms")
                val warm = System.nanoTime()
                gemma.warm(IntentPrompt.PREFIX)
                line("prefijo preparado en ${ms(warm)} ms")
                gemma to gemma::release
            }
            // `hybrid`: lo que hace la app. La gramática, y Gemma 4 para lo que
            // ella no entiende o puede entender mal (LayeredIntentResolver).
            "gemma4", "hybrid" -> {
                val file = File(filesDir, "models/gemma4-e2b/model.litertlm").takeIf { it.isFile }
                    ?: File(getExternalFilesDir("models"), "gemma4-e2b/model.litertlm")
                // `--es backend gpu`, `cpu` o `cpu6` (seis hilos): dónde corre.
                val backend = when (val b = intent.getStringExtra("backend") ?: "cpu") {
                    "gpu" -> com.google.ai.edge.litertlm.Backend.GPU()
                    "npu" -> com.google.ai.edge.litertlm.Backend.NPU(applicationInfo.nativeLibraryDir)
                    else -> com.google.ai.edge.litertlm.Backend.CPU(b.removePrefix("cpu").toIntOrNull())
                }
                line("backend: ${intent.getStringExtra("backend") ?: "cpu"}")
                // `--es cache none`: sin la caché de pesos en disco, que es casi
                // otro modelo entero y no cabe en el emulador de Pleos.
                val weightCache = if (intent.getStringExtra("cache") == "none") null else cacheDir
                line("caché de pesos: ${weightCache?.absolutePath ?: "ninguna"}")
                // `--es act int8` / `fp16`: la precisión de las cuentas.
                val act = intent.getStringExtra("act")?.let { a ->
                    com.google.ai.edge.litertlm.ActivationDataType.entries.first { it.name.lowercase().replace("float", "fp") == a }
                }
                // `--ez ynn true`: YNNPACK, los núcleos de CPU nuevos del motor.
                if (intent.hasExtra("ynn")) {
                    @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
                    com.google.ai.edge.litertlm.ExperimentalFlags.enableYnnpack = intent.getBooleanExtra("ynn", false)
                    line("ynnpack: ${intent.getBooleanExtra("ynn", false)}")
                }
                val gemma4 = LiteRtLanguageModel(file, weightCache, backend, act)
                gemma4.load().getOrElse { return fail("no cargó Gemma 4: $it") }
                line("cargado en ${ms(started)} ms")
                val warm = System.nanoTime()
                gemma4.warm(IntentPrompt.PREFIX)
                line("prefijo preparado en ${ms(warm)} ms")
                gemma4 to { kotlinx.coroutines.runBlocking { gemma4.release() } }
            }
            else -> {
                val file = File(filesDir, "models/qwen3-0.6b/model.litertlm").takeIf { it.isFile }
                    ?: File(getExternalFilesDir("models"), "qwen3-0.6b/model.litertlm")
                val qwen = LiteRtLanguageModel(file, cacheDir)
                qwen.load().getOrElse { return fail("no cargó Qwen: $it") }
                line("cargado en ${ms(started)} ms")
                qwen to { kotlinx.coroutines.runBlocking { qwen.release() } }
            }
        }
        line("memoria: ${pssBefore} MB antes, ${pssMb()} MB con el modelo")
        // `--ez probe true`: cuánto cuesta una petición según su largo, para
        // separar el coste fijo de cada llamada del de leer la petición.
        if (intent.getBooleanExtra("probe", false) && model != null) {
            val lm = model as LanguageModel
            for (words in listOf(1, 1, 20, 60, 120)) {
                val request = "Driver: \"" + List(words) { "ok" }.joinToString(" ") + "\"\n"
                val t = System.nanoTime()
                lm.complete(IntentPrompt.PREFIX, request, stopAt = '|')
                line("sonda $words palabras: ${ms(t)} ms")
            }
            release()
            line("BENCH DONE")
            return
        }
        line("")

        val rows = mutableListOf<String>()
        var peak = pssMb()
        val counted = model?.let { CountingModel(it as LanguageModel) }
        // `--ei limit 8`: solo las primeras frases, para comparar rápido.
        val cases = BenchCases.ALL.take(intent.getIntExtra("limit", Int.MAX_VALUE))
        val results = cases.map { case ->
            val resolver: IntentResolver = if (model == null) {
                GrammarIntentResolver(case.language)
            } else if (which == "hybrid") {
                // Como en la app, pero esperando lo que haga falta: aquí se mide
                // si acierta, y el tiempo se anota aparte.
                LayeredIntentResolver(
                    GrammarIntentResolver(case.language),
                    LlmIntentResolver(counted!!, position = { BenchCases.HERE }, language = case.language, speaks = false) {
                        Log.e(TAG, "el modelo falló", it)
                    },
                    timeoutMs = 120_000,
                )
            } else {
                LlmIntentResolver(
                    model as LanguageModel,
                    position = { BenchCases.HERE },
                    language = case.language,
                    // `--ez speaks false`: solo la herramienta, como en el coche.
                    speaks = intent.getBooleanExtra("speaks", true),
                    onFailure = { Log.e(TAG, "el modelo falló", it) },
                )
            }
            val callsBefore = counted?.calls ?: 0
            val t = System.nanoTime()
            val resolution = resolver.resolve(case.heard, BenchCases.PLACES, case.memory())
            val elapsed = ms(t)
            peak = maxOf(peak, pssMb())
            val tricky = case in BenchCases.TRICKY
            val ok = case.expect.matches(resolution.command)
            val got = BenchCases.describe(resolution.command)
            line("${if (ok) "OK  " else "MAL "}${if (tricky) "T" else " "} ${case.language.code} ${elapsed.toString().padStart(6)} ms  «${case.heard}»")
            // En la mezcla, si se le preguntó al modelo o bastó la gramática.
            val route = if (which != "hybrid") "" else if ((counted?.calls ?: 0) > callsBefore) " · por el modelo" else " · gramática"
            line("        esperado ${case.expect.label} · obtenido $got$route")
            line("        dice: ${resolution.reply ?: "-"}")
            rows += listOf(which, case.language.code, ok, elapsed, case.heard, case.expect.label, got, resolution.reply.orEmpty())
                .joinToString("\t") { it.toString().replace('\t', ' ') }
            Triple(case, ok, elapsed)
        }

        line("")
        line("=== resumen $which ===")
        results.groupBy { it.first.language }.forEach { (language, list) ->
            line("${language.code}: ${list.count { it.second }}/${list.size} aciertos")
        }
        val times = results.map { it.third }.sorted()
        val (hard, easy) = results.partition { it.first in BenchCases.TRICKY }
        line("frases normales: ${easy.count { it.second }}/${easy.size} · trampas: ${hard.count { it.second }}/${hard.size}")
        line("total: ${results.count { it.second }}/${results.size} aciertos")
        line("memoria máxima: $peak MB")
        line("tiempo por orden: mediana ${times[times.size / 2]} ms, máx ${times.last()} ms, primera ${results.first().third} ms")
        line("memoria al final: ${pssMb()} MB")

        File(getExternalFilesDir(null), "results-$which.tsv").writeText(
            "modelo\tidioma\tacierto\tms\toido\tesperado\tobtenido\tdice\n" + rows.joinToString("\n") + "\n",
        )
        release()
        line("BENCH DONE")
    }

    /** Descarga [url] en [target] si no está ya con el mismo tamaño. */
    private suspend fun fetch(url: String, target: File): Result<Unit> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            val size = connection.contentLengthLong
            if (target.isFile && target.length() == size) {
                line("ya estaba: ${target.name} (${size / 1_048_576} MB)")
                connection.disconnect()
                return@runCatching
            }
            target.parentFile?.mkdirs()
            target.delete()
            val started = System.nanoTime()
            connection.inputStream.use { input -> target.outputStream().use { input.copyTo(it, 1 shl 20) } }
            check(size < 0 || target.length() == size) { "llegaron ${target.length()} de $size bytes" }
            line("traído ${target.name}: ${target.length() / 1_048_576} MB en ${ms(started)} ms")
        }
    }

    private fun fail(reason: String) {
        line("FALLO: $reason")
        line("BENCH DONE")
    }

    private fun pssMb(): Int = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024

    private fun ms(since: Long) = (System.nanoTime() - since) / 1_000_000

    @Synchronized
    private fun line(s: String) {
        Log.i(TAG, s)
        out.append(s).append('\n')
        val text = out.toString()
        runOnUiThread { view.text = text }
    }

    private companion object {
        const val TAG = "SWLlmBench"
    }
}

/** Cuenta las veces que se le pregunta al modelo: en la mezcla, qué frases pasaron por él. */
private class CountingModel(private val inner: LanguageModel) : LanguageModel by inner {
    @Volatile
    var calls = 0
        private set

    override suspend fun complete(prefix: String, request: String, singleLine: Boolean, stopAt: Char?): String {
        calls++
        return inner.complete(prefix, request, singleLine, stopAt)
    }
}
