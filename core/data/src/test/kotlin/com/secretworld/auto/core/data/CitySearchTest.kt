package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import kotlin.test.Test
import kotlin.test.assertEquals

class CitySearchTest {

    private val florencia = City("Florencia", "Toscana, Italia", Coordinates(43.7696, 11.2558))
    private val firenze = City("Firenze", "Toscana, Italia", Coordinates(43.7698, 11.2556))
    private val caqueta = City("Florencia", "Caquetá, Colombia", Coordinates(1.6144, -75.6062))

    @Test
    fun `la misma ciudad con dos nombres sale una vez, y primero la del sistema`() {
        assertEquals(listOf(florencia, caqueta), CitySearch.merge(listOf(florencia), listOf(caqueta, firenze)))
    }

    @Test
    fun `homonimas de paises distintos siguen las dos`() {
        assertEquals(2, CitySearch.merge(emptyList(), listOf(caqueta, florencia)).size)
    }
}
