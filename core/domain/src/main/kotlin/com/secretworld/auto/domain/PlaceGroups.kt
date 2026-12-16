package com.secretworld.auto.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Los sitios que en un mapa se taparían, juntos en uno. Depende del zoom y no de
 * dónde está la cámara: al mover el mapa, los grupos no cambian.
 */
object PlaceGroups {

    /** @param lead el que da la cara, en cuyo sitio se pinta. @param members todos, con él. */
    data class Group(val lead: Int, val members: List<Int>)

    /**
     * @param first en qué orden se elige quién da la cara: los índices de [places], todos.
     * @param zoom el del mapa, con teselas de 512.
     * @param apart lo que hay, al menos, entre dos grupos: en dp.
     */
    fun of(places: List<Coordinates>, first: List<Int>, zoom: Double, apart: Double): List<Group> {
        val world = TILE * 2.0.pow(zoom)
        val x = DoubleArray(places.size) { (places[it].longitude + 180) / 360 * world }
        val y = DoubleArray(places.size) {
            val lat = Math.toRadians(places[it].latitude)
            (1 - ln(tan(lat) + 1 / cos(lat)) / PI) / 2 * world
        }
        fun away(a: Int, b: Int) = hypot(x[a] - x[b], y[a] - y[b])
        val leads = mutableListOf<Int>()
        first.forEach { i -> if (leads.none { away(it, i) < apart }) leads += i }
        // Cada uno con el más cercano de los que dan la cara, no con el primero que lo alcanza.
        val members = leads.associateWith { mutableListOf<Int>() }
        first.forEach { i -> leads.minByOrNull { away(it, i) }?.let { members.getValue(it) += i } }
        return members.map { (lead, all) -> Group(lead, all) }
    }

    private const val TILE = 512.0
}
