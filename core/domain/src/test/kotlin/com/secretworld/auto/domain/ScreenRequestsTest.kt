package com.secretworld.auto.domain

import com.secretworld.auto.domain.ScreenRequests.Target
import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenRequestsTest {

    @Test
    fun `se va a cada pantalla de viva voz`() {
        mapOf(
            "ve al inicio" to Target.HOME, "inicio" to Target.HOME, "vuelve a la pantalla principal" to Target.HOME, "go home" to Target.HOME,
            "atrás" to Target.BACK, "vuelve" to Target.BACK, "torna indietro" to Target.BACK,
            "abre los ajustes" to Target.SETTINGS, "ajustes del coche" to Target.CAR,
            "ve a destinos" to Target.DESTINATIONS, "abre el mapa" to Target.NEAR,
            "ve a itinerarios" to Target.TRIPS,
        ).forEach { (heard, target) -> assertEquals(target, ScreenRequests.parse(heard), "«$heard»") }
    }

    @Test
    fun `una ciudad se abre de viva voz`() {
        assertEquals("londres", ScreenRequests.city("entra en Londres"))
        assertEquals("londres", ScreenRequests.city("abre destinos y entra en Londres"))
        assertEquals("roma", ScreenRequests.city("explora Roma"))
        assertEquals("nueva york", ScreenRequests.city("abre la ciudad de Nueva York"))
        listOf("muéstrame Londres", "mústreme Londres", "qué puedo ver en Londres", "qué hay en Londres", "enséñame Londres",
            "quiero conocer Londres", "lugares en Londres", "what can I see in London", "show me London", "cosa posso vedere a Londra")
            .forEach { assert(ScreenRequests.city(it) in setOf("londres", "london", "londra")) { "«$it» → ${ScreenRequests.city(it)}" } }
        assertEquals("londres", ScreenRequests.city("qué puedo ver en Londres hoy"))
        assertEquals("cartagena colombia", ScreenRequests.city("Secretmuéstrame, Cartagena, Colombia."))
        assertEquals("cartagena colombia", ScreenRequests.city("muéstrame algo de Cartagena, Colombia"))
        listOf("abre los ajustes", "abre el mapa", "muéstrame los itinerarios", "abre el tercero", "ve a destinos", "hoteles en Bocagrande",
            "muéstrame hoteles en Londres", "muéstrame el cuarto itinerario", "qué hay cerca", "muéstrame lo que hay alrededor")
            .forEach { assertEquals(null, ScreenRequests.city(it), "«$it»") }
    }

    @Test
    fun `lo que no es moverse sigue siendo lo que era`() {
        listOf(
            "inicia el itinerario", "qué hay cerca", "llévame a la catedral", "vuelve a contarlo",
            "muéstrame los itinerarios", "hoteles en Bocagrande", "muéstrame los hoteles en el mapa",
        ).forEach { assertEquals(null, ScreenRequests.parse(it), "«$it»") }
    }
}
