package com.secretworld.auto.core.data

/**
 * Si un artículo de Wikipedia es un sitio que se visita. Tener coordenadas no
 * basta: en Londres salían Amnistía Internacional y BP, y en Kioto, Nintendo. Ni
 * el tipo que declara el artículo: casi todos dicen «landmark», y el Coliseo, en
 * inglés, nada. Se mira qué **es**, por su nombre y su descripción corta, en los
 * idiomas de la app.
 */
internal object Visitable {

    enum class Verdict { YES, NO, UNSURE }

    fun of(title: String, description: String?): Verdict {
        if (description != null && NOT.containsMatchIn(description) || NOT.containsMatchIn(title)) return Verdict.NO
        if (description != null && IS.containsMatchIn(description) || IS.containsMatchIn(title)) return Verdict.YES
        // Con descripción y sin nada de lo que se visita, no lo es; sin ella, lo dirá el texto.
        return if (description.isNullOrBlank()) Verdict.UNSURE else Verdict.NO
    }

    /** Lo mismo por la primera frase del artículo, para los que no traen descripción. */
    fun byText(extract: String): Boolean = extract.take(FIRST).let { IS.containsMatchIn(it) && !NOT.containsMatchIn(it) }

    /** Ya no está: lo primero que se dice de él es que **fue**. De lo que sigue en pie se dice que es. */
    fun gone(extract: String): Boolean = VERB.find(extract.take(FIRST))?.value?.lowercase() in PAST

    /**
     * Se visita, pero pocos viajan por ello: teatros, bibliotecas y cementerios
     * salen muy arriba porque los enlaza la biografía de cada actor, autor o difunto.
     * Y la obra va después del museo que la guarda: la Venus de Milo, del Louvre.
     */
    fun minor(title: String, description: String?): Boolean =
        MINOR.containsMatchIn(title) || description != null && ARTWORK.containsMatchIn(description) && !IS.containsMatchIn(title)

    private const val FIRST = 180

    private val IS = words(
        // español
        "museo", "pinacoteca", "galería", "catedral", "basílica", "iglesia", "templo", "santuario", "capilla", "abadía", "monasterio", "convento",
        "ermita", "mezquita", "sinagoga", "baptisterio", "palacio", "castillo", "alcázar", "fortaleza", "fuerte", "murallas?", "torre", "puerta", "arco",
        "puente", "plaza", "parque", "jardín", "jardines", "monumento", "estatua", "escultura", "teatro", "ópera", "anfiteatro", "foro", "yacimiento",
        "ruinas", "rascacielos", "mirador", "cerro", "colina", "montaña", "isla", "playa", "lago", "laguna", "ciénaga", "bahía", "cementerio", "mercado",
        "barrio", "catacumbas", "ascensor", "elevador", "funicular", "noria", "zoológico", "acuario", "observatorio", "faro", "residencia oficial", "mansión", "edificio", "biblioteca", "calle", "avenida",
        "vía pública", "vía urbana", "fuente", "escalinata", "centro histórico", "sala de conciertos", "estudios de grabación", "sede del parlamento", "lugar de encuentro del parlamento",
        // inglés
        "museums?", "gallery", "cathedral", "(arch)?basilica", "church", "temple", "shrine", "chapel", "abbey", "monastery", "mosque", "synagogue", "palace",
        "castle", "fortress", "fort", "city walls?", "tower", "gate", "arch", "bridge", "square", "piazza", "park", "gardens?", "monument", "statue", "sculpture",
        "memorial", "theat(re|er)", "opera house", "amphitheat(re|er)", "forum", "ruins", "archaeological", "skyscraper", "hill", "mountain", "island", "beach",
        "lake", "cemetery", "market", "neighbou?rhood", "zoo", "aquarium", "observatory", "lighthouse", "residence", "building", "library", "street", "avenue",
        "fountain", "concert hall", "arts venue", "observation wheel", "recording studios?", "steps", "centre of rome",
        // italiano
        "musei", "galleria", "cattedrale", "chiesa", "tempio", "cappella", "abbazia", "monastero", "moschea", "sinagoga", "battistero", "palazzo", "castello",
        "fortezza", "mura", "porta", "ponte", "parco", "giardin[oi]", "statua", "scultura", "anfiteatro", "sito archeologico", "rovine", "grattacielo",
        "colli", "colle", "collina", "isola", "spiaggia", "cimitero", "mercato", "quartiere", "residenza", "strada", "fontana", "scalinata", "villa", "loggia", "luogo di culto",
        "complesso monumentale", "edificio religioso",
    )

    private val NOT = words(
        "empresa", "compañía", "corporación", "multinacional", "organización", "organismo", "sociedad", "agencia", "federación", "desarrollador[a]?",
        "casa de moda", "casa de subastas", "cadena", "mercado de valores", "club", "equipo de fútbol", "estadio", "recinto deportivo", "arena deportiva",
        "universidad", "escuela", "liceo", "colegio", "instituto", "academia", "conservatorio", "diócesis", "patriarcado", "incendio", "descarrilamiento", "accidente", "atentado", "boda real", "santa sede", "poder legislativo", "órgano legislativo",
        "protesta", "movimiento", "municipio de londres", "circuito de broadway", "festival", "conspiración", "partido político", "ministerio", "estación", "aeropuerto", "hospital", "hotel",
        "company", "corporation", "multinational", "organi[sz]ation", "society", "agency", "federation", "developer", "fashion house", "auction house",
        "chain", "stock exchange", "stadium", "football", "university", "school", "academy", "diocese", "patriarchate", "fire", "hoax", "derailment", "assassination", "royal wedding", "holy see", "legislature", "legislative body", "parliament of the united kingdom", "protest",
        "london borough", "ceiling", "tournament", "religious order", "congregation", "newspaper", "broadcaster",
        "broadcasting", "radio service", "station", "airport", "prelature", "house of the (uk|italian) parliament",
        "azienda", "società", "organizzazione", "ente", "agenzia", "federazione", "casa di moda", "impianto sportivo", "università", "scuola", "accademia",
        "istituto", "liceo", "collegio", "diocesi", "patriarcato", "attentato", "incidente", "matrimonio", "santa sede", "borgo di londra", "borgo londinese", "squadra", "stazione", "aeroporto", "ospedale",
    )

    private val MINOR = words(
        "teatro", "biblioteca", "cementerio", "estudios", "avenida", "calle", "theat(re|er)", "library", "cemetery", "studios", "avenue", "street",
        "cimitero", "hall", "opera house",
    )

    private val VERB = words("es", "son", "fue", "era", "fueron", "is", "are", "was", "were", "è", "sono", "fu", "furono")
    // «Era» no: «il Colosseo era il più grande anfiteatro», y ahí sigue.
    private val PAST = setOf("fue", "fueron", "was", "were", "fu", "furono")
    private val ARTWORK = words("escultura", "estatua", "grupo escultórico", "fresco", "pintura", "cuadro", "sculpture", "statue", "painting", "scultura", "statua", "gruppo scultoreo", "affresco", "dipinto")

    /** Palabras enteras; `\b` no vale: en Java no siempre cuenta las letras con tilde. */
    private fun words(vararg all: String) = Regex("(?<!\\p{L})(${all.joinToString("|")})(?!\\p{L})", RegexOption.IGNORE_CASE)
}
