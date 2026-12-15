package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.MealPlan
import com.secretworld.auto.domain.Pace
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TourStoreTest {

    private val dir = Files.createTempDirectory("tour").toFile()
    private var clock = 1_000_000_000_000L
    private val store = TourStore(dir) { clock }
    private val hour = 3600_000L

    private fun place(id: String, kind: String? = null) = Place(
        id = id, name = "Sitio $id", position = Coordinates(10.42, -75.53), narrationSeconds = 60,
        languages = setOf(VoiceLanguage.SPANISH), city = "Cartagena", summary = "Una historia.",
        contentLanguage = VoiceLanguage.SPANISH, kind = kind,
    )

    private val progress = TourStore.Progress(
        proposal = ItineraryProposal(
            stops = listOf(place("a"), place("b"), place("c")),
            minutes = 180,
            mealAfter = 1,
            request = ItineraryRequest(pace = Pace.NORMAL),
            from = Coordinates(10.40, -75.50),
            startMinute = 600,
            arrivals = listOf(610, 660, 760),
            stays = listOf(30, 25, 40),
            meal = MealPlan(listOf(place("r", kind = "restaurant"))),
        ),
        index = 1,
        mealAfter = null,
        startedAt = clock - hour,
        visited = setOf("a", "b"),
        heard = setOf("a"),
        arrivedAt = clock - 60_000,
        lunchOffered = false,
        eating = place("r", kind = "restaurant"),
        savedId = "guardado",
    )

    @Test
    fun `se retoma tal como estaba`() {
        store.save(progress)
        assertEquals(progress, TourStore(dir) { clock }.load())
    }

    @Test
    fun `sin ninguno a medias no hay nada`() {
        assertNull(store.load())
    }

    @Test
    fun `terminado, no vuelve`() {
        store.save(progress)
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun `tras una comida larga sigue, al dia siguiente no`() {
        store.save(progress)
        clock += 4 * hour
        assertEquals(progress, store.load())
        clock += 9 * hour
        assertNull(store.load())
    }

    @Test
    fun `lo que no se entiende se descarta`() {
        File(dir, "tour.json").writeText("{roto")
        assertNull(store.load())
    }
}
