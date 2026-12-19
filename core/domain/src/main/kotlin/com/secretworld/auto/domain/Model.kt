package com.secretworld.auto.domain

/** Un punto sobre la Tierra. Sin dependencias de plataforma: esto es dominio puro. */
data class Coordinates(val latitude: Double, val longitude: Double) {

    /** Distancia en metros por la fórmula del haversine. */
    fun distanceTo(other: Coordinates): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(other.latitude - latitude)
        val dLon = Math.toRadians(other.longitude - longitude)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(latitude)) * Math.cos(Math.toRadians(other.latitude)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    /** Rumbo inicial hacia otro punto, en grados [0, 360). */
    fun bearingTo(other: Coordinates): Double {
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)
        val dLon = Math.toRadians(other.longitude - longitude)
        val y = Math.sin(dLon) * Math.cos(lat2)
        val x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon)
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0
    }
}

/**
 * Idioma de voz. La v1 sintetiza inglés e italiano (SPEC RF-1.7); el español
 * entró para poder probar en Colombia, donde está el banco de pruebas.
 */
enum class VoiceLanguage(val code: String) {
    ENGLISH("en"),
    ITALIAN("it"),
    SPANISH("es");

    companion object {
        fun fromTag(tag: String?): VoiceLanguage? =
            entries.firstOrNull { tag != null && tag.lowercase().startsWith(it.code) }
    }

    /**
     * Lo mismo dicho en cada idioma. Obliga a dar los tres: un idioma nuevo que
     * se olvide en una frase no compila, en vez de salir en inglés.
     */
    fun <T> say(en: T, es: T, it: T): T = when (this) {
        ENGLISH -> en
        SPANISH -> es
        ITALIAN -> it
    }
}

/**
 * Un lugar narrable. [narrationSeconds] es la duración estimada del segmento;
 * el producto trabaja con 60 a 90 segundos (SPEC RF-1.5).
 */
data class Place(
    val id: String,
    val name: String,
    val position: Coordinates,
    val narrationSeconds: Int,
    val languages: Set<VoiceLanguage>,
    /** Ciudad, para situar al usuario sin abrir nada. */
    val city: String? = null,
    /** Foto de portada. En una pantalla de coche la imagen hace la mitad del trabajo. */
    val imageUrl: String? = null,
    /** Texto de la ficha. La narración se deriva de aquí. */
    val summary: String? = null,
    /**
     * Idioma en que está escrito [summary], si se sabe. Cuando no coincide con
     * el de la voz, hay que traducir antes de narrar.
     */
    val contentLanguage: VoiceLanguage? = null,
    /** Qué es, cuando viene de una búsqueda: "comida rápida", "bar", "gasolinera". */
    val kind: String? = null,
    /** Dirección corta, para decirla al enumerar resultados de búsqueda. */
    val address: String? = null,
    /** Lo que el mapa sabe de un sitio buscado, con las claves de OpenStreetMap: `stars`, `cuisine`, `website`… */
    val tags: Map<String, String> = emptyMap(),
) {
    fun hasNarrationIn(language: VoiceLanguage): Boolean = language in languages

    /** Si la ficha viene de Wikipedia: su texto es CC BY-SA y hay que decirlo al enseñarlo. */
    val isFromWikipedia: Boolean get() = id.startsWith(WIKIPEDIA_PREFIX)

    companion object {
        /** El principio del id de lo que viene de Wikipedia ("wiki:es:1488483"). */
        const val WIKIPEDIA_PREFIX = "wiki:"
    }
}

/** Estado del vehículo, tal y como lo necesita el dominio. */
data class VehicleState(
    val position: Coordinates,
    /** Rumbo en grados [0, 360). Null si el vehículo está parado y no hay rumbo fiable. */
    val headingDegrees: Double?,
    val speedMetersPerSecond: Double,
    val parked: Boolean,
    /** Lo que el sistema del coche restringe ahora. `null` si no lo dice: un móvil, o un coche sin ese dato. */
    val limits: DrivingLimits? = null,
) {
    val drivingMode: DrivingMode
        get() = if (parked) DrivingMode.PARKED else DrivingMode.DRIVING

    /** Lo que hay que restringir: nada detenido; en marcha, lo que diga el coche o, si no dice, todo. */
    val activeLimits: DrivingLimits
        get() = if (parked) DrivingLimits.NONE else limits ?: DrivingLimits.ALL
}

/**
 * Las restricciones de interfaz al conducir (las `CarUxRestrictions` de Android
 * Automotive). Dependen de la región: en Europa, por ejemplo, se permite buscar
 * al conducir y en Norteamérica no. La app no decide cuáles: aplica las que
 * manda el sistema.
 */
data class DrivingLimits(
    /** Sin filtrar listas: las pestañas de búsqueda. */
    val noFiltering: Boolean,
    /** Sin ajustes ni configuración: ajustes, edición de itinerarios. */
    val noSetup: Boolean,
    /** Contenido limitado: listas cortas, sin textos largos. */
    val limitContent: Boolean,
    /** Textos cortos. */
    val limitStringLength: Boolean,
    /** Sin teclado. */
    val noKeyboard: Boolean,
    /** Sin enseñar lo dicho por voz transcrito. */
    val noVoiceTranscription: Boolean,
) {
    /** Cuántos sitios caben en una lista. */
    val maxItems: Int get() = if (limitContent) LIMITED_ITEMS else Int.MAX_VALUE

    companion object {
        const val LIMITED_ITEMS = 3
        val NONE = DrivingLimits(false, false, false, false, false, false)
        val ALL = DrivingLimits(true, true, true, true, true, true)
    }
}

enum class DrivingMode { PARKED, DRIVING }

/**
 * Si el coche está detenido, con lo que se sepa, en este orden: lo que dice el
 * sistema —que pida o no una interfaz para conducir, la señal de las normas de
 * distracción—, si no la marcha, y si no el GPS.
 */
object DrivingSignals {
    fun parked(interfaceRestricted: Boolean?, inPark: Boolean?, gpsParked: Boolean): Boolean = when {
        interfaceRestricted != null -> !interfaceRestricted
        inPark != null -> inPark
        else -> gpsParked
    }
}
