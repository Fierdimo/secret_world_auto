package com.secretworld.auto

import com.secretworld.auto.core.data.OsmEndpoints

/**
 * Los servidores de OpenStreetMap de esta build: los de `local.properties` o, si
 * no se pusieron, los públicos. Ver docs/OSM-SERVERS.md.
 */
val osmServers: OsmEndpoints by lazy {
    OsmEndpoints.of(
        nominatim = BuildConfig.OSM_NOMINATIM,
        photon = BuildConfig.OSM_PHOTON,
        osrm = BuildConfig.OSM_OSRM,
        mapStyleDay = BuildConfig.OSM_STYLE_DAY,
        mapStyleNight = BuildConfig.OSM_STYLE_NIGHT,
    )
}
