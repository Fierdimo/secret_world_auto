package com.secretworld.auto.core.data

import android.content.Context
import com.secretworld.auto.domain.VoiceLanguage

/** Lo que el modelo ya leyó de cada lugar, para no leerlo dos veces. Solo en el dispositivo. */
class PlaceNotes(context: Context) {

    private val prefs = context.getSharedPreferences("place_notes", Context.MODE_PRIVATE)

    /** El dato curioso; vacío si se leyó y no salió ninguno que valga, `null` si no se ha leído. */
    fun fact(id: String, language: VoiceLanguage): String? = prefs.getString("short.${language.code}.$id", null)

    fun fact(id: String, language: VoiceLanguage, text: String) = prefs.edit().putString("short.${language.code}.$id", text).apply()

    /** Si no es para niños; `null` si no se ha leído. */
    fun unfit(id: String): Boolean? = if (prefs.contains(UNFIT + id)) prefs.getBoolean(UNFIT + id, false) else null

    fun unfit(id: String, unfit: Boolean) = prefs.edit().putBoolean(UNFIT + id, unfit).apply()

    /** Todos los que no son para niños. */
    fun unfit(): Set<String> = prefs.all.filter { (key, value) -> key.startsWith(UNFIT) && value == true }.keys.mapTo(HashSet()) { it.removePrefix(UNFIT) }

    private companion object {
        const val UNFIT = "unfit."
    }
}
