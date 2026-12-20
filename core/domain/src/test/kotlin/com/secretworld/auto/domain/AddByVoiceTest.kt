package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class AddByVoiceTest {

    @Test
    fun `lo que se pide anadir, por su nombre`() {
        assertEquals("tate modern", ItineraryRequests.addedName("agrega la Tate Modern al itinerario"))
        assertEquals("museo britanico", ItineraryRequests.addedName("Añade el Museo Británico a mi itinerario"))
        assertEquals("big ben", ItineraryRequests.addedName("add Big Ben to my itinerary"))
        assertEquals("colosseo", ItineraryRequests.addedName("aggiungi il Colosseo"))
        assertEquals(null, ItineraryRequests.addedName("agrega este sitio"))
        assertEquals(null, ItineraryRequests.addedName("añade dónde comer"))
        assertEquals(null, ItineraryRequests.addedName("qué hay cerca"))
    }

    @Test
    fun `agrega este es el que se mira`() {
        assert(ItineraryRequests.addsThis("agrega este sitio"))
        assert(ItineraryRequests.addsThis("add this one"))
        assert(!ItineraryRequests.addsThis("agrega la Tate Modern"))
    }

    @Test
    fun `uno en blanco se pide de viva voz`() {
        listOf("crea un itinerario en blanco", "nuevo itinerario en blanco", "blank itinerary", "un itinerario vacío")
            .forEach { assertEquals(VoiceCommand.BuildItinerary, VoiceGrammar.parse(it, emptyList()), "«$it»") }
    }
}
