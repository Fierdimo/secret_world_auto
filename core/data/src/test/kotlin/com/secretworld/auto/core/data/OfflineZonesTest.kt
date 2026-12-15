package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.VoiceLanguage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineZonesTest {

    private val dir = Files.createTempDirectory("zones").toFile()
    private var clock = 1_000_000_000_000L
    private val zones = OfflineZones(dir) { clock }
    private val colosseum = Coordinates(41.8902, 12.4922)
    private val day = 24L * 3600 * 1000

    @Test
    fun `una zona nueva toca descargarla, una vez`() {
        assertTrue(zones.claim(colosseum, VoiceLanguage.ITALIAN))
        // Mientras se descarga, no se empieza otra vez.
        assertFalse(zones.claim(colosseum, VoiceLanguage.ITALIAN))
    }

    @Test
    fun `descargada, no se repite en una semana`() {
        zones.claim(colosseum, VoiceLanguage.ITALIAN)
        zones.done(colosseum, VoiceLanguage.ITALIAN)
        clock += 6 * day
        assertFalse(zones.claim(colosseum, VoiceLanguage.ITALIAN))
        clock += 2 * day
        assertTrue(zones.claim(colosseum, VoiceLanguage.ITALIAN))
    }

    @Test
    fun `se recuerda al volver a abrir la app`() {
        zones.claim(colosseum, VoiceLanguage.ITALIAN)
        zones.done(colosseum, VoiceLanguage.ITALIAN)
        assertFalse(OfflineZones(dir) { clock }.claim(colosseum, VoiceLanguage.ITALIAN))
    }

    @Test
    fun `si falla, se intenta la proxima vez`() {
        zones.claim(colosseum, VoiceLanguage.ITALIAN)
        zones.failed(colosseum, VoiceLanguage.ITALIAN)
        assertTrue(zones.claim(colosseum, VoiceLanguage.ITALIAN))
    }

    @Test
    fun `otro idioma es otra descarga`() {
        zones.claim(colosseum, VoiceLanguage.ITALIAN)
        zones.done(colosseum, VoiceLanguage.ITALIAN)
        assertTrue(zones.claim(colosseum, VoiceLanguage.ENGLISH))
    }

    @Test
    fun `unos metros mas alla es la misma zona y unos kilometros no`() {
        assertEquals(zones.zoneOf(colosseum), zones.zoneOf(Coordinates(41.8930, 12.4850)))
        assertTrue(zones.zoneOf(colosseum) != zones.zoneOf(Coordinates(41.9500, 12.4922)))
    }

    @Test
    fun `solo se conservan las mas recientes`() {
        repeat(zones.capacity + 5) { i ->
            val p = Coordinates(40.0 + i * 0.1, 12.0)
            zones.claim(p, VoiceLanguage.ITALIAN)
            zones.done(p, VoiceLanguage.ITALIAN)
            clock += 1000
        }
        // La primera se olvidó: toca otra vez.
        assertTrue(zones.claim(Coordinates(40.0, 12.0), VoiceLanguage.ITALIAN))
        assertFalse(zones.claim(Coordinates(40.0 + (zones.capacity + 4) * 0.1, 12.0), VoiceLanguage.ITALIAN))
    }

    @Test
    fun `un trayecto guarda las paradas y el camino entre ellas`() {
        // Del Coliseo a Ostia Antica: unos 23 km en línea recta.
        val ostia = Coordinates(41.7557, 12.2915)
        val points = zones.along(listOf(colosseum, ostia))
        assertEquals(zones.zoneOf(colosseum), zones.zoneOf(points.first()))
        assertEquals(zones.zoneOf(ostia), zones.zoneOf(points.last()))
        // Ningún tramo sin guardar: entre dos puntos seguidos, menos de dos zonas.
        points.zipWithNext { a, b -> assertTrue(a.distanceTo(b) < 8_000.0, "${a.distanceTo(b)} m") }
        assertEquals(points.size, points.map(zones::zoneOf).distinct().size)
    }

    @Test
    fun `paradas en la misma zona son una sola`() {
        val forum = Coordinates(41.8925, 12.4853)
        assertEquals(1, zones.along(listOf(colosseum, forum)).size)
    }

    @Test
    fun `un viaje largo se queda en el maximo`() {
        val naples = Coordinates(40.8518, 14.2681)
        assertEquals(14, zones.along(listOf(colosseum, naples)).size)
    }

    @Test
    fun `en un viaje largo las paradas no se quedan fuera`() {
        val naples = Coordinates(40.8518, 14.2681)
        val points = zones.along(listOf(colosseum, naples), always = listOf(colosseum, naples))
        assertEquals(14, points.size)
        assertEquals(zones.zoneOf(colosseum), zones.zoneOf(points.first()))
        assertEquals(zones.zoneOf(naples), zones.zoneOf(points.last()))
    }

    @Test
    fun `si lo guardado ya no vale, toca aunque sea reciente`() {
        zones.claim(colosseum, VoiceLanguage.ITALIAN)
        zones.done(colosseum, VoiceLanguage.ITALIAN)
        assertFalse(zones.claim(colosseum, VoiceLanguage.ITALIAN))
        assertTrue(zones.claim(colosseum, VoiceLanguage.ITALIAN, force = true))
        // Y mientras se baja, no dos veces.
        assertFalse(zones.claim(colosseum, VoiceLanguage.ITALIAN, force = true))
    }
}
