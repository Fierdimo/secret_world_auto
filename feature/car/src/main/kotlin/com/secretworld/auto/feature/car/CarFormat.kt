package com.secretworld.auto.feature.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.model.CarColor
import androidx.car.app.model.ForegroundCarColorSpan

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

/**
 * Los tiempos, en color, como en Google Maps: se encuentran de un vistazo. El
 * dorado de Secret World. Solo en los textos
 * de las filas: los títulos no admiten color.
 */
internal fun timeColored(text: CharSequence): CharSequence = colored(text, TIME_COLOR)

/** Las distancias, en azul, para no confundirlas con los tiempos. */
internal fun distanceColored(text: CharSequence): CharSequence = colored(text, DISTANCE_COLOR)

private fun colored(text: CharSequence, color: CarColor): CharSequence {
    if (text.isEmpty()) return text
    val spanned = SpannableString(text)
    spanned.setSpan(ForegroundCarColorSpan.create(color), 0, spanned.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
    return spanned
}

// Android Auto pinta las tarjetas oscuras también de día: los tonos claros en los dos modos.
private val TIME_COLOR = CarColor.createCustom(0xFFE8B04B.toInt(), 0xFFE8B04B.toInt())
private val DISTANCE_COLOR = CarColor.createCustom(0xFF8AB4F8.toInt(), 0xFF8AB4F8.toInt())
