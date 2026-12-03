package com.secretworld.auto.map

import android.content.Context
import android.util.Log
import com.secretworld.auto.domain.Coordinates
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import kotlin.coroutines.resume
import kotlin.math.cos

/** Los estilos del mapa: OpenFreeMap si no se configuró otro (ver docs/OSM-SERVERS.md). */
internal val NIGHT_STYLE: String get() = com.secretworld.auto.osmServers.mapStyleNight
internal val DAY_STYLE: String get() = com.secretworld.auto.osmServers.mapStyleDay

/**
 * El mapa de una zona, guardado para cuando no haya red.
 *
 * MapLibre ya guarda lo que se ve (la caché «ambiente»), pero solo eso: si el
 * conductor no había mirado el mapa del barrio, sin red el barrio sale vacío.
 * Aquí se descarga entero el radio de acción, del zoom de la ciudad al de las
 * calles, como una región sin conexión de MapLibre.
 *
 * Hasta el zoom 14: las teselas de OpenFreeMap no tienen más detalle y el mapa
 * amplía las del 14 para los zooms mayores. Unas 300 teselas y pocos MB por zona.
 */
object OfflineMap {

    private const val TAG = "SWOffline"
    private const val MIN_ZOOM = 10.0
    private const val MAX_ZOOM = 14.0
    /** Lo que el mapa guarda por su cuenta de lo que se ve, además de las zonas. */
    private const val AMBIENT_BYTES = 150L * 1024 * 1024
    /** Una zona que tarda más que esto se deja: se intentará otra vez. */
    private const val DOWNLOAD_TIMEOUT_MS = 5 * 60_000L

    @Volatile private var configured = false

    /** Si esta build tiene mapa que guardar. */
    const val available = true

    private fun manager(context: Context): OfflineManager {
        MapLibre.getInstance(context)
        val offline = OfflineManager.getInstance(context)
        if (!configured) {
            configured = true
            offline.setMaximumAmbientCacheSize(AMBIENT_BYTES, object : OfflineManager.FileSourceCallback {
                override fun onSuccess() = Unit
                override fun onError(message: String) {
                    Log.w(TAG, "caché del mapa: $message")
                }
            })
        }
        return offline
    }

    /**
     * Descarga el mapa de [radiusKm] alrededor de [center] con el estilo del tema,
     * como la zona [zone]. Si ya estaba, la vuelve a descargar (pone al día lo
     * cambiado). Conserva [keep] zonas: las más antiguas se borran.
     *
     * @return si terminó.
     */
    suspend fun save(context: Context, zone: String, center: Coordinates, radiusKm: Double, night: Boolean, keep: Int): Boolean {
        val offline = manager(context.applicationContext)
        val regions = list(offline)
        // La misma zona, descargada antes: se sustituye.
        regions.filter { it.zone() == zone }.forEach { delete(it) }
        regions.filter { it.zone() != zone }
            .sortedByDescending { it.savedAt() }
            .drop(keep - 1)
            .forEach { delete(it) }

        val definition = OfflineTilePyramidRegionDefinition(
            if (night) NIGHT_STYLE else DAY_STYLE,
            boundsAround(center, radiusKm),
            MIN_ZOOM,
            MAX_ZOOM,
            context.resources.displayMetrics.density,
        )
        val metadata = "$zone ${System.currentTimeMillis()}".toByteArray()
        val region = suspendCancellableCoroutine<OfflineRegion?> { done ->
            offline.createOfflineRegion(definition, metadata, object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) = done.resume(offlineRegion)
                override fun onError(error: String) {
                    Log.w(TAG, "no se pudo crear la zona $zone: $error")
                    done.resume(null)
                }
            })
        } ?: return false

        val finished = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
            suspendCancellableCoroutine { done ->
                region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        if (status.isComplete && done.isActive) {
                            Log.i(TAG, "mapa de la zona $zone: ${status.completedTileCount} teselas, ${status.completedResourceSize / 1024} KB")
                            done.resume(true)
                        }
                    }

                    // Un error suelto (una tesela que no llega) no para la descarga: MapLibre reintenta.
                    override fun onError(error: OfflineRegionError) {
                        Log.w(TAG, "zona $zone: ${error.reason} ${error.message}")
                    }

                    override fun mapboxTileCountLimitExceeded(limit: Long) {
                        Log.w(TAG, "zona $zone: más de $limit teselas")
                        if (done.isActive) done.resume(false)
                    }
                })
                region.setDownloadState(OfflineRegion.STATE_ACTIVE)
                done.invokeOnCancellation { region.setDownloadState(OfflineRegion.STATE_INACTIVE) }
            }
        } ?: false
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        return finished
    }

    private suspend fun list(offline: OfflineManager): List<OfflineRegion> = suspendCancellableCoroutine { done ->
        offline.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) = done.resume(offlineRegions?.toList().orEmpty())
            override fun onError(error: String) = done.resume(emptyList())
        })
    }

    private suspend fun delete(region: OfflineRegion) = suspendCancellableCoroutine { done ->
        region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() = done.resume(Unit)
            override fun onError(error: String) = done.resume(Unit)
        })
    }

    private fun OfflineRegion.zone(): String? = String(metadata).split(' ').firstOrNull()

    private fun OfflineRegion.savedAt(): Long = String(metadata).split(' ').getOrNull(1)?.toLongOrNull() ?: 0L

    private fun boundsAround(center: Coordinates, radiusKm: Double): LatLngBounds {
        val dLat = radiusKm / 111.0
        val dLon = radiusKm / (111.0 * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.1))
        return LatLngBounds.Builder()
            .include(LatLng(center.latitude - dLat, center.longitude - dLon))
            .include(LatLng(center.latitude + dLat, center.longitude + dLon))
            .build()
    }
}
