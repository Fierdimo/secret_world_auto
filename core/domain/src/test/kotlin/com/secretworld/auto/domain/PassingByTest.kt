package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PassingByTest {

    private val origin = Coordinates(41.9028, 12.4964) // Roma

    private fun place(id: String, northMeters: Double = 0.0, eastMeters: Double = 0.0): Place {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * Math.cos(Math.toRadians(origin.latitude)))
        return Place(id, id, Coordinates(origin.latitude + dLat, origin.longitude + dLon), 75, setOf(VoiceLanguage.ENGLISH))
    }

    /** Hacia el norte a 50 km/h. */
    private fun driving(heading: Double? = 0.0, speed: Double = 14.0, parked: Boolean = false) =
        VehicleState(origin, heading, speed, parked)

    private val passing = PassingBy()

    @Test
    fun `de que lado queda`() {
        assertEquals(PassingBy.Side.LEFT, passing.next(driving(), listOf(place("a", 150.0, -80.0)), emptySet())?.side)
        assertEquals(PassingBy.Side.RIGHT, passing.next(driving(), listOf(place("a", 150.0, 80.0)), emptySet())?.side)
        assertEquals(PassingBy.Side.AHEAD, passing.next(driving(), listOf(place("a", 150.0, 10.0)), emptySet())?.side)
    }

    @Test
    fun `el lado depende del rumbo`() {
        // Al este del coche: a la derecha yendo al norte, a la izquierda yendo al sur.
        val este = place("este", northMeters = 100.0, eastMeters = 100.0)
        assertEquals(PassingBy.Side.RIGHT, passing.next(driving(heading = 0.0), listOf(este), emptySet())?.side)
        val esteDetras = place("este", northMeters = -100.0, eastMeters = 100.0)
        assertEquals(PassingBy.Side.LEFT, passing.next(driving(heading = 180.0), listOf(esteDetras), emptySet())?.side)
    }

    @Test
    fun `lo que queda detras no se dice`() {
        assertNull(passing.next(driving(), listOf(place("a", -100.0, 50.0)), emptySet()))
    }

    @Test
    fun `lo que queda lejos de la calle no se ve`() {
        assertNull(passing.next(driving(), listOf(place("a", 100.0, 600.0)), emptySet()))
    }

    @Test
    fun `lo que aun queda lejos espera`() {
        // A 14 m/s, 1 km son 71 s: aún no.
        assertNull(passing.next(driving(), listOf(place("a", 1000.0, 50.0)), emptySet()))
        // Más despacio, 200 m ya están dentro de la ventana.
        assertEquals("a", passing.next(driving(speed = 14.0), listOf(place("a", 200.0, 50.0)), emptySet())?.place?.id)
    }

    @Test
    fun `parado o sin rumbo no avisa`() {
        val a = place("a", 100.0, 50.0)
        assertNull(passing.next(driving(parked = true), listOf(a), emptySet()))
        assertNull(passing.next(driving(heading = null), listOf(a), emptySet()))
        assertNull(passing.next(driving(speed = 1.0), listOf(a), emptySet()))
    }

    @Test
    fun `no repite y elige el primero por el que se pasa`() {
        val primero = place("primero", 80.0, 60.0)
        val segundo = place("segundo", 200.0, -60.0)
        assertEquals("primero", passing.next(driving(), listOf(segundo, primero), emptySet())?.place?.id)
        assertEquals("segundo", passing.next(driving(), listOf(segundo, primero), setOf("primero"))?.place?.id)
    }

    @Test
    fun `la frase del aviso es la primera, sin parentesis`() {
        val text = "The Colosseum (/ˌkɒləˈsiːəm/; Italian: Colosseo [kolosˈsɛːo]) is an elliptical amphitheatre in the centre of Rome. It was built in 72 AD."
        assertEquals("The Colosseum is an elliptical amphitheatre in the centre of Rome.", PassingBy.teaser(text))
    }

    @Test
    fun `sin el also known as que deja cojo el parentesis`() {
        val text = "The Basilica of Saint Sylvester the First (Latin: Sancti Silvestri), also known as San Silvestro in Capite, is a minor basilica in Rome."
        assertEquals("The Basilica of Saint Sylvester the First is a minor basilica in Rome.", PassingBy.teaser(text))
    }

    @Test
    fun `sin frase si es demasiado larga o se corta en una abreviatura`() {
        val larga = (1..40).joinToString(" ") { "palabra" } + "."
        assertNull(PassingBy.teaser(larga))
        assertNull(PassingBy.teaser("Basilica of St. Peter is a church in Vatican City built over centuries."))
    }

    @Test
    fun `el aviso no repite el nombre y termina preguntando`() {
        val coliseo = Place("c", "Colosseum", origin, 75, setOf(VoiceLanguage.ENGLISH))
        val c = Phrasebook.Context(origin, emptyList(), ConversationMemory(), VoiceLanguage.SPANISH)
        val conFrase = Phrasebook.passingBy(c, coliseo, PassingBy.Side.LEFT, "The Colosseum is an elliptical amphitheatre.")
        assertEquals("A tu izquierda: The Colosseum is an elliptical amphitheatre. ¿Te cuento más?", conFrase)
        val sinFrase = Phrasebook.passingBy(c, coliseo, PassingBy.Side.RIGHT, null)
        assertEquals("A tu derecha: Colosseum. ¿Te cuento más?", sinFrase)
    }
}
