package com.secretworld.auto.feature.car

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.domain.Coordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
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

/**
 * El mapa de cada zona, guardado para cuando no haya red. Como en Pleos
 * (`OfflineMap`), con dos diferencias que pide el coche:
 *
 * - **De día y de noche**: el coche cambia solo de uno a otro, y en un túnel
 *   también. Los dos estilos usan las mismas teselas, así que el segundo apenas
 *   ocupa.
 * - **Con su versión**: OpenFreeMap publica el mapa de nuevo cada poco y las
 *   teselas cambian de dirección. En cuanto la app ve la nueva, lo guardado con
 *   la anterior ya no se pinta: esa zona hay que bajarla otra vez ([isCurrent]).
 *
 * Todo en el hilo principal, que es como lo pide MapLibre.
 */
internal class CarOfflineMap(context: Context) {

    private val app = context.applicationContext
    private val http = OkHttpClient()

    private val offline: OfflineManager by lazy {
        MapLibre.getInstance(app)
        OfflineManager.getInstance(app).apply {
            setMaximumAmbientCacheSize(AMBIENT_BYTES, object : OfflineManager.FileSourceCallback {
                override fun onSuccess() = Unit
                override fun onError(message: String) {
                    Log.w(TAG, "caché del mapa: $message")
                }
            })
        }
    }

    private var known: String? = null
    private var knownAt = 0L

    /** La versión del mapa que se sirve ahora, o `null` si no se pudo saber. Se pregunta una vez por hora. */
    suspend fun version(): String? {
        known?.takeIf { SystemClock.elapsedRealtime() - knownAt < VERSION_MS }?.let { return it }
        return askVersion()?.also {
            known = it
            knownAt = SystemClock.elapsedRealtime()
        }
    }

    private suspend fun askVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val style = JSONObject(get(OsmEndpoints.PUBLIC_STYLE_DAY))
            val sources = style.getJSONObject("sources")
            val source = sources.keys().asSequence().map(sources::getJSONObject).first { it.optString("type") == "vector" && it.has("url") }
            // «…/planet/20261214_190122_pt/{z}/{x}/{y}.pbf»: la dirección entera, sin espacios.
            JSONObject(get(source.getString("url"))).getJSONArray("tiles").getString(0).replace(' ', '_')
        }.onFailure { Log.w(TAG, "versión del mapa: ${it.message}") }.getOrNull()
    }

    private fun get(url: String): String = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
        check(response.isSuccessful) { "HTTP ${response.code}" }
        response.body.string()
    }

    /** Si [zone] está guardada entera y con la [version] que se sirve ahora. Sin saberla, vale la que haya. */
    suspend fun isCurrent(zone: String, version: String?): Boolean {
        val saved = list().mapNotNull { it.label() }.filter { it.zone == zone && it.complete }
        return STYLES.all { style -> saved.any { it.style == style.first && (version == null || it.version == version) } }
    }

    /**
     * Descarga el mapa alrededor de [center] como la zona [zone] y conserva [keep]
     * zonas: las más antiguas se borran. Lo que hubiera de esta no se borra hasta
     * tener lo nuevo: si la red se va a medias, sigue valiendo.
     *
     * @return si terminó.
     */
    suspend fun save(zone: String, center: Coordinates, version: String?, keep: Int): Boolean {
        val before = list()
        val saved = STYLES.all { (style, url) -> download(Label(zone, System.currentTimeMillis(), style, version.orEmpty(), complete = false), url, center) }
        if (!saved) return false
        before.filter { it.label()?.zone.let { old -> old == null || old == zone } }.forEach { delete(it) }
        list().groupBy { it.label()?.zone }.entries
            .sortedByDescending { (_, regions) -> regions.maxOf { it.label()?.savedAt ?: 0L } }
            .drop(keep)
            .forEach { (_, regions) -> regions.forEach { delete(it) } }
        return true
    }

    private suspend fun download(label: Label, styleUrl: String, center: Coordinates): Boolean {
        val definition = OfflineTilePyramidRegionDefinition(
            styleUrl, boundsAround(center), MIN_ZOOM, MAX_ZOOM, app.resources.displayMetrics.density,
        )
        val region = suspendCancellableCoroutine<OfflineRegion?> { done ->
            offline.createOfflineRegion(definition, label.bytes(), object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) = done.resume(offlineRegion)
                override fun onError(error: String) {
                    Log.w(TAG, "no se pudo crear la zona ${label.zone}: $error")
                    done.resume(null)
                }
            })
        } ?: return false

        val finished = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
            suspendCancellableCoroutine { done ->
                region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        if (status.isComplete && done.isActive) {
                            Log.i(TAG, "mapa ${label.style} de la zona ${label.zone}: ${status.completedTileCount} teselas, ${status.completedResourceSize / 1024} KB")
                            done.resume(true)
                        }
                    }

                    // Un error suelto (una tesela que no llega) no para la descarga: MapLibre reintenta.
                    override fun onError(error: OfflineRegionError) {
                        Log.w(TAG, "zona ${label.zone}: ${error.reason} ${error.message}")
                    }

                    override fun mapboxTileCountLimitExceeded(limit: Long) {
                        Log.w(TAG, "zona ${label.zone}: más de $limit teselas")
                        if (done.isActive) done.resume(false)
                    }
                })
                region.setDownloadState(OfflineRegion.STATE_ACTIVE)
                done.invokeOnCancellation {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    region.setObserver(null)
                }
            }
        } ?: false
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        // Solo lo entero cuenta como guardado; a medias, fuera.
        if (finished) mark(region, label.copy(complete = true)) else delete(region)
        return finished
    }

    private suspend fun mark(region: OfflineRegion, label: Label) = suspendCancellableCoroutine { done ->
        region.updateMetadata(label.bytes(), object : OfflineRegion.OfflineRegionUpdateMetadataCallback {
            override fun onUpdate(metadata: ByteArray) = done.resume(Unit)
            override fun onError(error: String) {
                Log.w(TAG, "zona ${label.zone}: $error")
                done.resume(Unit)
            }
        })
    }

    private suspend fun list(): List<OfflineRegion> = suspendCancellableCoroutine { done ->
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

    /** Lo que se apunta de cada región, en una línea. */
    private data class Label(val zone: String, val savedAt: Long, val style: String, val version: String, val complete: Boolean) {
        fun bytes() = listOf(zone, savedAt, style, if (complete) "1" else "0", version).joinToString(" ").toByteArray()
    }

    private fun OfflineRegion.label(): Label? {
        val parts = String(metadata).split(' ')
        if (parts.size < 5) return null
        return Label(parts[0], parts[1].toLongOrNull() ?: 0L, parts[2], parts[4], complete = parts[3] == "1")
    }

    private fun boundsAround(center: Coordinates): LatLngBounds {
        val dLat = RADIUS_KM / 111.0
        val dLon = RADIUS_KM / (111.0 * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.1))
        return LatLngBounds.Builder()
            .include(LatLng(center.latitude - dLat, center.longitude - dLon))
            .include(LatLng(center.latitude + dLat, center.longitude + dLon))
            .build()
    }

    private companion object {
        const val TAG = "SWOffline"
        val STYLES = listOf("dia" to OsmEndpoints.PUBLIC_STYLE_DAY, "noche" to OsmEndpoints.PUBLIC_STYLE_NIGHT)
        /** Una zona mide 5,5 km de lado: con esto queda cubierta aunque se guarde desde un borde. */
        const val RADIUS_KM = 5.5
        const val MIN_ZOOM = 10.0
        /** Las teselas de OpenFreeMap no tienen más detalle: el mapa amplía las del 14. */
        const val MAX_ZOOM = 14.0
        /** Lo que el mapa guarda por su cuenta de lo que se ve, además de las zonas. */
        const val AMBIENT_BYTES = 150L * 1024 * 1024
        const val VERSION_MS = 3_600_000L
        /** Un mapa que tarda más que esto se deja: se intentará otra vez. */
        const val DOWNLOAD_TIMEOUT_MS = 3 * 60_000L
    }
}
