package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** El viaje como relato: el arranque, lo que hay de camino y el cierre. */
class JourneyTest {

    private val origin = Coordinates(41.8902, 12.4922) // Coliseo

    private fun at(northMeters: Double, eastMeters: Double): Coordinates {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * Math.cos(Math.toRadians(origin.latitude)))
        return Coordinates(origin.latitude + dLat, origin.longitude + dLon)
    }

    private fun place(id: String, north: Double, east: Double, name: String = id) =
        Place(id, name, at(north, east), 60, setOf(VoiceLanguage.ENGLISH))

    private val to = at(2000.0, 0.0)

    @Test
    fun `de camino, lo que queda junto al trayecto y en orden`() {
        val segundo = place("segundo", 1500.0, 100.0)
        val primero = place("primero", 500.0, -150.0)
        val lejos = place("lejos", 1000.0, 800.0)
        val detras = place("detras", -400.0, 0.0)
        val result = OnTheWay.between(origin, to, listOf(segundo, lejos, primero, detras))
        assertEquals(listOf("primero", "segundo"), result.map { it.id })
    }

    @Test
    fun `de camino, sin las paradas ni lo pegado a ellas, y como mucho dos`() {
        val pegado = place("pegado", 50.0, 0.0)
        val a = place("a", 600.0, 0.0)
        val b = place("b", 900.0, 0.0)
        val c = place("c", 1200.0, 0.0)
        val parada = place("parada", 700.0, 0.0)
        val result = OnTheWay.between(origin, to, listOf(pegado, a, b, c, parada), exclude = setOf("parada"))
        assertEquals(listOf("a", "b"), result.map { it.id })
    }

    @Test
    fun `un trayecto de cruzar la calle no tiene camino`() {
        assertTrue(OnTheWay.between(origin, at(150.0, 0.0), listOf(place("a", 75.0, 0.0))).isEmpty())
    }

    private val c = Phrasebook.Context(origin, emptyList(), ConversationMemory(), VoiceLanguage.SPANISH)

    @Test
    fun `al empezar, el viaje en una frase`() {
        val stops = listOf(place("1", 300.0, 0.0, "Templo de Claudio"), place("2", 600.0, 0.0, "Foro"), place("3", 900.0, 0.0, "Campidoglio"))
        val reply = Phrasebook.itineraryStarted(c, stops, totalMinutes = 235, onTheWay = listOf(place("x", 150.0, 0.0, "Arco de Constantino")))
        assertTrue(reply.startsWith("Perfecto: 3 paradas, de Templo de Claudio a Campidoglio, unas "), reply)
        assertTrue("Primera parada: Templo de Claudio, a " in reply, reply)
        assertTrue(reply.endsWith("De camino: Arco de Constantino."), reply)
    }

    @Test
    fun `la siguiente parada con lo de camino`() {
        val reply = Phrasebook.nextStop(c, place("f", 1000.0, 0.0, "Foro"), isLast = false, onTheWay = listOf(place("a", 300.0, 0.0, "Arco de Tito"), place("m", 600.0, 0.0, "Meta Sudans")))
        assertTrue(reply.startsWith("Siguiente parada: Foro, a "), reply)
        assertTrue(reply.endsWith("De camino: Arco de Tito y Meta Sudans."), reply)
        assertEquals(false, Phrasebook.nextStop(c, place("f", 1000.0, 0.0, "Foro"), isLast = false).contains("camino"))
    }

    @Test
    fun `el cierre cuenta lo que dio de si`() {
        assertEquals(
            "Hasta aquí el itinerario: 6 sitios y 3 historias en 3 horas y 20. Espero que lo hayas disfrutado.",
            Phrasebook.itineraryFinished(c, visited = 6, stories = 3, minutes = 200),
        )
        assertEquals(
            "Hasta aquí el itinerario: 1 sitio. Espero que lo hayas disfrutado.",
            Phrasebook.itineraryFinished(c, visited = 1),
        )
        assertEquals("Hasta aquí el itinerario. Espero que lo hayas disfrutado.", Phrasebook.itineraryFinished(c))
    }

    @Test
    fun `los nombres largos se recortan sin acabar en and o al`() {
        assertEquals("Basilica of Saints Nereus and Achilles", Phrasebook.shortName(place("n", 0.0, 0.0, "The Basilica of Saints Nereus and Achilles")))
        assertEquals("Basilica of Santo Stefano Rotondo", Phrasebook.shortName(place("s", 0.0, 0.0, "Basilica of Santo Stefano Rotondo al Celio")))
        assertEquals("Foro Romano", Phrasebook.shortName(place("f", 0.0, 0.0, "Foro Romano")))
    }
}
