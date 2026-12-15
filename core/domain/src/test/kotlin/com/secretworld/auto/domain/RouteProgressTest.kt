package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteProgressTest {

    // Un kilómetro al este y otro al norte, más o menos.
    private val path = listOf(Coordinates(10.0, -75.0), Coordinates(10.0, -74.99), Coordinates(10.01, -74.99))

    @Test
    fun `lo recorrido se borra`() {
        val at = Coordinates(10.0, -74.995)
        val progress = RouteProgress.along(path, at)
        assertEquals(listOf(at, path[1], path[2]), progress.ahead)
        assertTrue(progress.offMeters < 1.0)
    }

    @Test
    fun `en el segundo tramo, el primero ya no está`() {
        val at = Coordinates(10.005, -74.99)
        assertEquals(listOf(at, path[2]), RouteProgress.along(path, at).ahead)
    }

    @Test
    fun `fuera de la ruta, se sabe cuánto`() {
        val off = RouteProgress.along(path, Coordinates(9.999, -74.995)).offMeters
        assertEquals(111.0, off, 2.0)
    }

    @Test
    fun `sin ruta no falla`() {
        assertEquals(emptyList<Coordinates>(), RouteProgress.along(emptyList(), path[0]).ahead)
    }
}
