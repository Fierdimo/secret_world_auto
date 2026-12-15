package com.secretworld.auto.core.data

import com.secretworld.auto.domain.Coordinates
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CatalogueRepositoryTest {

    private val rome = Coordinates(41.9028, 12.4964)

    private class FakeApi(
        private val response: PlacesResponse? = null,
        private val error: Throwable? = null,
    ) : SecretWorldApi {
        var calls = 0
        override suspend fun placesNearby(request: PlacesRequest): PlacesResponse {
            calls++
            error?.let { throw it }
            return response!!
        }

    }

    private fun okResponse() = PlacesResponse(
        data = listOf(
            PlaceDto(
                oid = 7614,
                name = "Colosseum",
                description = "The Colosseum stands as a monumental testament to Roman " +
                    "engineering, built under Vespasian and finished by his son Titus.",
                imagePath = "https://sworld.co.uk/x.jpeg",
                address = PlaceAddressDto(41.8902, 12.4922, NamedDto("Roma"), NamedDto("Italia")),
            ),
        ),
    )

    @Test
    fun `sirve lugares del API cuando responde`() = runTest {
        val result = CatalogueRepository(FakeApi(response = okResponse())).nearby(rome)

        assertEquals(CatalogueRepository.Source.LIVE, result.source)
        assertEquals("Colosseum", result.places.single().name)
        assertNull(result.failure)
    }

    @Test
    fun `cae al respaldo cuando el API falla, y dice por que`() = runTest {
        val result = CatalogueRepository(FakeApi(error = java.io.IOException("sin red")))
            .nearby(rome)

        assertEquals(CatalogueRepository.Source.FALLBACK, result.source)
        assertTrue(result.places.isNotEmpty(), "nunca una pantalla vacia")
        assertEquals("sin red", result.failure)
    }

    @Test
    fun `cae al respaldo si el API responde sin lugares utilizables`() = runTest {
        // Solo articulos de marketing: llegan sin ciudad y el mapeador los descarta.
        val soloArticulos = PlacesResponse(
            data = listOf(
                PlaceDto(
                    oid = 1,
                    name = "Best AI Trip Planner in Rome 2026",
                    description = "Long marketing copy about planning trips with our product.",
                    address = PlaceAddressDto(41.9, 12.5, NamedDto(""), NamedDto("Italia")),
                ),
            ),
        )

        val result = CatalogueRepository(FakeApi(response = soloArticulos)).nearby(rome)

        assertEquals(CatalogueRepository.Source.FALLBACK, result.source)
        assertNotNull(result.failure)
    }

    @Test
    fun `no repite la llamada mientras el coche no se mueva apenas`() = runTest {
        val api = FakeApi(response = okResponse())
        val repository = CatalogueRepository(api)

        repository.nearby(rome)
        repository.nearby(Coordinates(rome.latitude + 0.0001, rome.longitude))

        assertEquals(1, api.calls, "unos metros no justifican otra llamada de red")
    }

    @Test
    fun `el texto narrado es el mismo que muestra la ficha`() = runTest {
        val repository = CatalogueRepository(FakeApi(response = okResponse()))
        val place = repository.nearby(rome).places.single()

        assertEquals(place.summary, repository.textFor(place, com.secretworld.auto.domain.VoiceLanguage.ENGLISH))
    }

    @Test
    fun `dos articulos de Wikipedia con el mismo nombre salen una vez, el mas cercano`() = runTest {
        // Dos elementos de Wikidata cuyo artículo se titula igual: pasó con la
        // Domus Aurea, que salía dos veces en el itinerario.
        val cache = PlaceCache(java.nio.file.Files.createTempDirectory("places").toFile())
        val far = place("wiki:Q2", "Domus Aurea", Coordinates(41.8917, 12.4954))
        val near = place("wiki:Q1", "domus aurea ", Coordinates(41.8930, 12.4970))
        val other = place("wiki:Q3", "Baths of Titus", Coordinates(41.8925, 12.4960))
        cache.around(rome, "wikidata", com.secretworld.auto.domain.VoiceLanguage.ENGLISH) { listOf(far, near, other) }

        // Con lo guardado en la caché no se llega a pedir nada a Wikipedia.
        val places = CatalogueRepository(FakeApi(response = okResponse()), WikipediaPlaces(), cache).nearby(rome).places

        assertEquals(listOf("wiki:Q1"), places.filter { it.name.trim().equals("Domus Aurea", ignoreCase = true) }.map { it.id })
        assertTrue(places.any { it.name == "Baths of Titus" })
    }

    @Test
    fun `una ficha de nombre corto no quita las de Wikipedia`() = runTest {
        // «Big Ben» se quedaba en nada al comparar, y en Londres no salía ningún sitio.
        val london = Coordinates(51.5074, -0.1278)
        fun dto(id: Long, name: String) = PlaceDto(
            oid = id, name = name, imagePath = "https://sworld.co.uk/x.jpeg",
            description = "One of the most recognisable landmarks of the city, and it hides more than one secret inside.", languageCode = "en",
            address = PlaceAddressDto(51.5007, -0.1246, NamedDto("Londra"), NamedDto("Regno Unito")),
        )
        val api = FakeApi(response = PlacesResponse(data = listOf(dto(1, "Big Ben"), dto(2, "London"), dto(3, "Westminster Palace"))))
        val spanish = com.secretworld.auto.domain.VoiceLanguage.SPANISH
        val cache = PlaceCache(java.nio.file.Files.createTempDirectory("places").toFile())
        val wiki = listOf(
            place("wiki:Q1", "Museo Británico", Coordinates(51.5194, -0.1270)),
            place("wiki:Q2", "London Eye", Coordinates(51.5033, -0.1196)),
            place("wiki:Q3", "Big Ben", Coordinates(51.5007, -0.1246)),
        )
        cache.around(london, "wikidata", spanish) { wiki }

        val all = CatalogueRepository(api, WikipediaPlaces(), cache).nearby(london, language = spanish).places.map { it.id }
        assertEquals(setOf("wiki:Q1", "wiki:Q2"), all.filter { it.startsWith("wiki:") }.toSet())
        // Quien solo narra en español no se queda sin el Big Ben porque el catálogo lo tenga en inglés.
        val own = CatalogueRepository(api, WikipediaPlaces(), cache, ownLanguageOnly = true).nearby(london, language = spanish).places.map { it.id }
        assertEquals(wiki.map { it.id }.toSet(), own.filter { it.startsWith("wiki:") }.toSet())
    }

    private fun place(id: String, name: String, position: Coordinates) =
        com.secretworld.auto.domain.Place(id, name, position, 60, setOf(com.secretworld.auto.domain.VoiceLanguage.ENGLISH))

    private fun assertNull(value: Any?) = kotlin.test.assertNull(value)
}
