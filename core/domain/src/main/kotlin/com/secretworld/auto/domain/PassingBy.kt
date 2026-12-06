package com.secretworld.auto.domain

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Avisar de lo que se va a ver **ahora**, al pasar por delante.
 *
 * Es un aviso corto —de qué lado, qué es y una frase— que termina cuando el
 * sitio está a la vista, y una pregunta: la historia entera solo si se pide.
 * Lo que hace distinto a un copiloto de una audioguía no es cuánto cuenta, sino
 * que lo diga cuando se ve.
 *
 * Por eso no basta con la distancia (eso hace [TourQueue]): cuenta por dónde va
 * a pasar el coche. Se descompone la posición del sitio respecto al rumbo:
 * **a lo largo**, cuánto falta para tenerlo al lado, y **de lado**, a cuánto
 * queda de la calle. Lo que queda detrás o lejos de la calle no se ve, y no se
 * dice.
 */
class PassingBy(
    /** Más lejos de la calle que esto, no se ve desde el coche. */
    private val visibleMeters: Double = 250.0,
    /** Con cuánta antelación se avisa: lo que dura el aviso y un poco más. */
    private val windowSeconds: Double = 20.0,
    /** Por debajo, se está parado o en un atasco: ahí se pregunta, no se avisa. */
    private val minimumSpeedMetersPerSecond: Double = 3.0,
) {

    enum class Side { LEFT, RIGHT, AHEAD }

    data class Cue(val place: Place, val side: Side, val secondsToPass: Double)

    /** El próximo sitio por el que se va a pasar, si hay que avisar de alguno ya. */
    fun next(vehicle: VehicleState, candidates: List<Place>, alreadyCued: Set<String>): Cue? {
        if (vehicle.parked || vehicle.speedMetersPerSecond < minimumSpeedMetersPerSecond) return null
        val heading = vehicle.headingDegrees ?: return null
        return candidates.asSequence()
            .filter { it.id !in alreadyCued }
            .mapNotNull { cueFor(vehicle, heading, it) }
            .minByOrNull { it.secondsToPass }
    }

    private fun cueFor(vehicle: VehicleState, heading: Double, place: Place): Cue? {
        val distance = vehicle.position.distanceTo(place.position)
        // Ángulo respecto al rumbo, en (-180, 180]: negativo a la izquierda.
        val angle = ((vehicle.position.bearingTo(place.position) - heading + 540.0) % 360.0) - 180.0
        val radians = Math.toRadians(angle)
        val along = distance * cos(radians)
        val across = distance * abs(sin(radians))
        if (along < 0 || across > visibleMeters) return null
        val seconds = along / vehicle.speedMetersPerSecond
        if (seconds > windowSeconds) return null
        val side = when {
            across < AHEAD_METERS -> Side.AHEAD
            angle < 0 -> Side.LEFT
            else -> Side.RIGHT
        }
        return Cue(place, side, seconds)
    }

    companion object {
        /** Tan cerca de la línea del rumbo, el sitio está delante, no a un lado. */
        private const val AHEAD_METERS = 40.0
        private const val MIN_TEASER_WORDS = 6
        private val PARENTHESES = Regex("\\s*[(\\[][^()\\[\\]]*[)\\]]")
        private val FIRST_SENTENCE = Regex("^.*?[.!?](?=\\s|$)")
        /** «…, also known as X, is…»: sin el paréntesis que traía el nombre se queda cojo. */
        private val AKA = Regex(",?\\s*(also known as|conocid[oa] como|también llamad[oa]|detto anche|nota anche come|noto anche come)[^,.]*,?", RegexOption.IGNORE_CASE)

        /**
         * Una frase para el aviso: la primera del texto, sin paréntesis
         * —pronunciaciones, fechas, nombres en otro idioma— y solo si es corta.
         * Si es larga no se recorta: media frase suena a error. Entonces el aviso
         * va sin ella.
         */
        fun teaser(text: String, maxWords: Int = 22): String? {
            var clean = text
            while (true) {
                val next = PARENTHESES.replace(clean, "")
                if (next == clean) break
                clean = next
            }
            clean = AKA.replace(clean, "").replace(Regex("\\s+"), " ").replace(" ,", ",").trim()
            val sentence = FIRST_SENTENCE.find(clean)?.value ?: return null
            val words = sentence.split(' ').size
            // Muy corta suele ser una abreviatura cortada: «Basilica of St.».
            if (words < MIN_TEASER_WORDS || words > maxWords) return null
            return sentence
        }
    }
}
