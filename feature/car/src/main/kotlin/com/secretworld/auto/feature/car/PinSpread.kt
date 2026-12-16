package com.secretworld.auto.feature.car

import android.graphics.PointF
import com.secretworld.auto.domain.Coordinates
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Projection
import kotlin.math.hypot

/**
 * Dónde se pinta cada sitio de un mapa. Los que en pantalla se tapan (el mismo
 * edificio, o dos muy cerca con el mapa lejos) se ponen en fila, uno al lado del
 * otro y centrados donde estaban, para poder tocar cada uno. Se calcula con el
 * mapa como está ahora; al acercarse se separan solos. Lo usan el mapa del
 * coche y el del teléfono.
 */
object PinSpread {

    /** @param step lo que tiene que haber, en píxeles, entre los centros de dos círculos. */
    fun place(projection: Projection, places: List<Coordinates>, step: Float): List<LatLng> {
        val exact = places.map { LatLng(it.latitude, it.longitude) }
        val points = exact.map(projection::toScreenLocation)
        val groups = mutableListOf<MutableList<Int>>()
        places.indices.forEach { i ->
            val near = groups.firstOrNull { group ->
                group.any { hypot(points[it].x - points[i].x, points[it].y - points[i].y) < step }
            }
            if (near != null) near += i else groups += mutableListOf(i)
        }
        val at = exact.toMutableList()
        groups.filter { it.size > 1 }.forEach { group ->
            val cx = group.map { points[it].x }.average().toFloat()
            val cy = group.map { points[it].y }.average().toFloat()
            // De izquierda a derecha como están de verdad; si coinciden, en su orden.
            group.sortedWith(compareBy({ points[it].x }, { it })).forEachIndexed { k, i ->
                at[i] = projection.fromScreenLocation(PointF(cx + (k - (group.size - 1) / 2f) * step, cy))
            }
        }
        return at
    }
}
