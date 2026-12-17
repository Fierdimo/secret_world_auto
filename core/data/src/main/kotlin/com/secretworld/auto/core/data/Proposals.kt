package com.secretworld.auto.core.data

import android.content.Context
import com.secretworld.auto.domain.Experience
import com.secretworld.auto.domain.Experiences
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.PastProposal
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.Theme
import com.secretworld.auto.domain.TravellerProfile
import com.secretworld.auto.domain.Travellers
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Los recorridos que ya se propusieron, para no repetirlos. Solo en el dispositivo. */
class Proposals(context: Context) {

    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Distinto en cada teléfono: por qué título se empieza. */
    val salt: Int
        get() = prefs.getInt(SALT, -1).takeIf { it >= 0 } ?: Random.nextInt(1_000).also { prefs.edit().putInt(SALT, it).apply() }

    fun past(): List<PastProposal> = runCatching {
        JSONArray(prefs.getString(PAST, "[]")).let { array ->
            (0 until array.length()).map { i ->
                val json = array.getJSONObject(i)
                val stops = json.getJSONArray(STOPS)
                PastProposal(Theme.entries.firstOrNull { it.name == json.optString(THEME) }, (0 until stops.length()).mapTo(HashSet()) { stops.getString(it) })
            }
        }
    }.getOrDefault(emptyList())

    fun remember(made: List<PastProposal>) {
        val all = (past() + made).takeLast(KEPT).map { JSONObject().put(THEME, it.theme?.name).put(STOPS, JSONArray(it.stops)) }
        prefs.edit().putString(PAST, JSONArray(all).toString()).apply()
    }

    /** Paradas que quitó de lo propuesto. */
    fun dropped(): Set<String> = prefs.getStringSet(DROPPED, emptySet()).orEmpty()

    fun drop(stops: Set<String>) = prefs.edit().putStringSet(DROPPED, HashSet(dropped() + stops)).apply()

    /** @param turn qué título de los de su idea le toca. */
    class Route(val experience: Experience, val turn: Int)

    /** Varios recorridos que no se hayan propuesto antes; desde ahora, propuestos. Ver [Experiences]. */
    fun propose(
        places: List<Place>,
        found: CatalogueRepository.Result?,
        request: ItineraryRequest,
        profile: TravellerProfile,
        startMinute: Int,
        saved: List<Set<String>>,
        travellers: Travellers,
    ): List<Route> {
        val past = past()
        val made = Experiences.propose(
            places, found?.ranking.orEmpty(), found?.editorial.orEmpty(), request, profile, startMinute,
            past = past, saved = saved, dropped = dropped(), travellers = travellers,
        )
        remember(made.map { e -> PastProposal(e.theme, e.proposal.stops.mapTo(HashSet()) { it.id }) })
        val here = places.mapTo(HashSet()) { it.id }
        val salt = salt
        return made.map { e -> Route(e, salt + past.count { old -> old.theme == e.theme && old.stops.any(here::contains) }) }
    }

    private companion object {
        const val FILE = "proposals"
        const val PAST = "past"
        const val DROPPED = "dropped"
        const val SALT = "salt"
        const val THEME = "theme"
        const val STOPS = "stops"
        /** Cuántos se recuerdan: cuarenta veces pidiendo tres. */
        const val KEPT = 120
    }
}
