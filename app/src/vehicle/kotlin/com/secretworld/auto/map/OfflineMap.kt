package com.secretworld.auto.map

import android.content.Context
import com.secretworld.auto.domain.Coordinates

/** En el vehículo no hay mapa propio: no hay mapa que guardar. */
object OfflineMap {

    /** Si esta build tiene mapa que guardar. */
    const val available = false

    @Suppress("UNUSED_PARAMETER")
    suspend fun save(context: Context, zone: String, center: Coordinates, radiusKm: Double, night: Boolean, keep: Int): Boolean = true
}
