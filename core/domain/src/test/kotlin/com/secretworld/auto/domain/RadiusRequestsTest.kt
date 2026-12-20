package com.secretworld.auto.domain

import com.secretworld.auto.domain.RadiusRequests.Change
import kotlin.test.Test
import kotlin.test.assertEquals

class RadiusRequestsTest {

    @Test
    fun `el radio se cambia de viva voz`() {
        mapOf(
            "pon el radio en 10 kilómetros" to Change.To(10),
            "radio de diez kilómetros" to Change.To(10),
            "busca hasta 5 km" to Change.To(5),
            "amplía el radio" to Change.Wider,
            "reduce el radio" to Change.Narrower,
            "más lejos" to Change.Wider,
            "más cerca" to Change.Narrower,
            "set the radius to twenty five kilometres" to Change.To(25),
            "riduci il raggio" to Change.Narrower,
        ).forEach { (heard, change) -> assertEquals(change, RadiusRequests.parse(heard), "«$heard»") }
    }

    @Test
    fun `lo demas no es el radio`() {
        listOf("qué hay cerca", "hoteles en Bocagrande", "llévame a la catedral", "farmacias a 5 kilómetros de aquí", "cuéntame más")
            .forEach { assertEquals(null, RadiusRequests.parse(it), "«$it»") }
    }

    @Test
    fun `se lleva al paso del mapa`() {
        assertEquals(25, RadiusRequests.snap(20))
        assertEquals(15, RadiusRequests.wider(10))
        assertEquals(5, RadiusRequests.narrower(10))
        assertEquals(300, RadiusRequests.wider(300))
    }
}
