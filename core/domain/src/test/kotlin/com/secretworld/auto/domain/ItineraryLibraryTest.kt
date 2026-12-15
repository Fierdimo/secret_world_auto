package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItineraryLibraryTest {

    private val castle = place("1", "Castillo de San Felipe")
    private val museum = place("2", "Museo del Oro")
    private val square = place("3", "Plaza de los Coches")
    private val popa = place("4", "Cerro de la Popa")

    private fun saved(id: String, vararg stops: Place) =
        SavedItinerary(id, 0, ItineraryProposal(stops.toList(), 120, mealAfter = null, request = ItineraryRequest()))

    private val two = listOf(saved("a", museum, square), saved("b", castle, popa))

    @Test
    fun `ver los guardados se pide de viva voz`() {
        listOf("mis itinerarios", "muéstrame los itinerarios", "i miei itinerari", "show my itineraries")
            .forEach { assertEquals(VoiceCommand.ShowItineraries, VoiceGrammar.parse(it, emptyList()), "«$it»") }
        assertEquals(VoiceCommand.StartItinerary, VoiceGrammar.parse("empieza mi itinerario", emptyList()))
    }

    @Test
    fun `por numero, abrir o empezar`() {
        assertEquals(ItineraryLibrary.Choice(1, ItineraryLibrary.Action.OPEN), ItineraryLibrary.choose("el segundo", two))
        assertEquals(ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START), ItineraryLibrary.choose("empieza el primero", two))
        assertEquals(ItineraryLibrary.Choice(1, ItineraryLibrary.Action.START), ItineraryLibrary.choose("iniziamo il secondo", two))
    }

    @Test
    fun `por una de sus paradas`() {
        assertEquals(ItineraryLibrary.Choice(1, ItineraryLibrary.Action.START), ItineraryLibrary.choose("empieza el del castillo", two))
        assertEquals(ItineraryLibrary.Choice(0, ItineraryLibrary.Action.OPEN), ItineraryLibrary.choose("el del museo del oro", two))
    }

    @Test
    fun `borrar`() {
        assertEquals(ItineraryLibrary.Choice(0, ItineraryLibrary.Action.DELETE), ItineraryLibrary.choose("borra el primero", two))
    }

    @Test
    fun `sin nombrar ninguno, solo si hay uno`() {
        assertNull(ItineraryLibrary.choose("empieza", two))
        assertEquals(ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START), ItineraryLibrary.choose("empiézalo", two.take(1)))
        assertNull(ItineraryLibrary.choose("qué hay cerca", two))
    }

    private fun place(id: String, name: String) = Place(
        id = id,
        name = name,
        position = Coordinates(10.42, -75.55),
        narrationSeconds = 60,
        languages = setOf(VoiceLanguage.SPANISH),
    )

    @Test
    fun `los guardados se dicen por su primera parada`() {
        val c = Phrasebook.Context(Coordinates(10.4, -75.5), emptyList(), ConversationMemory(), VoiceLanguage.SPANISH)
        val said = Phrasebook.savedItineraries(c, two)
        assert("2 guardados" in said) { said }
        assert("Museo del Oro, de 2 paradas" in said) { said }
        assert("Castillo de San Felipe" in said) { said }
        assert(said.endsWith("¿Cuál empezamos?")) { said }
    }

    @Test
    fun `desde casa empieza en la primera parada a su hora`() {
        val plan = ItineraryDesigner.startingAt(saved("a", castle, popa).proposal.copy(stays = listOf(40, 20)), 600)
        assertEquals(600, plan.arrivals.first())
        assertEquals(600, plan.startMinute)
        // Termina cuando dice que termina.
        assertEquals(plan.arrivals.last() + 20, 600 + plan.minutes)
    }

    @Test
    fun `sin hora elegida, la comida cae a su hora`() {
        val plain = saved("a", castle, popa).proposal.copy(stays = listOf(40, 20))
        assertEquals(600, ItineraryDesigner.usualStart(plain))
        val lunch = plain.copy(mealAfter = 1)
        val start = ItineraryDesigner.usualStart(lunch)
        val plan = ItineraryDesigner.startingAt(lunch, start)
        val leaves = plan.arrivals[1] + plan.stays[1]
        assertEquals(true, leaves in ItineraryDesigner.LUNCH_FROM..ItineraryDesigner.LUNCH_FROM + 30)
        // Muy largo antes de comer: tampoco se madruga de más.
        assertEquals(480, ItineraryDesigner.usualStart(lunch.copy(stays = listOf(400, 60))))
    }

    @Test
    fun `poner y quitar la comida, y el tiempo de una parada`() {
        val plan = ItineraryDesigner.startingAt(saved("a", castle, museum, popa).proposal.copy(stays = listOf(60, 60, 60)), 660)
        // Tras cada cambio se vuelve a ver desde casa, como hace el teléfono.
        fun seen(changed: ItineraryProposal) = ItineraryDesigner.startingAt(changed, 660)
        val lunch = seen(ItineraryDesigner.withLunch(plan))
        assertEquals(1, lunch.mealAfter)
        assertEquals(plan.minutes + ItineraryDesigner.MEAL_MINUTES, lunch.minutes)
        assertEquals(plan, seen(ItineraryDesigner.withoutMeal(lunch)))
        // De mañana no se cruza la hora de comer: al terminar.
        assertEquals(2, ItineraryDesigner.withLunch(ItineraryDesigner.startingAt(plan, 480)).mealAfter)
        val longer = seen(ItineraryDesigner.staying(plan, museum, 90))
        assertEquals(listOf(60, 90, 60), longer.stays)
        assertEquals(plan.minutes + 30, longer.minutes)
    }

    @Test
    fun `lo mas conocido antes que lo mas cercano`() {
        val minor = (1..20).map { place("wiki:m$it", "Calle $it") }
        val duomo = place("wiki:d", "Catedral de Florencia")
        val editorial = place("9", "El pasaje secreto")
        val ranking = listOf(duomo.id) + minor.map { it.id }
        val best = ItineraryDesigner.highlights(minor + duomo + editorial, ranking, emptySet())
        assertEquals(setOf(duomo, editorial) + minor.take(11), best.toSet())
    }

    @Test
    fun `ni dos museos pegados ni fichas amontonadas en el centro`() {
        val gallery = place("wiki:1", "Museo Nacional")
        val portraits = place("wiki:2", "Museo del Retrato")
        val abbey = place("wiki:3", "Abadía")
        val topics = (1..3).map { place("$it", "Tema $it").copy(position = Coordinates(10.5, -75.5)) }
        val ranking = listOf(gallery.id, portraits.id, abbey.id)
        val all = listOf(gallery, portraits, abbey) + topics
        assertEquals(listOf(gallery, abbey), ItineraryDesigner.highlights(all, ranking, emptySet()))
        // Quien pide arte sí quiere los dos.
        assertEquals(listOf(gallery, portraits, abbey), ItineraryDesigner.highlights(all, ranking, setOf(Interest.ART)))
    }
}
