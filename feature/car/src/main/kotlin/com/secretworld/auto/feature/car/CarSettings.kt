package com.secretworld.auto.feature.car

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Los ajustes que se eligen en el teléfono y obedece el coche. Mismo fichero y
 * mismas claves que en Pleos. El teléfono y el coche viven en el mismo proceso,
 * así que un cambio llega al coche al momento, sin reabrir nada.
 *
 * El idioma no está aquí: es el idioma de la app de Android, que cambia a la vez
 * las pantallas del coche, la voz y lo que se narra.
 */
object CarSettings {

    private var passingCues: MutableStateFlow<Boolean>? = null
    private var understanding: MutableStateFlow<Boolean>? = null

    /** Avisar de lo que hay a cada lado al pasar. */
    @Synchronized
    fun passingCues(context: Context): StateFlow<Boolean> =
        passingCues ?: MutableStateFlow(prefs(context).getBoolean(PASSING_CUES_KEY, true)).also { passingCues = it }

    fun setPassingCues(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(PASSING_CUES_KEY, on).apply()
        (passingCues(context) as MutableStateFlow).value = on
    }

    /** Usar Gemma 4, si está bajado, para lo que la gramática no entiende. */
    @Synchronized
    fun understanding(context: Context): StateFlow<Boolean> =
        understanding ?: MutableStateFlow(prefs(context).getBoolean(UNDERSTANDING_KEY, true)).also { understanding = it }

    fun setUnderstanding(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(UNDERSTANDING_KEY, on).apply()
        (understanding(context) as MutableStateFlow).value = on
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val FILE = "settings"
    private const val PASSING_CUES_KEY = "passing_cues"
    private const val UNDERSTANDING_KEY = "understanding_gemma4"
}
