package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage

/**
 * De la respuesta del backend al dominio.
 *
 * Tres reglas duras:
 *
 * - **Sin coordenadas no hay lugar**: no se puede narrar algo que no se sabe dónde está.
 * - **Sin texto tampoco**, porque el producto entero es la narración.
 * - **Sin ciudad tampoco.** Esta no es obvia y vale la pena explicarla: el
 *   catálogo mezcla lugares con artículos de marketing —"Secret World vs
 *   Wanderlog", "Best AI Trip Planner in Rome"— que llegan por el mismo endpoint.
 *   Medido sobre una muestra real de Roma, **todos los artículos venían sin
 *   ciudad** y 28 de 30 lugares con ella. Narrarle a un conductor la comparativa
 *   de un producto sería absurdo, así que la ciudad hace de filtro.
 */
object PlaceMapper {

    /**
     * Todas las de una respuesta. Juntas se ve qué es nombre y qué es coletilla:
     * en «Caravaggio: La vocación» y «Caravaggio: El entierro», lo de delante se
     * repite y no es el nombre de ninguna.
     */
    fun toDomain(dtos: List<PlaceDto>, language: VoiceLanguage): List<Place> {
        val leads = dtos.mapNotNull { leadOf(it.name.unescaped())?.lowercase() }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        return dtos.mapNotNull { toDomain(it, language, leads) }
    }

    fun toDomain(dto: PlaceDto, language: VoiceLanguage, leads: Set<String> = emptySet()): Place? {
        // Un plato típico está en el centro de la ciudad por poner algo: no es un sitio.
        if (dto.type in NOT_PLACES) return null
        val lat = dto.address?.lat ?: return null
        val lon = dto.address.lon ?: return null
        val city = dto.address.city?.name?.takeIf { it.isNotBlank() }?.let { inLanguage(it.trim(), VoiceLanguage.fromTag(dto.languageCode) ?: language) } ?: return null
        val text = narrationTextOf(dto) ?: return null

        return Place(
            id = dto.oid.toString(),
            name = dto.name.unescaped().cleaned(leads + namesOf(dto.address.city.name, city)).ifBlank { return null },
            position = Coordinates(lat, lon),
            narrationSeconds = estimateSeconds(text),
            languages = setOf(language),
            city = city,
            imageUrl = imageUrlOf(dto),
            summary = text,
            contentLanguage = VoiceLanguage.fromTag(dto.languageCode),
        )
    }

    /**
     * El texto del catálogo viene en Markdown y con longitud de artículo. El SPEC
     * (RF-1.5) pide segmentos de 60 a 90 segundos escritos para ser oídos, y eso
     * es trabajo editorial que no se puede automatizar.
     *
     * Mientras tanto: se limpia el marcado y se recorta a las primeras frases.
     * **Es un apaño consciente**, no la solución.
     */
    fun narrationTextOf(dto: PlaceDto): String? {
        // La descripción puede ser solo «este es un contenido de pago»: entonces, la histórica.
        return listOfNotNull(dto.description, dto.historicalDescription).firstNotNullOfOrNull { raw ->
            raw.unescaped().fromJson().replace(TAG, " ").replace(HEADING, "").stripMarkdown().firstSentences(MAX_CHARS).takeIf { it.length > MIN_CHARS }
        }
    }

    /**
     * El catálogo dice las ciudades en italiano: «Londra» en una pantalla en español
     * parece un error. Va en el idioma de la ficha, que es como la nombra su texto.
     */
    private fun inLanguage(city: String, language: VoiceLanguage): String = when (language) {
        VoiceLanguage.SPANISH -> CITIES[city]?.first
        VoiceLanguage.ENGLISH -> CITIES[city]?.second
        else -> null
    } ?: city

    /** Algún texto se guardó como el JSON de quien lo escribió, a veces a medias: `{"title": …, "description": …}`. */
    private fun String.fromJson(): String {
        if (!trimStart().let { it.startsWith("{") || it.startsWith("```") }) return this
        val text = JSON_TEXT.find(this)?.groupValues?.get(1) ?: return this
        return text.replace("\\n", "\n").replace("\\\"", "\"").replace("\\/", "/")
    }

    /** La ciudad, en cualquiera de los idiomas en que puede ir delante del nombre. */
    private fun namesOf(vararg city: String): Set<String> =
        city.flatMap { name -> listOfNotNull(name, CITIES[name.trim()]?.first, CITIES[name.trim()]?.second) }.mapTo(HashSet()) { it.trim().lowercase() }

    /** Los textos llegan con las entidades de HTML: «Fortnum &amp; Mason». */
    private fun String.unescaped(): String {
        var text = this
        // Dos veces: hay «&amp;quot;».
        repeat(2) { ENTITIES.forEach { (entity, char) -> text = text.replace(entity, char) } }
        return text
    }

    /** Lo que va delante de «:» o «|», si va algo. */
    private fun leadOf(name: String): String? =
        SEPARATOR.find(name)?.takeIf { it.range.first > 0 }?.let { name.substring(0, it.range.first).trim() }

    /**
     * La foto **no se saca de `image_path`**: ese campo devuelve 404 en todo lo
     * comprobado. La URL buena se compone desde `place_media`, igual que hace la
     * app móvil (`SharedContentHandler.extractFirstItineraryImage`), con un caso
     * especial: cuando el fichero se llama `0`, la imagen vive bajo `previews/`.
     */
    fun imageUrlOf(dto: PlaceDto): String? {
        val media = dto.media.firstOrNull()?.media ?: return null
        val path = media.filePath?.takeIf { it.isNotBlank() } ?: return null
        val name = media.fileName?.takeIf { it.isNotBlank() } ?: return null
        val extension = media.fileExtension?.takeIf { it.isNotBlank() } ?: return null

        return if (name == "0") {
            "$IMAGE_BASE${path.replace("originals", "")}/previews/$name.$extension"
        } else {
            "$IMAGE_BASE$path$name.$extension"
        }
    }

    /** ~150 palabras por minuto es el ritmo cómodo de una narración hablada. */
    private fun estimateSeconds(text: String): Int {
        val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
        return (words * 60 / WORDS_PER_MINUTE).coerceIn(20, 180)
    }

    /**
     * Los nombres del catálogo vienen con coletilla de posicionamiento:
     * *"Colosseum : the largest amphitheatre in Rome - Secret World"*. En una
     * pantalla de coche, mirada de reojo, eso no es un nombre: es un párrafo.
     * Se corta por el primer separador y se queda lo que un copiloto diría.
     */
    private fun String.cleaned(leads: Set<String>): String {
        var name = replace(BRAND, "").replace(Regex("\\s+"), " ").trim()
        // «Londres: El Díptico de Wilton» es el díptico; «Big Ben: la campana más grande», el Big Ben.
        while (true) {
            val head = leadOf(name) ?: break
            val tail = name.substring(SEPARATOR.find(name)!!.range.last + 1).trim()
            if (head.lowercase() in leads && tail.length >= MIN_NAME) {
                name = tail.replaceFirstChar { it.uppercase() }
                continue
            }
            if (head.length >= MIN_NAME) name = head
            break
        }
        // «El Palacio de Buckingham es el corazón de la monarquía»: hasta el verbo.
        SENTENCE.find(name)?.takeIf { it.range.first >= MIN_NAME }?.let { name = name.substring(0, it.range.first) }
        // "Discover India Catalina" es la India Catalina: el reclamo sobra, y
        // dicho en voz alta suena a anuncio.
        LEADS.firstOrNull { name.startsWith(it, ignoreCase = true) && name.length > it.length + MIN_NAME }
            ?.let { name = name.substring(it.length).trim() }
        return name.trimEnd(':', '-', '–', '|', '.', ',', ' ').trim()
            // «"Lock & Co"» entero entre comillas, sin ellas; las de en medio se quedan.
            .let { if (it.length > 2 && it.first() == '"' && it.indexOf('"', 1) == it.lastIndex) it.substring(1, it.lastIndex) else it }
    }

    private val BRAND = Regex("\\s*[-–|]\\s*(Secret World|Mundo Secreto|Mondo Segreto)\\s*$", RegexOption.IGNORE_CASE)
    private val SEPARATOR = Regex("\\s*[:|]\\s+|\\s+—\\s+")
    private val SENTENCE = Regex(",? (es|è|is) (seguramente |probablemente )?(el|la|un|una|uno|los|las|il|lo|the|a|an|l['’]\\p{L}+) ", RegexOption.IGNORE_CASE)
    private val JSON_TEXT = Regex("\"description\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)")
    /** «### Historia y orígenes»: título de un apartado, no una frase. */
    private val HEADING = Regex("(?m)^\\s*#{1,6}\\s.*$")
    private val TAG = Regex("<[^>]+>")
    private val ENTITIES = listOf(
        "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&#039;" to "'", "&apos;" to "'", "&rsquo;" to "’", "&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">",
    )
    /** Platos y productos típicos. */
    private val NOT_PLACES = setOf(21, 22)

    /** En español y en inglés. */
    private val CITIES = mapOf(
        "Londra" to ("Londres" to "London"), "London" to ("Londres" to "London"), "Parigi" to ("París" to "Paris"), "Paris" to ("París" to "Paris"),
        "Roma" to ("Roma" to "Rome"), "Firenze" to ("Florencia" to "Florence"), "Venezia" to ("Venecia" to "Venice"), "Milano" to ("Milán" to "Milan"),
        "Napoli" to ("Nápoles" to "Naples"), "Torino" to ("Turín" to "Turin"), "Genova" to ("Génova" to "Genoa"), "Bologna" to ("Bolonia" to "Bologna"),
        "Città del Vaticano" to ("Ciudad del Vaticano" to "Vatican City"), "Lisbona" to ("Lisboa" to "Lisbon"), "Barcellona" to ("Barcelona" to "Barcelona"),
        "Siviglia" to ("Sevilla" to "Seville"), "Granata" to ("Granada" to "Granada"), "Berlino" to ("Berlín" to "Berlin"), "Monaco di Baviera" to ("Múnich" to "Munich"),
        "Praga" to ("Praga" to "Prague"), "Atene" to ("Atenas" to "Athens"), "Amsterdam" to ("Ámsterdam" to "Amsterdam"), "New York" to ("Nueva York" to "New York"),
        "Edimburgo" to ("Edimburgo" to "Edinburgh"), "Dublino" to ("Dublín" to "Dublin"), "Bruxelles" to ("Bruselas" to "Brussels"),
    )

    private val LEADS = listOf("Discover ", "Explore ", "Visit ", "Descubre ", "Descubra ", "Explora ", "Visita ", "Scopri ", "Esplora ")

    private fun String.stripMarkdown(): String = this
        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
        .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("[*_`#>]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** Corta por final de frase, no a mitad de palabra: se va a leer en voz alta. */
    private fun String.firstSentences(limit: Int): String {
        if (length <= limit) return this
        val cut = substring(0, limit)
        val lastStop = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        return if (lastStop > limit / 2) cut.substring(0, lastStop + 1) else "${cut.trimEnd()}…"
    }

    private const val IMAGE_BASE = "https://sworld.co.uk/img/img/"
    private const val MIN_NAME = 4
    private const val WORDS_PER_MINUTE = 150
    private const val MAX_CHARS = 700
    private const val MIN_CHARS = 80
}
