package com.secretworld.auto.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ExperiencesTest {

    private val kinds = listOf("Iglesia", "Jardín", "Museo", "Tumba", "Taberna", "Palacio")
    private val texts = listOf(
        "Una iglesia con su capilla y una reliquia.", "Un jardín con una fuente.", "Pintura y escultura de un gran artista.",
        "Dicen que hay un fantasma: es una leyenda.", "Vino y cerveza en el barrio.", "Aquí el emperador ganó una batalla.",
    )

    /** Una ciudad de [size] sitios, a unos 200 m unos de otros. Los pares, de Wikipedia. */
    private fun city(size: Int) = List(size) { i ->
        Place(
            if (i % 2 == 0) "wiki:Q$i" else "$i", "${kinds[i % 6]} número$i", Coordinates(41.89 + i / 10 * 0.0019, 12.48 + i % 10 * 0.0025),
            60, emptySet(), summary = texts[i % 6],
        )
    }

    private fun ask(
        places: List<Place>, seed: Int, past: List<PastProposal> = emptyList(), saved: List<Set<String>> = emptyList(),
        interests: Set<Interest> = emptySet(), visited: Set<String> = emptySet(),
    ) = Experiences.propose(
        places, places.filter { it.isFromWikipedia }.map { it.id }, places.filter { !it.isFromWikipedia }.map { it.id },
        ItineraryRequest(minutes = 180, interests = interests), TravellerProfile(visited = visited), 600, past, saved, random = Random(seed),
    )

    private fun Experience.ids() = proposal.stops.mapTo(HashSet()) { it.id }

    @Test
    fun `tres ideas distintas, sin paradas en comun y en el tiempo pedido`() = repeat(20) { seed ->
        val found = ask(city(80), seed)
        assertEquals(3, found.map { it.theme }.toSet().size)
        assertEquals(found.sumOf { it.proposal.stops.size }, found.flatMap { it.ids() }.toSet().size)
        found.forEach { assertTrue(it.proposal.stops.size >= 2 && it.proposal.minutes <= 180 && it.anchor in it.proposal.stops) }
        assertTrue(found.first().theme in setOf(Theme.ESSENTIAL, Theme.ICON))
    }

    @Test
    fun `dos personas que piden lo mismo no reciben lo mismo`() {
        assertNotEquals(ask(city(80), 1).map { it.ids() }, ask(city(80), 2).map { it.ids() })
    }

    @Test
    fun `no se repite lo propuesto ni lo guardado`() {
        val past = mutableListOf<PastProposal>()
        repeat(8) { seed ->
            val saved = listOf(setOf("1", "3", "5"))
            val found = ask(city(80), seed, past, saved)
            found.forEach { made -> assertTrue((past.map { it.stops } + saved).none { it == made.ids() }) }
            past += found.map { PastProposal(it.theme, it.ids()) }
        }
        assertTrue(past.size >= 20)
    }

    @Test
    fun `en un pueblo se acaban, y entonces no se repite`() {
        val past = mutableListOf<PastProposal>()
        repeat(30) { seed -> past += ask(city(5), seed, past).map { PastProposal(it.theme, it.ids()) } }
        assertEquals(past.size, past.map { it.stops }.toSet().size)
        assertTrue(ask(city(5), 99, past).isEmpty())
        assertTrue(ask(city(2), 1).isEmpty())
    }

    @Test
    fun `lo visitado no vuelve, y lo que se pide manda`() {
        val places = city(220)
        val visited = places.take(20).mapTo(HashSet()) { it.id }
        val found = ask(places, 3, visited = visited, interests = setOf(Interest.ART))
        // Son museos de más de una hora: en tres caben dos.
        assertEquals(listOf(2, 2, 2), found.map { it.proposal.stops.size })
        assertTrue(found.flatMap { it.proposal.stops }.all { it.id !in visited && Interest.ART in PlaceKinds.interestsOf(it) })
    }

    @Test
    fun `el mismo sitio con dos fichas es una sola parada`() {
        val places = city(40) + listOf(
            Place("a", "Kinkaku-ji", Coordinates(41.8900, 12.4812), 60, emptySet(), summary = "Un templo."),
            Place("b", "El templo Kinkakuji", Coordinates(41.8920, 12.4830), 60, emptySet(), summary = "Un templo."),
        )
        repeat(40) { seed -> ask(places, seed).forEach { assertTrue(!it.ids().containsAll(setOf("a", "b"))) } }
    }

    private fun askFor(places: List<Place>, seed: Int, travellers: Travellers) = Experiences.propose(
        places, places.filter { it.isFromWikipedia }.map { it.id }, places.filter { !it.isFromWikipedia }.map { it.id },
        ItineraryRequest(minutes = 180), TravellerProfile(), 600, random = Random(seed), travellers = travellers,
    )

    @Test
    fun `la primera vez empieza por lo mas famoso, y quien ya la conoce no lo recibe`() = repeat(20) { seed ->
        val first = askFor(city(80), seed, Travellers(firstTime = true)).first()
        assertEquals(Theme.ESSENTIAL, first.theme)
        assertTrue(first.ids().any(setOf("wiki:Q0", "wiki:Q2", "wiki:Q4", "wiki:Q6", "wiki:Q8")::contains))
        val again = askFor(city(80), seed, Travellers(firstTime = false))
        assertEquals(Theme.SECRET, again.first().theme)
        assertTrue(again.none { it.theme == Theme.ESSENTIAL })
    }

    @Test
    fun `con ninos no sale lo que no es para ellos`() {
        val grim = List(30) { i -> Place("g$i", "Cripta de los huesos $i", Coordinates(41.89 + i * 0.0005, 12.481), 60, emptySet(), summary = "Esqueletos y calaveras.") }
        repeat(20) { seed -> assertTrue(askFor(city(40) + grim, seed, Travellers(Company.CHILDREN)).flatMap { it.ids() }.none { it.startsWith("g") }) }
        assertTrue((0 until 20).any { seed -> askFor(city(40) + grim, seed, Travellers()).flatMap { it.ids() }.any { it.startsWith("g") } })
    }

    @Test
    fun `andar poco es ir con calma y sin alejarse`() = repeat(20) { seed ->
        val found = askFor(city(80), seed, Travellers(easy = true))
        assertTrue(found.isNotEmpty())
        found.forEach { e ->
            assertEquals(Pace.RELAXED, e.proposal.request.pace)
            assertTrue(e.proposal.stops.zipWithNext { a, b -> a.position.distanceTo(b.position) }.sum() <= 1_800)
        }
    }
}
