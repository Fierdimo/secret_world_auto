package com.secretworld.auto.core.data

import android.util.Log
import com.secretworld.auto.domain.Bounds
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceSearch
import com.secretworld.auto.domain.VoiceGrammar
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.cos

/**
 * Buscar un tipo de sitio alrededor —restaurantes, gasolina, parqueaderos—
 * como un radar: empieza cerca, lo que cada cosa suele tener a mano (un
 * restaurante, a un kilómetro; una gasolinera, a dos), y duplica el radio hasta
 * encontrar bastante.
 *
 * Es el rastreo de Pleos, sacado de su pantalla para usarlo también en Android
 * Auto. Pleos todavía lleva su copia; pasarlo a esta es lo siguiente.
 */
class CategoryScan(
    private val search: PlaceSearch,
    private val areas: NominatimAreas,
    private val language: VoiceLanguage,
) {

    /**
     * Por dónde empieza el rastreo de cada cosa, cuántas bastan para no seguir y
     * cuántas se enseñan como mucho: de lo que abunda, más; de lo que no, menos.
     */
    data class Natural(val startM: Double, val enough: Int, val max: Int)

    fun naturalOf(category: String?): Natural = when (category) {
        "restaurant" -> Natural(1_000.0, enough = 12, max = 60)
        "gas_station" -> Natural(2_000.0, enough = 5, max = 20)
        "parking_lot" -> Natural(1_000.0, enough = 6, max = 30)
        "hotel" -> Natural(2_000.0, enough = 8, max = 40)
        "pharmacy" -> Natural(1_000.0, enough = 5, max = 20)
        "atm" -> Natural(1_000.0, enough = 5, max = 20)
        else -> Natural(1_500.0, enough = 6, max = 40)
    }

    /**
     * Lo de [category] alrededor de [center], del más cercano al más lejano.
     * [onRadius] avisa de cada vuelta del radar, para enseñarlo. [within], el barrio
     * en el que se busca: la primera vuelta lo abarca entero.
     */
    suspend fun scan(query: String, category: String?, center: Coordinates, within: Bounds? = null, onRadius: (Double) -> Unit = {}): List<Place> {
        val natural = naturalOf(category)
        var radiusM = maxOf(natural.startM, (within?.sizeMeters ?: 0.0) / 2).coerceAtMost(SCAN_MAX_M)
        var results = emptyList<Place>()
        while (true) {
            onRadius(radiusM)
            // Se suma a lo de antes: sin red, la vuelta grande puede no estar
            // guardada y la pequeña sí, y lo ya encontrado no se pierde.
            results = (results + scanOnce(query, category, center, radiusM, natural.max)).distinctBy { it.id }
            if (results.size >= natural.enough || radiusM >= SCAN_MAX_M) break
            radiusM = (radiusM * 2).coerceAtMost(SCAN_MAX_M)
        }
        return results.sortedBy { center.distanceTo(it.position) }.take(natural.max)
    }

    /** Una vuelta del rastreo: lo de [category] a menos de [radiusM] de [center]. */
    suspend fun scanOnce(query: String, category: String?, center: Coordinates, radiusM: Double, max: Int): List<Place> {
        val wide = search.search(query, center, limit = maxOf(max, SHOWN * 3), category = category, within = boundsAround(center, radiusM))
        // Un radio grande se busca por partes, y cada una trae lo más cercano a su
        // propio centro: lo de al lado del centro se quedaba fuera. Lo cercano, aparte.
        val near = if (radiusM > NEAR_SEARCH_M) {
            search.search(query, center, limit = SHOWN * 3, category = category, within = boundsAround(center, NEAR_SEARCH_M))
        } else {
            emptyList()
        }
        return (near + wide).distinctBy { it.id }
            .filter { center.distanceTo(it.position) <= radiusM }
            .let { mixed ->
                // Donde el buscador mezcla lo que no es —tiendas de dentro de un
                // centro comercial marcadas como centro comercial—, solo lo que lo
                // dice en el nombre, más lo que OpenStreetMap sabe que es.
                val strict = VoiceGrammar.strictness(category) ?: return@let mixed
                val tagged = coroutineScope {
                    strict.osmQueries.map { q -> async { areas.findTagged(strict.osmTag, q, center, boundsAround(center, radiusM), language) } }.awaitAll().flatten()
                }
                (mixed.filter { VoiceGrammar.nameSays(it.name, strict) } + tagged)
                    .distinctBy { it.name.lowercase().trim() }
                    .filter { center.distanceTo(it.position) <= radiusM }
            }
            .also { Log.i(TAG, "rastreo «$query» a ${radiusM.toInt()} m: ${it.size}") }
    }

    private companion object {
        const val TAG = "SWSearch"
        /** Cuántos resultados se piden de una vez, como mínimo. */
        const val SHOWN = 8
        /** Lo de alrededor, buscado aparte cuando el radio es mayor. */
        const val NEAR_SEARCH_M = 1_500.0
        /** Hasta dónde llega el rastreo antes de rendirse. */
        const val SCAN_MAX_M = 32_000.0

        fun boundsAround(center: Coordinates, meters: Double): Bounds {
            val dLat = meters / 111_320.0
            val dLon = meters / (111_320.0 * cos(Math.toRadians(center.latitude)))
            return Bounds(center.latitude - dLat, center.longitude - dLon, center.latitude + dLat, center.longitude + dLon)
        }
    }
}
