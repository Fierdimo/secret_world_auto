package com.secretworld.auto.feature.car

import android.graphics.Color
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory

/**
 * El estilo oscuro de OpenFreeMap deja calles y agua casi del color del fondo y
 * de noche no hay quien se sitúe: las calles se aclaran un poco y el agua se
 * vuelve azul oscuro, sin perder lo oscuro. Los parques, verde muy oscuro: la
 * textura de bosque del estilo salía morada. Lo usan el mapa del coche y el del
 * teléfono.
 */
object NightMap {

    fun brighten(style: Style) {
        NIGHT_STREETS.forEach { (id, color) ->
            style.getLayerAs<LineLayer>(id)?.setProperties(PropertyFactory.lineColor(color))
        }
        style.removeLayer("landcover_wood")
        style.getLayerAs<FillLayer>("landuse_park")?.setProperties(PropertyFactory.fillColor(NIGHT_PARK))
        style.getLayerAs<FillLayer>("water")?.setProperties(PropertyFactory.fillColor(NIGHT_WATER))
        style.getLayerAs<LineLayer>("waterway")?.setProperties(PropertyFactory.lineColor(NIGHT_WATER))
    }

    private val NIGHT_PARK = Color.rgb(0x14, 0x20, 0x19)
    private val NIGHT_WATER = Color.rgb(0x12, 0x22, 0x38)
    /** Las capas de calles del estilo oscuro y su color más claro: más claras cuanto más importantes. */
    private val NIGHT_STREETS = mapOf(
        "highway_path" to Color.rgb(0x2C, 0x2E, 0x31),
        "highway_minor" to Color.rgb(0x38, 0x3B, 0x40),
        "highway_major_subtle" to Color.rgb(0x38, 0x3B, 0x40),
        "highway_major_casing" to Color.rgb(0x26, 0x28, 0x2B),
        "highway_major_inner" to Color.rgb(0x4A, 0x4E, 0x55),
        "highway_motorway_subtle" to Color.rgb(0x38, 0x3B, 0x40),
        "highway_motorway_casing" to Color.rgb(0x2A, 0x2C, 0x30),
        "highway_motorway_inner" to Color.rgb(0x5A, 0x5F, 0x67),
    )
}
