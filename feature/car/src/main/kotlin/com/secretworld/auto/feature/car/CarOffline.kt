package com.secretworld.auto.feature.car

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.CategoryScan
import com.secretworld.auto.core.data.OfflineZones
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.core.data.OsmRouter
import com.secretworld.auto.core.platform.NetworkWatcher
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Lo que hará falta si la red se va: las fotos, las búsquedas rápidas y el mapa
 * de la zona por la que se pasa y, al empezar un itinerario, los de todo su
 * camino. Los sitios y sus textos los guarda la caché de sitios al pedirlos, y
 * las narraciones no hacen falta: la voz va en el teléfono. Ver
 * docs/OFFLINE-ZONES.md.
 *
 * En segundo plano y de zona en zona: no compite con lo que se está viendo.
 */
internal class CarOffline(
    context: Context,
    private val scope: CoroutineScope,
    private val catalogue: CatalogueRepository,
    private val scanner: CategoryScan,
    private val network: NetworkWatcher,
    private val language: VoiceLanguage,
) {

    private val app = context.applicationContext
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val zones = OfflineZones(app.filesDir)
    private val map = CarOfflineMap(app)
    private val photos = CarPhotos.get(app)
    private val router = OsmRouter(OsmEndpoints())

    private val gate = Mutex()
    private val photoGate = Semaphore(PHOTOS_AT_ONCE)
    private var tourJob: Job? = null

    /** La zona por la que se pasa, con los sitios que ya se han pedido de ella. */
    fun passing(position: Coordinates, places: List<Place>) {
        scope.launch { store(position, places) }
    }

    /**
     * Las zonas de un itinerario que empieza: sus paradas y la carretera entre
     * ellas. Si la red se va a medias, sigue cuando vuelve.
     */
    fun tour(from: Coordinates, stops: List<Place>) {
        tourJob?.cancel()
        tourJob = scope.launch {
            network.connected.first { it }
            val path = mutableListOf(from)
            var last = from
            for (stop in stops) {
                // Por la carretera, que es por donde se va a pasar; si no se sabe, en línea recta.
                router.route(last, stop)?.points?.let(path::addAll)
                path += stop.position
                last = stop.position
            }
            val points = zones.along(path, always = stops.map { it.position })
            Log.i(TAG, "itinerario: ${points.size} zonas que guardar")
            for (point in points) {
                network.connected.first { it }
                val found = catalogue.nearby(point, language = language)
                store(point, if (found.source == CatalogueRepository.Source.FALLBACK) emptyList() else found.places)
            }
            Log.i(TAG, "itinerario: guardado")
        }
    }

    fun tourEnded() {
        tourJob?.cancel()
    }

    /** Guarda la zona de [position] si toca y espera a que acabe. */
    private suspend fun store(position: Coordinates, places: List<Place>) = gate.withLock {
        if (!network.online || savingData()) return@withLock
        val zone = zones.zoneOf(position)
        // Guardada hace poco, pero con un mapa que ya no vale: otra vez.
        val version = map.version()
        val mapReady = map.isCurrent(zone, version)
        if (!zones.claim(position, language, force = !mapReady)) return@withLock
        val started = SystemClock.elapsedRealtime()
        try {
            // Con el catálogo entero son cientos: las de lo que se va a tener cerca.
            val close = places.sortedBy { position.distanceTo(it.position) }.take(PHOTOS)
            val pictures = savePhotos(close)
            val searched = saveSearches(position)
            val mapped = mapReady || map.save(zone, position, version, zones.capacity)
            // Fuera de la ciudad puede no haber ni un cajero: con el mapa y la red
            // en pie, la zona está guardada aunque no se encuentre nada.
            val ok = mapped && network.online
            if (ok) zones.done(position, language) else zones.failed(position, language)
            Log.i(TAG, "zona $zone: $pictures/${close.size} fotos, $searched/${CarCategory.entries.size} búsquedas, mapa ${if (mapped) "sí" else "no"} · ${(SystemClock.elapsedRealtime() - started) / 1000}s")
        } catch (e: Exception) {
            zones.failed(position, language)
            if (e is CancellationException) throw e
            Log.w(TAG, "zona $zone: no se pudo guardar", e)
        }
    }

    private suspend fun savePhotos(places: List<Place>): Int = coroutineScope {
        places.map { place -> async { photoGate.withPermit { photos.store(place, language) } } }.awaitAll().count { it }
    }

    /** Las mismas búsquedas que «Explorar»: sin red, las sirve la caché de sitios. */
    private suspend fun saveSearches(position: Coordinates): Int = CarCategory.entries.count { category ->
        delay(SEARCH_GAP_MS)
        val words = category.words(language)
        val found = try {
            if (category == CarCategory.FUEL) {
                // En carretera la gasolina puede estar lejos, y es la que no puede faltar.
                scanner.scan(words, category.id, position)
            } else {
                val natural = scanner.naturalOf(category.id)
                scanner.scanOnce(words, category.id, position, natural.startM, natural.max)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "búsqueda «$words»: $e")
            emptyList()
        }
        found.isNotEmpty()
    }

    /** El conductor tiene puesto el ahorro de datos: no se baja nada por adelantado. */
    private fun savingData(): Boolean = connectivity != null && connectivity.isActiveNetworkMetered &&
        connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    private companion object {
        const val TAG = "SWOffline"
        const val PHOTOS_AT_ONCE = 4
        const val PHOTOS = 80
        /** El buscador de OpenStreetMap pide no más de una consulta por segundo. */
        const val SEARCH_GAP_MS = 1_000L
    }
}
