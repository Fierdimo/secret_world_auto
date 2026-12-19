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
    fun `lo que no es moverse sigue siendo lo que era`() {
        listOf(
            "inicia el itinerario", "qué hay cerca", "llévame a la catedral", "vuelve a contarlo",
            "muéstrame los itinerarios", "hoteles en Bocagrande", "muéstrame los hoteles en el mapa",
        ).forEach { assertEquals(null, ScreenRequests.parse(it), "«$it»") }
    }
}
