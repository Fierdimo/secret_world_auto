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
