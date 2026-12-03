package com.secretworld.auto.core.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale

/**
 * Los servidores de OpenStreetMap que usa la app: búsqueda (Nominatim), búsqueda
 * por nombre (Photon), rutas (OSRM) y los estilos del mapa.
 *
 * Por defecto, los **públicos**: sirven para desarrollar y para la demo, pero sus
 * normas no admiten el uso de un producto. Para publicar se cambian por un
 * servidor propio o un proveedor de pago que hable el mismo protocolo, sin tocar
 * el código: ver docs/OSM-SERVERS.md.
 *
 * Cada dirección es la **base** del servicio. Puede llevar una ruta
 * (`https://api.ejemplo.com/nominatim`) y parámetros fijos, como la clave del
 * proveedor (`https://eu1.locationiq.com/v1?key=…`): las consultas se añaden
 * detrás sin perderlos. Los estilos del mapa son la dirección completa del JSON
 * del estilo.
 */
data class OsmEndpoints(
    val nominatim: String = PUBLIC_NOMINATIM,
    val photon: String = PUBLIC_PHOTON,
    val osrm: String = PUBLIC_OSRM,
    val mapStyleDay: String = PUBLIC_STYLE_DAY,
    val mapStyleNight: String = PUBLIC_STYLE_NIGHT,
) {

    /** Una consulta a Nominatim: [path] es `search` o `reverse`. */
    fun nominatim(path: String): HttpUrl.Builder = join(nominatim, path)

    /** Una consulta a Photon. */
    fun photon(): HttpUrl.Builder = join(photon, "api/")

    /** Una ruta en coche por OSRM, de [from] a [to] (longitud, latitud). */
    fun osrmRoute(from: Pair<Double, Double>, to: Pair<Double, Double>): HttpUrl.Builder =
        // Con decimales fijos: cerca de Greenwich, -0.0001 se escribiría «-1.0E-4».
        join(osrm, String.format(Locale.ROOT, "route/v1/driving/%f,%f;%f,%f", from.first, from.second, to.first, to.second))

    /** Los servicios que siguen en un servidor público, para avisarlo en el registro. */
    val stillPublic: List<String>
        get() = buildList {
            if (nominatim == PUBLIC_NOMINATIM) add("Nominatim")
            if (photon == PUBLIC_PHOTON) add("Photon")
            if (osrm == PUBLIC_OSRM) add("OSRM")
            if (mapStyleDay == PUBLIC_STYLE_DAY || mapStyleNight == PUBLIC_STYLE_NIGHT) add("mapa")
        }

    companion object {
        const val PUBLIC_NOMINATIM = "https://nominatim.openstreetmap.org"
        const val PUBLIC_PHOTON = "https://photon.komoot.io"
        const val PUBLIC_OSRM = "https://router.project-osrm.org"
        const val PUBLIC_STYLE_DAY = "https://tiles.openfreemap.org/styles/positron"
        const val PUBLIC_STYLE_NIGHT = "https://tiles.openfreemap.org/styles/dark"

        /** Con lo configurado; lo que esté vacío, el público. */
        fun of(
            nominatim: String? = null,
            photon: String? = null,
            osrm: String? = null,
            mapStyleDay: String? = null,
            mapStyleNight: String? = null,
        ) = OsmEndpoints(
            nominatim = nominatim.orDefault(PUBLIC_NOMINATIM),
            photon = photon.orDefault(PUBLIC_PHOTON),
            osrm = osrm.orDefault(PUBLIC_OSRM),
            mapStyleDay = mapStyleDay.orDefault(PUBLIC_STYLE_DAY),
            mapStyleNight = mapStyleNight.orDefault(PUBLIC_STYLE_NIGHT),
        )

        private fun String?.orDefault(default: String): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: default

        /**
         * La base, con [path] detrás de la ruta que ya traiga y sus parámetros
         * intactos: `https://x.com/osm?key=k` + `search` → `https://x.com/osm/search?key=k`.
         */
        private fun join(base: String, path: String): HttpUrl.Builder {
            val url = base.toHttpUrl()
            return url.newBuilder().apply {
                // Sin la barra final de la base: si no, quedaría un segmento vacío en medio.
                if (url.pathSegments.lastOrNull() == "") removePathSegment(url.pathSize - 1)
                addPathSegments(path.trimStart('/'))
            }
        }
    }
}
