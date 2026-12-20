package com.secretworld.auto.domain

import java.text.Normalizer

/**
 * Moverse por las pantallas del móvil de viva voz: «ve al inicio», «atrás»,
 * «abre los ajustes». Para quien no puede o no quiere tocar la pantalla.
 * Solo decide a dónde; moverse es cosa de la pantalla.
 */
object ScreenRequests {

    enum class Target { HOME, BACK, TRIPS, DESTINATIONS, NEAR, SETTINGS, CAR }

    /** A qué pantalla se pide ir, o `null` si la frase no es eso. */
    fun parse(heard: String): Target? {
        val plain = " " + plain(heard) + " "
        val words = plain.trim().split(' ')
        return when {
            // La del coche antes que los ajustes: «ajustes del coche».
            CAR.any { it in plain } -> Target.CAR
            HOME.any { it in plain } || words.size <= 2 && words.any { it in HOME_ALONE } -> Target.HOME
            BACK.any { it in plain } || words.size <= 2 && words.any { it in BACK_ALONE } -> Target.BACK
            SETTINGS.any { it in plain } -> Target.SETTINGS
            DESTINATIONS.any { it in plain } -> Target.DESTINATIONS
            // Corto: «muéstrame los hoteles en el mapa» es una búsqueda.
            words.size <= 4 && NEAR.any { it in plain } -> Target.NEAR
            GO.any { plain.startsWith(it) } && TRIPS.any { it in plain } -> Target.TRIPS
            else -> null
        }
    }

    /**
     * «Entra en Londres», «abre Roma», «explora Florencia»: una ciudad que ver en
     * el mapa. Si se encadena —«abre destinos y entra en Londres»—, vale la última.
     * `null` si no se nombra una ciudad, o lo nombrado es una pantalla.
     */
    fun city(heard: String): String? {
        val plain = " " + plain(heard) + " "
        // La última forma de pedirlo que aparezca: «abre destinos y entra en Londres».
        val at = (CITY_ASKS.mapNotNull { ask -> plain.lastIndexOf(ask).takeIf { it >= 0 }?.let { it to it + ask.length } } +
            SHOW_STEM.findAll(plain).map { it.range.first to it.range.last + 1 })
            .maxByOrNull { it.first } ?: return null
        val rest = plain.substring(at.second).trim().split(' ').filter { it.isNotBlank() }
            .dropWhile { it in CITY_LINKS }
            .dropLastWhile { it in CITY_TAIL }
        if (rest.isEmpty() || rest.size > 3 || rest.any { it in NOT_CITIES }) return null
        val name = rest.joinToString(" ")
        // «Muéstrame hoteles en Londres» es una búsqueda, no la ciudad.
        if (VoiceGrammar.searchCategoryOf(name) != null || VoiceGrammar.searchCategoryOf(plain) != null) return null
        return name.takeIf { parse(name) == null && name.length >= 3 }
    }

    fun cityMissing(name: String, language: VoiceLanguage): String = language.say(
        en = "I can't find $name. Can you say it again?",
        es = "No encuentro $name. ¿Me lo repites?",
        it = "Non trovo $name. Me lo ripeti?",
    )

    /** Lo que se dice al llegar: el nombre de la pantalla, para saber dónde se está sin mirarla. */
    fun arrived(target: Target, language: VoiceLanguage): String = when (target) {
        Target.HOME -> language.say(en = "Home.", es = "Inicio.", it = "Inizio.")
        Target.BACK -> language.say(en = "Back.", es = "Atrás.", it = "Indietro.")
        Target.TRIPS -> language.say(en = "Itineraries.", es = "Itinerarios.", it = "Itinerari.")
        Target.DESTINATIONS -> language.say(en = "Destinations.", es = "Destinos.", it = "Destinazioni.")
        Target.NEAR -> language.say(en = "Near you.", es = "Cerca de ti.", it = "Vicino a te.")
        Target.SETTINGS -> language.say(en = "Settings.", es = "Ajustes.", it = "Impostazioni.")
        Target.CAR -> language.say(en = "In the car.", es = "En el coche.", it = "In auto.")
    }

    private fun plain(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .filter { it.isLetter() || it.isWhitespace() }
            .split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ")

    /** Formas de pedir ver una ciudad; lo que sigue es la ciudad. */
    private val CITY_ASKS = listOf(
        " entra en ", " entra a ", " entrar en ", " explora ", " explorar ", " abre ", " abreme ", " mira ", " ver ",
        " quiero ver ", " quiero conocer ", " quiero visitar ", " conocer ", " visitar ", " vamos a ver ",
        " que puedo ver en ", " que se puede ver en ", " que ver en ", " que hay que ver en ", " que hay en ", " que hay para ver en ",
        " que visitar en ", " que hacer en ", " que puedo hacer en ", " que me recomiendas en ", " sitios en ", " lugares en ",
        " sitios de ", " lugares de ", " sitios para ver en ",
        " open ", " explore ", " go into ", " show me ", " i want to see ", " what can i see in ", " what to see in ",
        " what is there in ", " what s in ", " what is in ", " things to do in ", " places in ", " visit ",
        " apri ", " esplora ", " entra in ", " fammi vedere ", " voglio vedere ", " cosa posso vedere a ", " cosa vedere a ",
        " cosa c e a ", " cosa c e da vedere a ", " posti a ", " visitare ",
    )

    /** «Muéstrame», «mústreme», «enséñame»: como los escribe el reconocedor, también pegado a «Sícret»: «secretmuéstrame». */
    private val SHOW_STEM = Regex("(mu?e?str\\w*|ensen\\w*|mostra\\w*) ")

    /** «… hoy», «… ahora»: no son parte del nombre. */
    private val CITY_TAIL = setOf("hoy", "ahora", "manana", "today", "now", "tomorrow", "oggi", "adesso", "domani", "por favor", "please")

    private val CITY_LINKS = setOf("la", "el", "ciudad", "de", "the", "city", "of", "citta", "di", "a", "en", "in", "me", "lo", "que", "hay", "algo", "cosas", "sitios", "lugares", "something", "things", "qualcosa")
    /** Lo que sigue a «abre»/«mira» y no es una ciudad. */
    private val NOT_CITIES = setOf(
        "itinerario", "itinerarios", "itinerary", "itineraries", "itinerari", "mapa", "map", "mappa", "ajustes", "settings",
        "destinos", "destinations", "inicio", "home", "radio", "radius", "lista", "list", "primero", "segundo", "tercero",
        "este", "esta", "this", "questo", "cerca", "near", "vicino", "hoteles", "restaurantes", "hotels", "restaurants",
        "los", "las", "guardados", "saved", "cuarto", "quinto", "otro", "otros", "uno", "one", "eso", "that", "aqui", "here", "alrededor", "around", "centro", "center", "centre",
    )

    private val HOME = listOf(
        " al inicio ", " el inicio ", " a inicio ", " la portada ", " pantalla principal ", " pantalla de inicio ", " pagina principal ",
        " go home ", " home screen ", " main screen ", " start screen ",
        " all inizio ", " schermata iniziale ", " pagina iniziale ", " alla home ",
    )
    private val HOME_ALONE = setOf("inicio", "portada", "home", "inizio")
    private val BACK = listOf(
        " atras ", " pantalla anterior ", " regresa ", " regresar ",
        " go back ", " previous screen ",
        " indietro ", " schermata precedente ",
    )
    private val BACK_ALONE = setOf("back", "volver", "vuelve")
    private val SETTINGS = listOf(" ajustes ", " configuracion ", " settings ", " impostazioni ")
    private val CAR = listOf(
        " ajustes del coche ", " pagina del coche ", " seccion del coche ", " en el coche ", " android auto ",
        " car settings ", " in the car ", " impostazioni auto ", " in auto ",
    )
    private val DESTINATIONS = listOf(" destinos ", " las ciudades ", " destinations ", " destinazioni ", " le citta ")
    private val NEAR = listOf(" cerca de ti ", " el mapa ", " explorar ", " explora ", " near you ", " the map ", " vicino a te ", " la mappa ")
    private val GO = listOf(" ve a ", " ir a ", " vamos a ", " abre ", " go to ", " open ", " vai a ", " apri ")
    private val TRIPS = listOf(" itinerarios ", " itineraries ", " itinerari ")
}
