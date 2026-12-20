package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceFactsTest {

    private val center = Coordinates(10.40, -75.55)

    private fun hotel(id: String, metres: Double, vararg tags: Pair<String, String>) =
        Place(id, "Hotel $id", Coordinates(10.40 + metres / 111_000, -75.55), 0, emptySet(), tags = tags.toMap())

    @Test
    fun `en otra zona va primero lo mejor descrito, y se dice lo que se sabe`() {
        val bare = hotel("a", 50.0)
        val known = hotel("b", 900.0, "website" to "x", "phone" to "1")
        val starred = hotel("c", 1500.0, "stars" to "4", "swimming_pool" to "yes")
        assertEquals(listOf("c", "b", "a"), PlaceFacts.ranked(listOf(bare, known, starred), center).map { it.id })
        assertEquals(listOf("4 estrellas", "Con piscina"), PlaceFacts.describe(starred, VoiceLanguage.SPANISH))
        assertEquals(listOf("Mariscos"), PlaceFacts.describe(hotel("d", 0.0, "cuisine" to "seafood;fish"), VoiceLanguage.SPANISH))
        assertEquals(listOf("4 stelle", "Con piscina"), PlaceFacts.describe(starred, VoiceLanguage.ITALIAN))
        assertEquals(emptyList(), PlaceFacts.describe(bare, VoiceLanguage.ENGLISH))
    }

    @Test
    fun `de otra zona no se dice lo lejos que esta del coche`() {
        val c = Phrasebook.Context(center, emptyList(), ConversationMemory(), VoiceLanguage.SPANISH)
        val said = Phrasebook.found(c, "hoteles", listOf(hotel("c", 1500.0, "stars" to "4")), area = "Bocagrande")
        assert("Hotel c, de 4 estrellas" in said && "minuto" !in said) { said }
    }

    @Test
    fun `alrededor se dice cuantos hay y se ofrecen mas`() {
        val c = Phrasebook.Context(center, emptyList(), ConversationMemory(), VoiceLanguage.SPANISH)
        val three = listOf(hotel("a", 100.0), hotel("b", 200.0), hotel("c", 300.0))
        val said = Phrasebook.nearby(c, three, total = 12)
        assert("12 sitios" in said && "más" in said) { said }
        assert("por último" in Phrasebook.nearbyMore(c, three, left = 0)) 
        assert("No hay más" in Phrasebook.nearbyMore(c, emptyList(), left = 0))
    }
}
