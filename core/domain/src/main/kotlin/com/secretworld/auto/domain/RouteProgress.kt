package com.secretworld.auto.domain

import kotlin.math.cos
import kotlin.math.hypot

/**
 * Por dónde va el coche en una ruta ya trazada: lo recorrido se borra sin volver
 * a pedirla, y solo si se sale de ella hace falta otra.
 */
object RouteProgress {

    /** @param ahead lo que queda, desde el coche. @param offMeters lo lejos que está el coche de la ruta. */
    data class Progress(val ahead: List<Coordinates>, val offMeters: Double)

    fun along(path: List<Coordinates>, at: Coordinates): Progress {
        if (path.size < 2) return Progress(path, path.firstOrNull()?.distanceTo(at) ?: Double.MAX_VALUE)
        // En metros alrededor del coche: a esta escala la Tierra es plana.
        val east = METERS_PER_DEGREE * cos(Math.toRadians(at.latitude))
        fun x(point: Coordinates) = (point.longitude - at.longitude) * east
        fun y(point: Coordinates) = (point.latitude - at.latitude) * METERS_PER_DEGREE
        var best = Double.MAX_VALUE
        var segment = 0
        for (index in 0 until path.lastIndex) {
            val (ax, ay) = x(path[index]) to y(path[index])
            val (dx, dy) = x(path[index + 1]) - ax to y(path[index + 1]) - ay
            val length = dx * dx + dy * dy
            val along = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
            val off = hypot(ax + along * dx, ay + along * dy)
            if (off < best) {
                best = off
                segment = index
            }
        }
        return Progress(listOf(at) + path.drop(segment + 1), best)
    }

    private const val METERS_PER_DEGREE = 111_320.0
}
