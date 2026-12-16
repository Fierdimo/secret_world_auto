package com.secretworld.auto.core.data

import android.content.Context
import android.location.Geocoder
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Una ciudad de cualquier parte; [detail], dónde está: «Bolívar, Colombia». */
data class City(val name: String, val detail: String?, val position: Coordinates)

/**
 * La ciudad del viaje, escrita en el teléfono. Dos buscadores a la vez, porque
 * ninguno basta: el de Android sabe cómo se llaman en cada idioma —con
 * OpenStreetMap, «Londres» es un pueblo de Argentina y «Florencia», una ciudad
 * de Colombia—, y Photon encuentra con unas pocas letras: «cartag».
 */
class CitySearch(context: Context, private val language: VoiceLanguage, private val areas: NominatimAreas = NominatimAreas()) {

    private val geocoder = if (Geocoder.isPresent()) Geocoder(context, Locale.forLanguageTag(language.code)) else null

    /**
     * Las que encajan con [query], o `null` si no se pudo preguntar. Lo del
     * teléfono va a [early] en cuanto llega, sin esperar a Photon, que a veces
     * tarda: lo suyo se añade detrás y no mueve lo que ya se ve.
     */
    suspend fun find(query: String, early: (List<City>) -> Unit = {}): List<City>? = coroutineScope {
        val named = async { system(query) }
        val typed = async { areas.cities(query, language) }
        val first = named.await()
        if (!first.isNullOrEmpty()) early(merge(first, emptyList()))
        val rest = typed.await()
        if (first == null && rest == null) null else merge(first.orEmpty(), rest.orEmpty())
    }

    @Suppress("DEPRECATION") // La versión con aviso pide Android 13; esta vale en todos, fuera del hilo principal.
    private suspend fun system(query: String): List<City>? {
        // Suelta: la llamada no se puede interrumpir y, si el servicio se cuelga, no hay que esperarla.
        val asking = detached.async {
            runCatching {
                geocoder?.getFromLocationName(query, 3)?.mapNotNull { hit ->
                    // Una calle o un comercio que se llame así no es la ciudad.
                    val name = hit.locality?.takeIf { hit.thoroughfare == null } ?: return@mapNotNull null
                    City(name, listOfNotNull(hit.adminArea, hit.countryName).distinct().joinToString().ifEmpty { null }, Coordinates(hit.latitude, hit.longitude))
                }
            }.getOrNull()
        }
        return withTimeoutOrNull(SYSTEM_MS) { asking.await() }
    }

    private val detached = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val SYSTEM_MS = 4_000L
        private const val SAME_M = 15_000.0
        private const val MAX = 6

        /** Una vez cada ciudad, aunque la den los dos con nombres distintos («Florencia», «Firenze»). */
        internal fun merge(first: List<City>, rest: List<City>): List<City> =
            (first + rest).fold(emptyList<City>()) { kept, city ->
                if (kept.any { it.position.distanceTo(city.position) < SAME_M }) kept else kept + city
            }.take(MAX)
    }
}
