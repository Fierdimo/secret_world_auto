package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceCacheTest {

    private val cache = PlaceCache(Files.createTempDirectory("places").toFile())
    private val colosseum = Coordinates(41.8902, 12.4922)
    private val sight = Place("colosseo", "Colosseo", colosseum, 60, setOf(VoiceLanguage.ITALIAN))
    private val offline: suspend () -> List<Place> = { throw IOException("sin red") }

    @Test
    fun `sin red, lo guardado de la misma celda`() = runTest {
        cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        assertEquals(listOf(sight), cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN, offline))
    }

    @Test
    fun `sin red y a 3 km, lo guardado de la celda mas cercana`() = runTest {
        cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        // El Pincio: otra celda, dentro de la misma zona sin conexión.
        val pincio = Coordinates(41.9115, 12.4800)
        assertEquals(listOf(sight), cache.around(pincio, "catalogue", VoiceLanguage.ITALIAN, offline))
    }

    @Test
    fun `sin red y lejos, nada`() = runTest {
        cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        assertTrue(cache.around(Coordinates(41.80, 12.25), "catalogue", VoiceLanguage.ITALIAN, offline).isEmpty())
    }

    @Test
    fun `otra consulta u otro idioma no valen`() = runTest {
        cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        val near = Coordinates(41.9115, 12.4800)
        assertTrue(cache.around(near, "q:restaurant", VoiceLanguage.ITALIAN, offline).isEmpty())
        assertTrue(cache.around(near, "catalogue", VoiceLanguage.ENGLISH, offline).isEmpty())
    }

    @Test
    fun `con red, en la misma celda pero lejos de donde se pidio, se vuelve a pedir`() = runTest {
        // Velian Hill y Via del Corso caen en la misma celda, a 1,6 km.
        val velia = Coordinates(41.8911, 12.4892)
        val corso = Coordinates(41.9040, 12.4800)
        val column = Place("colonna", "Colonna di Marco Aurelio", corso, 60, setOf(VoiceLanguage.ITALIAN))
        cache.around(velia, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        assertEquals(listOf(column), cache.around(corso, "catalogue", VoiceLanguage.ITALIAN) { listOf(column) })
        // Y sin red, lo guardado: lo último pedido en la celda.
        assertEquals(listOf(column), cache.around(corso, "catalogue", VoiceLanguage.ITALIAN, offline))
    }

    @Test
    fun `cerca de donde se pidio, no se vuelve a pedir`() = runTest {
        cache.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(sight) }
        var asked = false
        val result = cache.around(Coordinates(41.8920, 12.4930), "catalogue", VoiceLanguage.ITALIAN) { asked = true; emptyList() }
        assertEquals(listOf(sight), result)
        assertEquals(false, asked)
    }

    @Test
    fun `lo guardado sin el punto de partida se vuelve a pedir con red, y sin red sirve`() = runTest {
        val dir = Files.createTempDirectory("old").toFile()
        val old = PlaceCache(dir)
        // El formato de antes: la lista sola.
        java.io.File(dir, "places/2095_625_it_catalogue.json").writeText(
            """[{"id":"colosseo","name":"Colosseo","lat":41.8902,"lon":12.4922,"narrationSeconds":60,"languages":["it"]}]""",
        )
        assertEquals(listOf(sight), old.around(colosseum, "catalogue", VoiceLanguage.ITALIAN, offline))
        val fresh = sight.copy(id = "nuevo")
        assertEquals(listOf(fresh), old.around(colosseum, "catalogue", VoiceLanguage.ITALIAN) { listOf(fresh) })
    }
}
