package com.secretworld.auto.core.data

import com.secretworld.auto.domain.VoiceLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceMapperTest {

    private fun dto(
        oid: Long = 1,
        name: String = "Colosseum - Secret World ",
        description: String? = "The **Colosseum** stands as a monumental testament to Roman " +
            "engineering. Built under Vespasian in 72 AD, it seated about seventy thousand " +
            "people and hosted spectacles that showed the reach of the empire.",
        historical: String? = null,
        lat: Double? = 41.8902,
        lon: Double? = 12.4922,
        city: String? = "Roma",
    ) = PlaceDto(
        oid = oid,
        name = name,
        description = description,
        historicalDescription = historical,
        imagePath = "https://sworld.co.uk/119/photoAlbum/7614/0.jpeg",
        languageCode = "en",
        address = PlaceAddressDto(lat, lon, city?.let { NamedDto(it) }, NamedDto("Italia")),
    )

    @Test
    fun `mapea un lugar completo`() {
        val place = PlaceMapper.toDomain(dto(), VoiceLanguage.ENGLISH)

        assertNotNull(place)
        assertEquals("1", place.id)
        assertEquals("Rome", place.city)
        assertEquals(41.8902, place.position.latitude)
        assertTrue(place.hasNarrationIn(VoiceLanguage.ENGLISH))
    }

    @Test
    fun `quita el sufijo de marca del nombre`() {
        val place = PlaceMapper.toDomain(dto(), VoiceLanguage.ENGLISH)
        assertEquals("Colosseum", place?.name)
    }

    @Test
    fun `del nombre queda el del sitio`() {
        val names = listOf(
            "Londres: El Díptico de Wilton", "Big Ben: la campana más grande de la torre del reloj", "Fortnum &amp;amp; Mason",
            "Roma| El puente más antiguo", "El Palacio de Buckingham es el corazón de la monarquía británica.", "Caravaggio: La vocación de San Mateo",
            "Caravaggio: El entierro de Cristo", "Crepes : un clásico - Mundo Secreto", "Londres: La Biblioteca",
            "&quot;Lock &amp; Co&quot; es la sombrerería más antigua", "El Palacio Spada y la &quot;Galería&quot;",
        ).mapIndexed { i, name -> dto(oid = i.toLong(), name = name, city = if ("Roma" in name) "Roma" else "Londra") }
        assertEquals(
            listOf(
                "El Díptico de Wilton", "Big Ben", "Fortnum & Mason", "El puente más antiguo", "El Palacio de Buckingham",
                "La vocación de San Mateo", "El entierro de Cristo", "Crepes", "La Biblioteca",
                "Lock & Co", "El Palacio Spada y la \"Galería\"",
            ),
            PlaceMapper.toDomain(names, VoiceLanguage.SPANISH).map { it.name },
        )
    }

    @Test
    fun `un plato tipico no es un sitio, y un aviso de pago no es un texto`() {
        assertNull(PlaceMapper.toDomain(dto().copy(type = 22), VoiceLanguage.SPANISH))
        val paid = dto(description = "este es un contenido de pago", historical = "&lt;p&gt;Una puerta de la muralla, levantada en el siglo III y rehecha muchas veces por los papas que vinieron después.&lt;/p&gt;")
        assertTrue(PlaceMapper.toDomain(paid, VoiceLanguage.SPANISH)!!.summary!!.startsWith("Una puerta"))
    }

    @Test
    fun `un texto guardado como JSON se lee igual, y sin los titulos de dentro`() {
        val json = "{\n  \"title\": \"Big Ben: historia\",\n  \"description\": \"El **Big Ben** es \\\"más\\\" que una campana: es el símbolo de Londres y de su historia desde el siglo XIX.\\n\\n### Historia y orígenes\\nEmpieza en 1834.\"\n}"
        assertEquals(
            "El Big Ben es \"más\" que una campana: es el símbolo de Londres y de su historia desde el siglo XIX. Empieza en 1834.",
            PlaceMapper.narrationTextOf(dto(description = json)),
        )
    }

    @Test
    fun `limpia el marcado del texto narrado`() {
        val place = PlaceMapper.toDomain(dto(), VoiceLanguage.ENGLISH)
        assertNotNull(place?.summary)
        assertTrue("**" !in place.summary!!, "el Markdown no se narra")
        assertTrue(place.summary!!.startsWith("The Colosseum stands"))
    }

    @Test
    fun `descarta un lugar sin coordenadas`() {
        assertNull(PlaceMapper.toDomain(dto(lat = null), VoiceLanguage.ENGLISH))
        assertNull(PlaceMapper.toDomain(dto(lon = null), VoiceLanguage.ENGLISH))
    }

    @Test
    fun `descarta un lugar sin texto`() {
        assertNull(PlaceMapper.toDomain(dto(description = null), VoiceLanguage.ENGLISH))
    }

    @Test
    fun `descarta articulos de marketing, que llegan sin ciudad`() {
        val articulo = dto(
            name = "Secret World vs Wanderlog: Best Trip Planner for Rome 2026",
            city = null,
        )
        assertNull(
            PlaceMapper.toDomain(articulo, VoiceLanguage.ENGLISH),
            "sin ciudad no es un lugar que se pueda narrar a un conductor",
        )
    }

    @Test
    fun `usa la descripcion historica cuando no hay descripcion`() {
        val place = PlaceMapper.toDomain(
            dto(description = null, historical = "A gate in the Aurelian Walls, built in the " +
                "third century and rebuilt many times over the following centuries by popes."),
            VoiceLanguage.ENGLISH,
        )
        assertNotNull(place)
        assertTrue(place.summary!!.startsWith("A gate in the Aurelian Walls"))
    }

    @Test
    fun `compone la url de la foto desde place_media, no desde image_path`() {
        val conMedia = dto().copy(
            media = listOf(
                PlaceMediaDto(MediaDto(filePath = "7/302719/originals/", fileName = "0", fileExtension = "jpg")),
            ),
        )

        assertEquals(
            "https://sworld.co.uk/img/img/7/302719///previews/0.jpg",
            PlaceMapper.imageUrlOf(conMedia),
            "cuando el fichero se llama 0, la imagen vive bajo previews/",
        )
    }

    @Test
    fun `sin place_media no hay foto`() {
        assertNull(PlaceMapper.imageUrlOf(dto()))
    }

    @Test
    fun `estima la duracion a partir de la longitud del texto`() {
        val place = PlaceMapper.toDomain(dto(), VoiceLanguage.ENGLISH)
        assertNotNull(place)
        assertTrue(place.narrationSeconds in 20..180)
    }
}
