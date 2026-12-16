package com.secretworld.auto.domain

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaceReaderTest {

    private class Says(private val answer: String) : LanguageModel {
        override val ready = true
        var asked = ""
        override suspend fun complete(prefix: String, request: String, singleLine: Boolean, stopAt: Char?): String {
            asked = prefix + request
            return answer
        }
    }

    private val tower = Place(
        "1", "Torre del Reloj", Coordinates(10.4, -75.5), 60, emptySet(),
        summary = "La torre del reloj (en inglés: Clock Tower) es la entrada a la ciudad amurallada. Se construyó en 1888 sobre la antigua boca del puente.",
    )

    private fun fact(answer: String, place: Place = tower) = runBlocking { PlaceReader(Says(answer)).fact(place, VoiceLanguage.SPANISH) }

    @Test
    fun `el dato vale si es una frase y sus numeros estan en la ficha`() {
        assertEquals("La Torre del Reloj se construyó en 1888.", fact(" «La Torre del Reloj se construyó en 1888.» "))
        assertNull(fact("La Torre del Reloj se construyó en 1533."))
        assertNull(fact("La Torre del Reloj se construyó sobre la antigua boca del"))
        assertNull(fact("Sí."))
        assertNull(fact("La Torre del Reloj se construyó en 1888.", tower.copy(summary = "Una torre.")))
    }

    @Test
    fun `solo lo muy alto no es para ninos, y lo que no se entiende no cuenta`() {
        fun unfit(answer: String) = runBlocking { PlaceReader(Says(answer)).unfitForChildren(tower) }
        assertEquals(true, unfit("8"))
        assertEquals(false, unfit("3"))
        assertNull(unfit("No lo sé"))
    }
}
