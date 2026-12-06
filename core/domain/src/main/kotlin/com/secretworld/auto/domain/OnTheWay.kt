package com.secretworld.auto.domain

import kotlin.math.cos

/**
 * Lo que hay entre una parada y la siguiente.
 *
 * El trayecto no es un hueco entre paradas: al anunciar la siguiente se dice
 * qué se va a ver por el camino, y luego [PassingBy] avisa al pasar. Solo los
 * nombres —la historia, si se pide—, y como mucho dos: es una frase, no una
 * lista.
 *
 * El camino es la línea recta: la ruta la calcula el navegador, que no la
 * comparte. En ciudad, con un pasillo de unos cientos de metros, basta.
 */
object OnTheWay {

    fun between(
        from: Coordinates,
        to: Coordinates,
        candidates: List<Place>,
        exclude: Set<String> = emptySet(),
        corridorMeters: Double = 250.0,
        limit: Int = 2,
    ): List<Place> {
        val metersPerDegreeLat = 111_320.0
        val metersPerDegreeLon = 111_320.0 * cos(Math.toRadians(from.latitude))
        fun local(p: Coordinates) = Pair((p.longitude - from.longitude) * metersPerDegreeLon, (p.latitude - from.latitude) * metersPerDegreeLat)
        val (ex, ey) = local(to)
        val length2 = ex * ex + ey * ey
        if (length2 < MIN_LEG_M * MIN_LEG_M) return emptyList()
        return candidates.asSequence()
            .filter { it.id !in exclude }
            .mapNotNull { place ->
                val (px, py) = local(place.position)
                // Cuánto del trayecto se ha hecho al tenerlo al lado, y a qué distancia queda.
                val along = (px * ex + py * ey) / length2
                // Ni pegado a la salida ni a la llegada: eso ya son las paradas.
                if (along < EDGE || along > 1 - EDGE) return@mapNotNull null
                val dx = px - along * ex
                val dy = py - along * ey
                if (dx * dx + dy * dy > corridorMeters * corridorMeters) null else along to place
            }
            .distinctBy { (_, place) -> place.name.lowercase().trim() }
            .sortedBy { (along, _) -> along }
            .map { (_, place) -> place }
            .take(limit)
            .toList()
    }

    /** Por debajo, el trayecto es cruzar la calle: no hay "camino" que contar. */
    private const val MIN_LEG_M = 300.0
    private const val EDGE = 0.1
}
