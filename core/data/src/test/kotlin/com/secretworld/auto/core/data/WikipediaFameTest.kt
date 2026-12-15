package com.secretworld.auto.core.data

import com.secretworld.auto.domain.VoiceLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

class WikipediaFameTest {

    private fun page(id: Int, index: Int, title: String, type: String?) =
        """"$id":{"pageid":$id,"index":$index,"title":"$title","coordinates":[{"lat":43.7,"lon":11.2${type?.let { ""","type":"$it"""" }.orEmpty()}}]}"""

    @Test
    fun `por fama, sin ciudades ni eventos, aunque lleguen desordenados`() {
        val body = """{"query":{"pages":{${
            listOf(
                page(9, 4, "Ponte Vecchio", "landmark"),
                page(5, 1, "Florencia", "city"),
                page(7, 2, "Galería Uffizi", "landmark"),
                page(8, 3, "Conspiración de los Pazzi", "landmark"),
                page(3, 5, "Ana María Luisa de Médici", null),
            ).joinToString(",")
        }}}}"""
        val (titles, city) = WikipediaPlaces(famous = true).rankedTitles(VoiceLanguage.SPANISH, body)
        assertEquals(listOf("Galería Uffizi", "Ponte Vecchio"), titles)
        assertEquals("Florencia", city)
    }
}
