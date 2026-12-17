package com.secretworld.auto.core.data

import android.content.Context
import android.content.SharedPreferences
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.MealPlan
import com.secretworld.auto.domain.Pace
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Los itinerarios confirmados, guardados en el dispositivo: confirmar no es
 * arrancar, y se pueden armar en el hotel y empezar otro día, el que toque. El
 * más reciente primero.
 */
class SavedItineraries(context: Context) {

    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun newId(): String = UUID.randomUUID().toString()

    /**
     * Guarda [proposal] como [id]: si ya estaba —se cambió uno guardado—, lo
     * sustituye y sube arriba. [start], la hora de empezar, si se eligió.
     */
    fun save(id: String, proposal: ItineraryProposal, start: Int? = null) {
        val entry = JSONObject()
            .put("id", id)
            .put("savedAt", System.currentTimeMillis())
            .put("pace", (proposal.request.pace ?: Pace.NORMAL).name)
            .put("mealAfter", proposal.mealAfter ?: -1)
            .put("stays", JSONArray(proposal.stays))
            .put("title", proposal.title)
            .put("meal", proposal.meal?.let { JSONArray(it.options.map(::placeJson)) })
            .put("stops", JSONArray(proposal.stops.map(::placeJson)))
        val (old, rest) = entries().partition { it.optString("id") == id }
        // La hora elegida en el teléfono no se pierde al cambiarlo en el coche.
        (start ?: old.firstOrNull()?.optInt(START, -1)?.takeIf { it >= 0 })?.let { entry.put(START, it) }
        write(listOf(entry) + rest)
    }

    /** A qué hora se quiere empezar [id], elegida en el teléfono. No lo sube en la lista. */
    fun setStart(id: String, minute: Int) =
        write(entries().onEach { if (it.optString("id") == id) it.put(START, minute) })

    fun delete(id: String) = write(entries().filter { it.optString("id") != id })

    /**
     * Los guardados, con las horas rehechas para salir **ahora** desde [here]:
     * las de cuando se armaron ya no valen.
     */
    fun all(here: Coordinates, nowMinute: Int): List<SavedItinerary> = read { plan, json ->
        // Un viaje a otra ciudad no empieza saliendo de aquí: contar el trayecto daba «512 h».
        if (here.distanceTo(plan.stops.first().position) > ANOTHER_TRIP_M) atItsTime(plan, json)
        else ItineraryDesigner.rebuild(plan.copy(from = here, startMinute = nowMinute), plan.stops, plan.stays)
    }

    /**
     * Los mismos, vistos desde casa: cada uno empieza en su primera parada a la
     * hora elegida o, sin elegir, a una razonable.
     */
    fun planned(): List<SavedItinerary> = read(::atItsTime)

    private fun atItsTime(plan: ItineraryProposal, json: JSONObject): ItineraryProposal =
        ItineraryDesigner.startingAt(plan, json.optInt(START, -1).takeIf { it >= 0 } ?: ItineraryDesigner.usualStart(plan))

    /** [planned], otra vez cada vez que algo cambia: lo que se guarda en el coche aparece en el teléfono. */
    fun plannedChanges(): Flow<List<SavedItinerary>> = callbackFlow<Unit> {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map { planned() }.distinctUntilChanged()

    private fun read(timed: (ItineraryProposal, JSONObject) -> ItineraryProposal): List<SavedItinerary> = entries().mapNotNull { json ->
        runCatching {
            val stops = json.getJSONArray("stops").let { array -> (0 until array.length()).map { placeOf(array.getJSONObject(it)) } }
            if (stops.isEmpty()) return@mapNotNull null
            val stays = json.getJSONArray("stays").let { array -> (0 until array.length()).map { array.getInt(it) } }
            val pace = Pace.entries.firstOrNull { it.name == json.optString("pace") } ?: Pace.NORMAL
            val plan = ItineraryProposal(
                stops = stops,
                minutes = 0,
                mealAfter = json.optInt("mealAfter", -1).takeIf { it >= 0 },
                request = ItineraryRequest(pace = pace),
                stays = stays,
                title = json.optString("title").takeIf { it.isNotEmpty() },
                // Que no hubiera nada se vuelve a mirar: quizá ya lo hay.
                meal = json.optJSONArray("meal")
                    ?.let { array -> MealPlan((0 until array.length()).map { placeOf(array.getJSONObject(it)) }) }
                    ?.takeIf { it.options.isNotEmpty() },
            )
            SavedItinerary(json.getString("id"), json.optLong("savedAt"), timed(plan, json))
        }.getOrNull()
    }

    private fun entries(): List<JSONObject> {
        migrate()
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching { JSONArray(raw).let { array -> (0 until array.length()).map { array.getJSONObject(it) } } }.getOrDefault(emptyList())
    }

    private fun write(entries: List<JSONObject>) {
        prefs.edit().putString(KEY, JSONArray(entries).toString()).apply()
    }

    /** Antes se guardaba uno solo: pasa a ser el primero de la lista. */
    private fun migrate() {
        val old = prefs.getString(OLD_KEY, null) ?: return
        val entry = runCatching { JSONObject(old).put("id", newId()).put("savedAt", System.currentTimeMillis()) }.getOrNull()
        prefs.edit().remove(OLD_KEY).putString(KEY, JSONArray(listOfNotNull(entry)).toString()).apply()
    }

    private fun placeJson(place: Place) = JSONObject()
        .put("id", place.id)
        .put("name", place.name)
        .put("lat", place.position.latitude)
        .put("lon", place.position.longitude)
        .put("seconds", place.narrationSeconds)
        .put("languages", JSONArray(place.languages.map { it.code }))
        .put("city", place.city)
        .put("image", place.imageUrl)
        .put("summary", place.summary)
        .put("contentLanguage", place.contentLanguage?.code)
        .put("kind", place.kind)
        .put("address", place.address)

    private fun placeOf(json: JSONObject) = Place(
        id = json.getString("id"),
        name = json.getString("name"),
        position = Coordinates(json.getDouble("lat"), json.getDouble("lon")),
        narrationSeconds = json.optInt("seconds", 60),
        languages = json.optJSONArray("languages")
            ?.let { array -> (0 until array.length()).mapNotNull { VoiceLanguage.fromTag(array.getString(it)) }.toSet() }
            .orEmpty(),
        city = json.optString("city").takeIf { it.isNotEmpty() && it != "null" },
        imageUrl = json.optString("image").takeIf { it.isNotEmpty() && it != "null" },
        summary = json.optString("summary").takeIf { it.isNotEmpty() && it != "null" },
        contentLanguage = VoiceLanguage.fromTag(json.optString("contentLanguage")),
        kind = json.optString("kind").takeIf { it.isNotEmpty() && it != "null" },
        address = json.optString("address").takeIf { it.isNotEmpty() && it != "null" },
    )

    private companion object {
        /** Más lejos que esto no se llega hoy de paso. */
        const val ANOTHER_TRIP_M = 100_000.0
        /** La hora de empezar elegida, en minutos desde medianoche. */
        const val START = "start"
        const val FILE = "saved_itinerary"
        const val KEY = "all"
        const val OLD_KEY = "latest"
    }
}
