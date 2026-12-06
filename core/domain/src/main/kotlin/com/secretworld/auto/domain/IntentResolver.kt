package com.secretworld.auto.domain

import kotlinx.coroutines.withTimeoutOrNull

/**
 * Convierte lo que se oyó en una orden.
 *
 * Existe como interfaz porque hay **dos formas de entender**, y conviene que el
 * resto de la app no sepa cuál está actuando: la gramática cerrada de
 * [VoiceGrammar], instantánea y auditable, y un modelo de lenguaje pequeño en el
 * dispositivo que atiende lo que la gramática no previó. Las dos devuelven lo
 * mismo, [VoiceCommand], y ninguna puede inventarse una acción nueva.
 */
interface IntentResolver {

    /**
     * @param heard lo que devolvió el reconocedor, tal cual.
     * @param candidates lugares entre los que resolver un nombre o un "eso".
     * @param memory lo que se recuerda de la conversación: el lugar en foco, lo
     *   último enumerado y las últimas frases.
     */
    suspend fun resolve(heard: String, candidates: List<Place>, memory: ConversationMemory): Resolution
}

/**
 * Lo que se entendió y, si quien lo entendió sabe redactar, lo que hay que decir.
 *
 * @param reply la frase para el conductor, o `null` para que la ponga el
 *   [Phrasebook]. La gramática no redacta; el modelo sí, con el contexto que
 *   se le dio.
 */
data class Resolution(val command: VoiceCommand, val reply: String? = null)

/** La gramática cerrada del nivel 1, envuelta. No hace nada que no hiciera ya. */
class GrammarIntentResolver(private val language: VoiceLanguage = VoiceLanguage.SPANISH) : IntentResolver {
    override suspend fun resolve(heard: String, candidates: List<Place>, memory: ConversationMemory): Resolution =
        Resolution(VoiceGrammar.parse(heard, candidates, memory.focus, memory.listed, language, memory.choosing))
}

/**
 * Primero la gramática; el modelo, para lo que ella no entiende **o puede
 * entender mal**.
 *
 * La gramática cuesta microsegundos y lo normal —«para», «el segundo», «llévame
 * al castillo»— lo entiende bien: eso **no pasa por el modelo** y no pierde
 * velocidad. Pero busca palabras, y una negación o un cambio de idea la engañan:
 * en «don't stop, tell me more» oye «stop». Esas frases ([Ambiguity]) y las que
 * no entiende van al modelo. Si el modelo no contesta a tiempo o no lo ve claro,
 * vale lo que dijo la gramática.
 *
 * Medido en el emulador de Pleos (spikes/llm-bench): la gramática sola, 22 de 38
 * frases; Gemma 4 E2B solo, 29; cada uno acierta donde el otro falla.
 */
class LayeredIntentResolver(
    private val grammar: IntentResolver,
    private val fallback: IntentResolver?,
    /**
     * Lo que se espera al modelo. Más, y el conductor le está hablando al
     * vacío: en un Snapdragon 685 la espera llegó a 44 s.
     */
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : IntentResolver {

    override suspend fun resolve(heard: String, candidates: List<Place>, memory: ConversationMemory): Resolution {
        val first = grammar.resolve(heard, candidates, memory)
        val understood = first.command !is VoiceCommand.NotUnderstood
        val ambiguous = Ambiguity.of(heard)
        if (understood && !ambiguous) return first
        // «Olvida los museos, llévame al Coliseo»: lo que manda es lo último, y
        // eso no tiene vuelta. Lo lee la gramática en milisegundos; el modelo
        // tardaba segundos y a veces se quedaba con lo primero.
        if (ambiguous) {
            Ambiguity.settled(heard)
                ?.let { grammar.resolve(it, candidates, memory) }
                ?.takeIf { it.command !is VoiceCommand.NotUnderstood }
                ?.let { return it }
        }
        if (fallback == null) return first
        val second = withTimeoutOrNull(timeoutMs) { fallback.resolve(heard, candidates, memory) }
        // El modelo solo corrige si entendió algo: un "no sé" suyo no borra lo
        // que la gramática sí entendió.
        return second?.takeIf { it.command !is VoiceCommand.NotUnderstood } ?: first
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 4_000L
    }
}

/**
 * Frases en las que la gramática puede acertar una palabra y fallar la intención.
 *
 * Una negación o un cambio de idea dan la vuelta a lo que dicen las palabras:
 * «forget the coffee, what's around here» no es buscar café, y «basta con le
 * chiese, portami alla fontana» no es parar. La gramática no lo ve; el modelo, sí.
 *
 * Mira los tres idiomas a la vez: el reconocedor no siempre devuelve el idioma
 * que se eligió. Una o dos palabras —«no», «no gracias»— son una respuesta, no
 * un cambio de idea, y se quedan con la gramática.
 */
object Ambiguity {

    fun of(heard: String): Boolean {
        var text = heard.lowercase().replace('’', '\'')
        if (text.split(WORDS).count { it.isNotBlank() } < MIN_WORDS) return false
        // «Non fermarti, continua» niega el callar, no cambia de idea: lo
        // entiende la gramática ([VoiceGrammar.KEEP_GOING]), y el modelo lo leía
        // al revés.
        VoiceGrammar.KEEP_GOING.forEach { text = text.replace(it, " ") }
        return MARKERS.containsMatchIn(text)
    }

    /**
     * La última parte de la frase, si es ella la que manda y no tiene vuelta:
     * «forget the museums, take me to the colosseum» → «take me to the
     * colosseum». `null` si la frase es de una pieza, o si la negación o el
     * cambio de idea están en la última parte —«take me to the castle, not
     * the fountain»—: eso lo decide el modelo.
     */
    fun settled(heard: String): String? {
        val parts = heard.split(CLAUSES).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val last = parts.last()
        if (last.split(WORDS).count { it.isNotBlank() } < MIN_CLAUSE_WORDS) return null
        if (MARKERS.containsMatchIn(last.lowercase().replace('’', '\''))) return null
        return last
    }

    private const val MIN_CLAUSE_WORDS = 2
    /** Lo que separa partes de una frase en lo que escribe el reconocedor. */
    private val CLAUSES = Regex("[,;:.!?¿¡]+")

    private const val MIN_WORDS = 3
    private val WORDS = Regex("[^\\p{L}']+")

    private val MARKERS = Regex(
        listOf(
            // English
            "don't", "dont", "do not", "not", "never", "no", "instead", "forget", "rather", "but", "enough with", "enough of", "never mind",
            // Español
            "nunca", "en vez", "en lugar", "olvida", "olvídate", "olvidate", "pero", "deja de", "basta de", "ya no", "mejor",
            // Italiano
            "non", "invece", "lascia stare", "lascia perdere", "dimentica", "ma", "basta con", "basta coi", "basta col", "smetti", "smettila", "piuttosto", "meglio",
        ).joinToString("|", prefix = "(?<![\\p{L}'])(", postfix = ")(?![\\p{L}])") { Regex.escape(it) },
    )
}

/**
 * Un modelo de lenguaje que completa texto. Nada más.
 *
 * Se separa en **prefijo** y **petición** a propósito: el prefijo —las
 * instrucciones y las herramientas— es igual en todas las llamadas, y la
 * implementación puede dejarlo procesado y reutilizarlo. En un modelo pequeño lo
 * caro no es generar diez tokens, es leer cuatrocientos; sin esta separación cada
 * frase del conductor costaría segundos.
 */
interface LanguageModel {
    /** Si se puede llamar ahora. Un modelo que aún se está cargando no lo está. */
    val ready: Boolean

    /**
     * Si no va a estar listo nunca: falló al cargar. Quien espera a [ready] lo
     * mira para no esperar en balde.
     */
    val failed: Boolean get() = false

    /**
     * @param singleLine si la respuesta es una línea y se corta en el primer
     *   salto —lo normal: elegir una herramienta—, o un texto entero, como una
     *   traducción.
     * @param stopAt otro carácter en el que cortar, además del salto de línea.
     *   Quien solo quiere la herramienta corta en la barra y no paga los tokens
     *   de la frase que la sigue.
     */
    suspend fun complete(prefix: String, request: String, singleLine: Boolean = true, stopAt: Char? = null): String
}

/**
 * Entiende con un modelo de lenguaje lo que la gramática no previó.
 *
 * **El modelo no decide, elige.** Se le da la lista de herramientas —que son
 * exactamente las órdenes del nivel 1— y los lugares cercanos numerados, y se le
 * pide una sola línea JSON. Lo que no sea una herramienta conocida con
 * argumentos válidos se descarta: un modelo de 1B parámetros se equivoca, y la
 * respuesta a un error suyo es "no te he entendido", nunca una acción que nadie
 * pidió.
 *
 * Los lugares se numeran en vez de pasar sus identificadores: copiar un id largo
 * es justo lo que un modelo pequeño hace mal, y un número del 1 al 10 no.
 */
class LlmIntentResolver(
    private val model: LanguageModel,
    /** Desde dónde se mide lo que está cerca, para que el modelo pueda decirlo. */
    private val position: () -> Coordinates? = { null },
    private val language: VoiceLanguage = VoiceLanguage.ENGLISH,
    /**
     * Si la frase que redacta el modelo se dice. Con `false` solo cuenta la
     * herramienta, lo que se dice sale del [Phrasebook] y el modelo no la
     * escribe: Gemma 4 contesta a veces en inglés a una frase en italiano, y
     * cada palabra que no escribe es tiempo que no se espera.
     */
    private val speaks: Boolean = true,
    /**
     * A quién contarle que el modelo falló. El dominio no tiene registro; sin
     * esto, un fallo del modelo es indistinguible de "no entendí" y nadie se
     * entera de que el modelo no llegó a hablar.
     */
    private val onFailure: (Throwable) -> Unit = {},
) : IntentResolver {

    override suspend fun resolve(heard: String, candidates: List<Place>, memory: ConversationMemory): Resolution {
        if (!model.ready || heard.isBlank()) return Resolution(VoiceCommand.NotUnderstood(heard))
        // Lo último enumerado va delante: si el conductor dice "el segundo", ese
        // es el segundo. Después, lo cercano que no estuviera ya.
        val shortlist = (memory.listed + candidates).distinctBy { it.id }.take(MAX_CANDIDATES)
        val reply = try {
            model.complete(IntentPrompt.PREFIX, IntentPrompt.request(heard, shortlist, memory, position(), language), stopAt = if (speaks) null else '|')
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(e)
            return Resolution(VoiceCommand.NotUnderstood(heard))
        }
        val resolution = IntentPrompt.parse(reply, heard, shortlist, memory.focus)
        return if (speaks) resolution else resolution.copy(reply = null)
    }

    private companion object {
        const val MAX_CANDIDATES = 6
    }
}

/**
 * El texto que se le da al modelo y cómo se lee lo que devuelve.
 *
 * Es un objeto aparte, en Kotlin puro, para poder probarlo entero sin cargar un
 * modelo: la mitad de los fallos de un asistente así están en el parseo, no en
 * el modelo.
 */
object IntentPrompt {

    /** Nombres de herramienta, tal y como las ve el modelo. */
    const val TELL_ME_ABOUT = "tell_me_about"
    const val WHAT_IS_NEARBY = "what_is_nearby"
    const val TELL_ME_MORE = "tell_me_more"
    const val TAKE_ME_THERE = "take_me_there"
    const val SKIP = "skip"
    const val STOP = "stop"
    const val CLARIFY = "clarify"
    const val FIND_PLACES = "find_places"
    const val YES = "yes"
    const val NO = "no"
    const val NONE = "none"

    /**
     * Instrucciones y herramientas. **No cambia entre llamadas**, y por eso va
     * separado: es lo que la implementación puede dejar procesado.
     *
     * La respuesta pedida es **una línea con el nombre de la herramienta**, no
     * JSON: son cinco tokens en vez de veinte, y en un modelo de 1B cada token
     * generado son decenas de milisegundos. No hay nada que analizar salvo
     * partir por espacios.
     */
    val PREFIX: String = """
        |You are the voice of a driving companion app that narrates places near the car. You map what the driver says to ONE tool and say one short, warm sentence back. The driver may speak English or Italian: answer in the driver's language. The speech recogniser makes mistakes: judge by sound and meaning, not spelling.
        |
        |Tools:
        |$WHAT_IS_NEARBY — list what is around ("what's nearby", "anything around here", misheard as "what's new by", "glass new buy"). Name the places from the list with their distance and end with a question.
        |$TELL_ME_ABOUT N — narrate place N from the list. "That", "this one", "there" = the place playing now. "The second one" = 2. Say a few words of introduction, the narration follows.
        |$TELL_ME_MORE — more about the place playing now.
        |$TAKE_ME_THERE N — drive to place N ("take me to", "directions to", "let's go to"). Without N: the place playing now. Say you're routing there.
        |$FIND_PLACES QUERY — search places around the car to eat, drink, refuel, park, shop: "where can I eat", "a bar nearby", "shawarma", "gas station". QUERY is what to look for, one or two words, in the driver's language. Say you're looking.
        |$YES / $NO — the driver answers an offer ("sí", "vale", "no").
        |$SKIP — skip the current place.
        |$STOP — stop talking ("enough", "quiet", "no more for now"). Say one word.
        |$CLARIFY — you understood a request but not which place: ask which one.
        |$NONE — the driver was not talking to the assistant: small talk, the weather, the traffic. Say nothing.
        |
        |Answer with ONE line: the tool, the number if needed, then " | " and what to say: one or two short sentences, under 25 words. Nothing else.
        |
        |Places: 1. The Roman Forum, 300 metres 2. Circus Maximus, 650 metres 3. Basilica of St. Cecilia, 1.2 kilometres
        |Driver: "can you tell me something about that church over there"
        |$TELL_ME_ABOUT 3 | Of course — the Basilica of St. Cecilia, just over a kilometre away.
        |Driver: "glass new buy"
        |$WHAT_IS_NEARBY | Right around you there's the Roman Forum, 300 metres ahead, and Circus Maximus a bit further. Want to hear about either?
        |Driver: "ok that's enough thanks"
        |$STOP | Sure.
        |Driver: "the second one please"
        |$TELL_ME_ABOUT 2 | Circus Maximus it is.
        |Driver: "let's drive to the forum"
        |$TAKE_ME_THERE 1 | Routing you to the Roman Forum, 300 metres from here.
        |Driver: "tengo hambre, algo de shawarma"
        |$FIND_PLACES shawarma | Busco shawarma por aquí.
        |Driver: "is there somewhere to get coffee"
        |$FIND_PLACES coffee | Looking for coffee nearby.
        |Driver: "cosa c'è qui vicino"
        |$WHAT_IS_NEARBY | Qui vicino ci sono il Foro Romano, a 300 metri, e il Circo Massimo. Ti racconto uno dei due?
        |Driver: "which one is the old market"
        |$CLARIFY | I'm not sure which market you mean — the one near the Forum?
        |Driver: "never mind the forum, what else is there"
        |$WHAT_IS_NEARBY | There's Circus Maximus, 650 metres away, and the Basilica of St. Cecilia. Which one?
        |Driver: "niente musei, portami al circo massimo"
        |$TAKE_ME_THERE 2 | Ti porto al Circo Massimo, a 650 metri.
        |Driver: "no no, sigue, que me interesa"
        |$TELL_ME_MORE | Claro.
        |Driver: "hai visto che traffico oggi"
        |$NONE |
        |
    """.trimMargin()

    /** La parte que cambia: los lugares de ahora, la conversación reciente y lo que se acaba de oír. */
    fun request(
        heard: String,
        candidates: List<Place>,
        memory: ConversationMemory,
        here: Coordinates? = null,
        language: VoiceLanguage = VoiceLanguage.ENGLISH,
    ): String = buildString {
        // El idioma se dice explícitamente: con una frase corta el modelo no
        // siempre lo adivina, y contestar en el idioma equivocado es lo que
        // más rompe la ilusión de que hay alguien escuchando.
        appendLine("Driver language: ${when (language) { VoiceLanguage.SPANISH -> "Spanish"; VoiceLanguage.ITALIAN -> "Italian"; else -> "English" }}. Answer in that language.")
        // La conversación va antes que los lugares: lo último, como en los
        // ejemplos, son los lugares y la frase del conductor.
        append(memory.transcript())
        // Nombres cortos y con distancia: es lo que el modelo necesita para
        // redactar, y nada más. Cada token de más se lee en cada orden.
        append("Places: ")
        candidates.forEachIndexed { index, place ->
            append("${index + 1}. ")
            append(if (here != null) Phrasebook.named(place, here) else Phrasebook.shortName(place))
            append(' ')
        }
        if (candidates.isEmpty()) append("(none)")
        appendLine()
        appendLine("Playing now: ${memory.focus?.let { Phrasebook.shortName(it) } ?: "nothing"}")
        appendLine("Driver: \"${heard.trim()}\"")
    }

    /**
     * Lee la respuesta del modelo: la **primera línea con contenido**, partida
     * por espacios. Tolera un JSON de la forma antigua por si el modelo se
     * empeña, y es estricta con el resto: herramienta desconocida o número
     * fuera de la lista es "no entendí", nunca una acción.
     */
    fun parse(reply: String, heard: String, candidates: List<Place>, focus: Place?): Resolution {
        val line = reply.lineSequence()
            .map { it.trim().trim('`', '*', '"', '\'') }
            // Ni la valla de código ni la etiqueta "json" que la acompaña son la respuesta.
            .firstOrNull { it.isNotEmpty() && !it.equals("json", ignoreCase = true) && !it.startsWith("Driver:", ignoreCase = true) }
            ?: return Resolution(VoiceCommand.NotUnderstood(heard))

        JSON_OBJECT.find(line)?.let { json ->
            val tool = stringField(json.value, "tool") ?: return Resolution(VoiceCommand.NotUnderstood(heard))
            return Resolution(command(tool, intField(json.value, "place"), stringField(json.value, "question"), heard, candidates, focus))
        }

        // Herramienta a la izquierda de la barra, frase a la derecha. La
        // herramienta puede venir con adornos ("The tool: what_is_nearby"); se
        // busca su nombre en cualquier parte, no en la primera palabra.
        val head = line.substringBefore('|')
        val spoken = if (line.contains('|')) line.substringAfter('|').trim().trim('"').takeIf { it.isNotEmpty() } else null
        val found = TOOL_NAME.find(head) ?: return Resolution(VoiceCommand.NotUnderstood(heard))
        val tool = found.value.lowercase()
        val rest = head.substring(found.range.last + 1).trim()
        val number = Regex("\\d+").find(rest)?.value?.toIntOrNull()
        // La pregunta de una aclaración es la frase misma; si no la hay, lo que
        // siga al nombre en la parte izquierda (forma antigua "clarify: …").
        // Para una búsqueda, lo que sigue al nombre es lo que se busca.
        val question = if (tool == FIND_PLACES) rest.trimStart(':', '-', ' ').ifEmpty { null } else spoken ?: rest.trimStart(':', '-', ' ').ifEmpty { null }
        val command = command(tool, number, question, heard, candidates, focus)
        // Una frase que dice algo solo se acepta con una orden entendida: si el
        // modelo no supo qué herramienta era, tampoco se fía uno de su frase.
        val reply = spoken?.takeIf { command !is VoiceCommand.NotUnderstood && it.length <= MAX_REPLY_CHARS }
        return Resolution(command, reply)
    }

    private fun command(
        tool: String,
        number: Int?,
        question: String?,
        heard: String,
        candidates: List<Place>,
        focus: Place?,
    ): VoiceCommand = when (tool.lowercase()) {
        STOP -> VoiceCommand.Stop
        SKIP -> VoiceCommand.Skip
        WHAT_IS_NEARBY -> VoiceCommand.WhatIsNearby
        TELL_ME_MORE -> VoiceCommand.TellMeMore
        TAKE_ME_THERE -> VoiceCommand.TakeMeThere(number?.let { candidates.getOrNull(it - 1) } ?: focus)
        YES -> VoiceCommand.Yes
        NO -> VoiceCommand.No
        FIND_PLACES -> {
            val q = question?.trim().orEmpty()
            if (q.isNotEmpty()) VoiceCommand.FindPlaces(q) else VoiceCommand.NotUnderstood(heard)
        }
        TELL_ME_ABOUT -> {
            val place = number?.let { candidates.getOrNull(it - 1) } ?: focus
            if (place != null) VoiceCommand.TellMeAbout(place) else VoiceCommand.NotUnderstood(heard)
        }
        CLARIFY -> {
            val q = question?.trim().orEmpty()
            if (q.isNotEmpty()) VoiceCommand.Clarify(q) else VoiceCommand.NotUnderstood(heard)
        }
        else -> VoiceCommand.NotUnderstood(heard)
    }

    private fun stringField(json: String, name: String): String? =
        Regex("\"$name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")

    private fun intField(json: String, name: String): Int? =
        Regex("\"$name\"\\s*:\\s*\"?(\\d+)\"?").find(json)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * El primer objeto JSON de una sola capa. No hay anidamiento en lo que se pide.
     *
     * La llave de cierre va escapada a propósito: la JVM del escritorio acepta
     * `}` suelta, pero el motor ICU de Android no, y el objeto entero fallaba al
     * inicializarse **solo en el dispositivo**. Las pruebas no lo ven.
     */
    private val JSON_OBJECT = Regex("\\{[^{}]*\\}")

    /** Más largo que esto no es una frase para decir conduciendo. */
    private const val MAX_REPLY_CHARS = 220

    private val TOOL_NAME = Regex(
        listOf(TELL_ME_ABOUT, WHAT_IS_NEARBY, TELL_ME_MORE, TAKE_ME_THERE, FIND_PLACES, SKIP, STOP, CLARIFY, YES, NO, NONE)
            .joinToString("|", prefix = "\\b(", postfix = ")\\b"),
        RegexOption.IGNORE_CASE,
    )
}
