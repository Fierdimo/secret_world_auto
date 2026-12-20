package com.secretworld.auto.domain

import java.text.Normalizer

/**
 * Cambiar hasta dónde mira el mapa de viva voz: «amplía el radio», «radio de
 * diez kilómetros», «busca hasta 5 km», «más lejos». Solo decide; cambiarlo es
 * cosa del mapa, que lo lleva a uno de sus [STEPS].
 */
object RadiusRequests {

    /** Los pasos del mapa, los mismos que en la app de Secret World. */
    val STEPS = listOf(1, 2, 3, 5, 10, 15, 25, 50, 100, 200, 300)

    sealed interface Change {
        data class To(val km: Int) : Change
        data object Wider : Change
        data object Narrower : Change
    }

    fun parse(heard: String): Change? {
        val plain = " " + plain(heard) + " "
        val words = plain.trim().split(' ')
        val km = kilometres(words)
        val aboutRadius = RADIUS.any { it in plain }
        return when {
            aboutRadius && km != null -> Change.To(km)
            aboutRadius && WIDER.any { it in plain } -> Change.Wider
            aboutRadius && NARROWER.any { it in plain } -> Change.Narrower
            // «Hasta 5 kilómetros», sin decir qué buscar.
            km != null && UP_TO.any { it in plain } && UNITS.any { " $it " in plain } && words.size <= 6 -> Change.To(km)
            words.size <= 3 && FARTHER.any { it in plain } -> Change.Wider
            words.size <= 3 && CLOSER.any { it in plain } -> Change.Narrower
            else -> null
        }
    }

    /** El paso del mapa más cercano a lo pedido; entre dos, el mayor. */
    fun snap(km: Int): Int = STEPS.reversed().minBy { kotlin.math.abs(it - km) }

    fun wider(km: Int): Int = STEPS.firstOrNull { it > km } ?: STEPS.last()

    fun narrower(km: Int): Int = STEPS.lastOrNull { it < km } ?: STEPS.first()

    /** Lo que se dice al cambiarlo. */
    fun changed(km: Int, language: VoiceLanguage): String = if (km == 1) language.say(
        en = "Okay, now I'm looking within 1 kilometre.",
        es = "Vale, ahora miro hasta 1 kilómetro.",
        it = "Va bene, ora guardo fino a 1 chilometro.",
    ) else language.say(
        en = "Okay, now I'm looking within $km kilometres.",
        es = "Vale, ahora miro hasta $km kilómetros.",
        it = "Va bene, ora guardo fino a $km chilometri.",
    )

    private fun kilometres(words: List<String>): Int? {
        words.forEach { word -> word.toIntOrNull()?.let { return it } }
        // «Veinticinco», «twenty five», «cento»: lo más largo primero.
        val text = " " + words.joinToString(" ") + " "
        return NUMBERS.entries.sortedByDescending { it.key.length }.firstOrNull { " ${it.key} " in text }?.value
    }

    private fun plain(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .map { if (it.isLetterOrDigit() || it.isWhitespace()) it else ' ' }
            .filter { it.isLetterOrDigit() || it == ' ' }
            .joinToString("")
            .split(' ').filter { it.isNotBlank() }.joinToString(" ")

    private val RADIUS = listOf(" radio ", " radius ", " raggio ", " alcance ", " distancia de busqueda ")
    private val WIDER = listOf(" ampli", " aument", " agrand", " mas grande", " mas lejos", " wider", " bigger", " increase", " expand", " allarg", " aument", " piu grande")
    private val NARROWER = listOf(" reduc", " dismin", " achic", " mas pequeno", " mas cerca", " smaller", " narrow", " decrease", " reduce", " riduc", " diminu", " piu piccolo")
    private val UP_TO = listOf(" hasta ", " a menos de ", " up to ", " within ", " fino a ", " entro ")
    private val UNITS = listOf("km", "kilometros", "kilometro", "kilometers", "kilometres", "kilometer", "kilometre", "chilometri", "chilometro")
    private val FARTHER = listOf(" mas lejos ", " farther ", " further ", " piu lontano ")
    private val CLOSER = listOf(" mas cerca ", " closer ", " piu vicino ")

    private val NUMBERS = mapOf(
        "uno" to 1, "un" to 1, "una" to 1, "one" to 1, "dos" to 2, "two" to 2, "due" to 2, "tres" to 3, "three" to 3, "tre" to 3,
        "cinco" to 5, "five" to 5, "cinque" to 5, "diez" to 10, "ten" to 10, "dieci" to 10,
        "quince" to 15, "fifteen" to 15, "quindici" to 15, "veinte" to 20, "twenty" to 20, "venti" to 20,
        "veinticinco" to 25, "twenty five" to 25, "venticinque" to 25, "cincuenta" to 50, "fifty" to 50, "cinquanta" to 50,
        "cien" to 100, "ciento" to 100, "hundred" to 100, "one hundred" to 100, "cento" to 100,
        "doscientos" to 200, "two hundred" to 200, "duecento" to 200, "trescientos" to 300, "three hundred" to 300, "trecento" to 300,
    )
}
