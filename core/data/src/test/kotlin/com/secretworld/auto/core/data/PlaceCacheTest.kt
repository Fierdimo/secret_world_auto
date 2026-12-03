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
}
