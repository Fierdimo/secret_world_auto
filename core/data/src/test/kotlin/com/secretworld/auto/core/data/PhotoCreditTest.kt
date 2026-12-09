package com.secretworld.auto.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoCreditTest {

    @Test
    fun `la miniatura de Commons da el fichero y Commons`() {
        val file = WikimediaFile.of("https://upload.wikimedia.org/wikipedia/commons/thumb/d/de/Colosseo_2020.jpg/480px-Colosseo_2020.jpg")
        assertEquals(WikimediaFile("Colosseo_2020.jpg", "commons.wikimedia.org"), file)
    }

    @Test
    fun `la miniatura servida desde thumb, con la marca de origen, tambien`() {
        val file = WikimediaFile.of("https://thumb.wikimedia.org/wikipedia/commons/thumb/1/12/Mithraeum_Circus_Maximus.svg/960px-Mithraeum_Circus_Maximus.svg.png?utm_source=es.wikipedia.org")
        assertEquals(WikimediaFile("Mithraeum_Circus_Maximus.svg", "commons.wikimedia.org"), file)
    }

    @Test
    fun `un nombre con caracteres escapados llega sin escapar`() {
        val file = WikimediaFile.of("https://upload.wikimedia.org/wikipedia/commons/d/dd/Postcard_of_Villa_Mills_%28ca._1900%29.jpg?utm_source=en.wikipedia.org")
        assertEquals(WikimediaFile("Postcard_of_Villa_Mills_(ca._1900).jpg", "commons.wikimedia.org"), file)
    }

    @Test
    fun `el original de Commons tambien`() {
        val file = WikimediaFile.of("https://upload.wikimedia.org/wikipedia/commons/d/de/Colosseo_2020.jpg")
        assertEquals(WikimediaFile("Colosseo_2020.jpg", "commons.wikimedia.org"), file)
    }

    @Test
    fun `una foto subida solo a una Wikipedia se pregunta a esa Wikipedia`() {
        val file = WikimediaFile.of("https://upload.wikimedia.org/wikipedia/it/thumb/a/ab/Foto.jpg/480px-Foto.jpg")
        assertEquals(WikimediaFile("Foto.jpg", "it.wikipedia.org"), file)
    }

    @Test
    fun `la de Wikidata llega por FilePath`() {
        val file = WikimediaFile.of("https://commons.wikimedia.org/wiki/Special:FilePath/Fontana_di_Trevi.jpg?width=480")
        assertEquals(WikimediaFile("Fontana_di_Trevi.jpg", "commons.wikimedia.org"), file)
    }

    @Test
    fun `una imagen de otro sitio no tiene credito que buscar`() {
        assertNull(WikimediaFile.of("https://sworld.co.uk/images/57611.jpg"))
        assertNull(WikimediaFile.of("no es una url"))
    }

    @Test
    fun `el autor llega sin HTML`() {
        val artist = """<a href="//commons.wikimedia.org/wiki/User:Jane" title="User:Jane">Jane&nbsp;Doe</a>"""
        assertEquals("Jane Doe · CC BY-SA 4.0", creditLine(artist, "CC BY-SA 4.0"))
    }

    @Test
    fun `un autor larguisimo se recorta`() {
        val line = creditLine("Fotografía tomada por el equipo de documentación del ayuntamiento en 2019", "CC0")!!
        assertEquals("CC0", line.substringAfterLast(" · "))
        assert(line.substringBefore(" · ").length <= 40)
    }

    @Test
    fun `sin autor queda la licencia, y sin nada nada`() {
        assertEquals("Public domain", creditLine(null, "Public domain"))
        assertNull(creditLine(" ", null))
    }

    @Test
    fun `la web del autor no sale`() {
        assertEquals("Stefan Bauer · CC BY-SA 2.5", creditLine("Stefan Bauer, http://www.ferras.at", "CC BY-SA 2.5"))
        assertEquals("Jane Doe · CC BY 4.0", creditLine("Jane Doe (www.janedoe.com)", "CC BY 4.0"))
    }
}
