package com.secretworld.auto.core.data

import com.secretworld.auto.domain.VoiceLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

class WikipediaFameTest {

    private fun page(id: Int, index: Int, title: String, type: String?, what: String? = null) =
        """"$id":{"pageid":$id,"index":$index,"title":"$title","coordinates":[{"lat":43.7,"lon":11.2${type?.let { ""","type":"$it"""" }.orEmpty()}}]${what?.let { ""","description":"$it"""" }.orEmpty()}}"""

    @Test
    fun `por fama, sin ciudades ni eventos, aunque lleguen desordenados`() {
        val body = """{"query":{"pages":{${
            listOf(
                page(9, 4, "Ponte Vecchio", "landmark"),
                page(5, 1, "Florencia", "city"),
                page(7, 2, "Galería Uffizi", "landmark"),
                page(8, 3, "Conspiración de los Pazzi", "landmark"),
                page(3, 5, "Ana María Luisa de Médici", null, "noble italiana"),
            ).joinToString(",")
        }}}}"""
        val (titles, city) = WikipediaPlaces(famous = true).rankedTitles(VoiceLanguage.SPANISH, body)
        assertEquals(listOf("Galería Uffizi", "Ponte Vecchio"), titles)
        assertEquals("Florencia", city)
    }

    @Test
    fun `lo que se visita, por lo que es`() {
        listOf(
            "Torre Eiffel" to "monumento en París, Francia", "British Museum" to "National museum in London, England",
            "Colosseum" to "Ancient Roman amphitheater in Rome", "Colosseo" to "antico anfiteatro romano a Roma",
            "Kinkaku-ji" to "templo budista de Japón", "Castillo de Nijō" to null, "Palacio de Buckingham" to "residencia oficial de los soberanos británicos",
        ).forEach { (title, what) -> assertEquals(Visitable.Verdict.YES, Visitable.of(title, what), title) }
        listOf(
            "Amnistía Internacional" to "organización internacional pro derechos humanos", "BP" to "compañía internacional energética británica",
            "Nintendo" to "empresa japonesa creadora de videojuegos", "Bolsa de Nueva York" to "mayor mercado de valores del mundo",
            "Liceo Louis-le-Grand" to null, "Occupy Wall Street" to "protesta en Nueva York", "Arsenal F.C." to "Association football club in England", "Cámara de los Lores" to "cámara alta del Parlamento del Reino Unido",
        ).forEach { (title, what) -> assertEquals(Visitable.Verdict.NO, Visitable.of(title, what), title) }
        assertEquals(Visitable.Verdict.UNSURE, Visitable.of("Ryōan-ji", null))
        assertEquals(true, Visitable.byText("Ryōan-ji es un templo zen situado en Kioto, Japón."))
        assertEquals(true, Visitable.gone("El palacio de las Tullerías fue un palacio situado en París."))
        assertEquals(true, Visitable.gone("El palacio de Whitehall fue la residencia principal en Londres de los reyes de Inglaterra."))
        assertEquals(false, Visitable.gone("La torre Eiffel es una estructura de hierro que fue levantada en 1889."))
        assertEquals(false, Visitable.gone("Il Colosseo era il più grande anfiteatro romano del mondo."))
        assertEquals(true, Visitable.minor("Venus de Milo", "escultura griega"))
        assertEquals(false, Visitable.minor("Estatua de la Libertad", "escultura en Nueva York"))
    }
}
