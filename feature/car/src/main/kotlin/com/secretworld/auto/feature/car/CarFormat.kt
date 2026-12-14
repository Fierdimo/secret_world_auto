package com.secretworld.auto.feature.car

import java.util.Locale

/** Desde esta API del coche se puede pintar un mapa propio junto a la lista. */
internal const val OWN_MAP_API = 7

/**
 * Una duración para leerla de un vistazo: «45 min», «2 h», «1 h 18». En las
 * tarjetas del coche la letra es grande y no se puede cambiar: cuanto más corto
 * el texto, mejor se lee.
 */
internal fun shortDuration(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "$rest min"
        rest == 0 -> "$hours h"
        else -> "$hours h %02d".format(rest)
    }
}

/** La distancia en texto, para la etiqueta del mapa: «350 m», «1,2 km», «14 km». */
internal fun distanceText(meters: Double, locale: Locale = Locale.getDefault()): String = when {
    meters < 1_000 -> "${(meters / 10).toInt() * 10} m"
    meters < 10_000 -> "%.1f km".format(locale, meters / 1_000)
    else -> "${(meters / 1_000).toInt()} km"
}
