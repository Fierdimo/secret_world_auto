package com.secretworld.auto.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OsmEndpointsTest {

    @Test
    fun `por defecto, los servidores publicos`() {
        val osm = OsmEndpoints.of()
        assertEquals("https://nominatim.openstreetmap.org/search?q=bar", osm.nominatim("search").addQueryParameter("q", "bar").build().toString())
        assertEquals("https://photon.komoot.io/api/?q=bar", osm.photon().addQueryParameter("q", "bar").build().toString())
        assertEquals(listOf("Nominatim", "Photon", "OSRM", "mapa"), osm.stillPublic)
    }

    @Test
    fun `lo vacio cuenta como no configurado`() {
        assertEquals(OsmEndpoints(), OsmEndpoints.of(nominatim = "", photon = "  ", osrm = null))
    }

    @Test
    fun `una base con ruta y clave conserva las dos`() {
        val osm = OsmEndpoints.of(nominatim = "https://eu1.example.com/v1?key=abc")
        assertEquals(
            "https://eu1.example.com/v1/reverse?key=abc&lat=41.9",
            osm.nominatim("reverse").addQueryParameter("lat", "41.9").build().toString(),
        )
    }

    @Test
    fun `una base con barra final no deja un segmento vacio`() {
        val osm = OsmEndpoints.of(osrm = "https://osrm.example.com/", photon = "https://photon.example.com/geo/")
        assertEquals(
            "https://osrm.example.com/route/v1/driving/12.490000,41.890000;12.480000,41.900000?overview=full",
            osm.osrmRoute(12.49 to 41.89, 12.48 to 41.9).addQueryParameter("overview", "full").build().toString(),
        )
        assertEquals("https://photon.example.com/geo/api/", osm.photon().build().toString())
    }

    @Test
    fun `cambiados, ya no se avisa de ellos`() {
        val osm = OsmEndpoints.of(nominatim = "https://n.example.com", photon = "https://p.example.com", osrm = "https://o.example.com")
        assertEquals(listOf("mapa"), osm.stillPublic)
        assertTrue(OsmEndpoints.of(mapStyleDay = "https://m.example.com/day.json", mapStyleNight = "https://m.example.com/night.json", nominatim = "https://n.example.com", photon = "https://p.example.com", osrm = "https://o.example.com").stillPublic.isEmpty())
    }
}
