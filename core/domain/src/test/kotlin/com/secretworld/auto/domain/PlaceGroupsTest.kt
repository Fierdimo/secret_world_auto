package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceGroupsTest {

    private val colosseum = Coordinates(41.8902, 12.4922)
    private val forum = Coordinates(41.8925, 12.4853)
    private val vatican = Coordinates(41.9022, 12.4539)
    private val ostia = Coordinates(41.7557, 12.2922)
    private val places = listOf(forum, colosseum, vatican, ostia)
    private val first = listOf(1, 0, 2, 3)

    @Test
    fun `de lejos, uno por zona, con el mas conocido delante`() {
        val groups = PlaceGroups.of(places, first, 9.0, 54.0)
        assertEquals(listOf(PlaceGroups.Group(1, listOf(1, 0, 2)), PlaceGroups.Group(3, listOf(3))), groups)
    }

    @Test
    fun `de cerca, cada uno por su lado`() {
        assertEquals(listOf(1, 1, 1, 1), PlaceGroups.of(places, first, 16.0, 54.0).map { it.members.size })
    }

    @Test
    fun `no se pierde ni se repite ninguno, a cualquier zoom`() {
        val many = List(300) { Coordinates(41.7 + it % 17 * 0.02, 12.3 + it % 23 * 0.015) }
        (3..17).forEach { zoom ->
            val all = PlaceGroups.of(many, many.indices.toList(), zoom.toDouble(), 54.0).flatMap { it.members }
            assertEquals(many.indices.toList(), all.sorted())
        }
        assertTrue(PlaceGroups.of(emptyList(), emptyList(), 10.0, 54.0).isEmpty())
    }
}
