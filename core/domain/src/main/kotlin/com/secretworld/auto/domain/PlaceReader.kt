package com.secretworld.auto.domain

/**
 * Lee las fichas con el modelo de lenguaje y saca lo que las reglas no pueden:
 * el dato curioso de cada lugar y si es para niños pequeños.
 *
 * **Los recorridos no los hace el modelo.** Las paradas, las horas y la ruta son
 * de [Experiences] e [ItineraryDesigner]; esto llega después, si hay modelo, y
 * sin él no falta nada. Las instrucciones se ajustaron con Gemma 4 E2B y fichas
 * de verdad: de una en una y con un ejemplo. Preguntado por varias a la vez
 * señala las que no son, y a un «sí o no» contesta siempre que no.
 */
class PlaceReader(private val model: LanguageModel) {

    /** El dato más curioso de [place], en una frase; `null` si lo que contesta no vale. */
    suspend fun fact(place: Place, language: VoiceLanguage): String? {
        val text = excerpt(place, FACT_CHARS)
        if (text.length < ENOUGH_CHARS) return null
        val example = EXAMPLES.getValue(language)
        val said = ask(
            "$USER${example.order}\n\n${example.name}: ${example.text}$END$MODEL${example.fact}$END" +
                "$USER${place.name.trim()}: $text$END",
        )
        return said.trim().trim('"', '«', '»', '*').takeIf { holds(it, place) }
    }

    /** Si [place] no es para niños pequeños: terror, huesos, sexo. `null` si no lo dice. */
    suspend fun unfitForChildren(place: Place): Boolean? {
        val said = ask("${USER}Place: ${place.name.trim()}\n${excerpt(place, CHILD_CHARS)}\n\n$CHILDREN$END")
        return said.trim().firstOrNull()?.digitToIntOrNull()?.let { it >= UNFIT }
    }

    /** Un modelo pequeño se equivoca de año: si un número no está en la ficha, la frase no vale. */
    private fun holds(fact: String, place: Place): Boolean {
        val source = "${place.name} ${place.summary}"
        return fact.length in FACT_LENGTH && fact.last() in ".!?»\"" && NUMBER.findAll(fact).all { it.value in source }
    }

    private fun excerpt(place: Place, chars: Int): String {
        val text = place.summary.orEmpty().replace(ASIDE, "").replace(SPACES, " ").trim()
        if (text.length <= chars) return text
        val cut = text.take(chars)
        val sentence = cut.lastIndexOf(". ")
        return if (sentence > chars / 2) cut.take(sentence + 1) else cut.substringBeforeLast(' ') + "…"
    }

    /** Todo como prefijo, aunque cambie: leerlo, que en un móvil lento es casi todo, no cuenta en el plazo de contestar. */
    private suspend fun ask(prompt: String): String = model.complete(prompt, MODEL)

    private class Example(val order: String, val name: String, val text: String, val fact: String)

    private companion object {
        const val USER = "<|turn>user\n"
        const val MODEL = "<|turn>model\n"
        const val END = "<turn|>\n"
        /** Con el doble salen los mismos datos y un móvil lento tarda el doble en leerlo. */
        const val FACT_CHARS = 600
        const val CHILD_CHARS = 700
        const val ENOUGH_CHARS = 80
        const val UNFIT = 7
        /** Dos líneas en una tarjeta. */
        val FACT_LENGTH = 25..105
        val ASIDE = Regex("""\([^)]*\)|\[[^\]]*]""")
        val SPACES = Regex("""\s+""")
        val NUMBER = Regex("""\d+""")

        const val CHILDREN = "You plan family trips with children aged 5 to 8. Rate how unsuitable this place is for them, " +
            "from 0 (fine, any child can visit) to 9 (horror, skeletons, torture, sex or prostitution). Answer with one digit."

        val EXAMPLES = mapOf(
            VoiceLanguage.SPANISH to Example(
                "De la ficha de un lugar, cuenta en una sola frase de 12 palabras como mucho el dato más curioso y concreto: una leyenda, una fecha, " +
                    "un truco, un objeto. Nombra el lugar en la frase. Solo lo que dice la ficha. Escribe en español.",
                "Puente de Carlos",
                "El puente de Carlos es el puente más antiguo de Praga y atraviesa el río Moldava de la Ciudad Vieja a la Ciudad Pequeña. Su construcción " +
                    "comenzó en 1357. Mide 516 metros y tiene 16 arcos. Se dice que a la argamasa se le añadieron huevos para hacerla más fuerte. " +
                    "Es uno de los lugares más visitados de la ciudad.",
                "El puente de Carlos lleva huevos en la argamasa, según dicen.",
            ),
            VoiceLanguage.ENGLISH to Example(
                "From the notes about a place, tell in a single sentence of 12 words at most the oddest, most concrete fact: a legend, a date, " +
                    "a trick, an object. Name the place in the sentence. Only what the notes say. Write in English.",
                "Charles Bridge",
                "Charles Bridge is the oldest bridge in Prague and crosses the Vltava from the Old Town to the Lesser Town. Its construction started in " +
                    "1357. It is 516 metres long with 16 arches. Eggs are said to have been added to the mortar to make it stronger. " +
                    "It is one of the most visited places in the city.",
                "Charles Bridge is said to have eggs in its mortar.",
            ),
            VoiceLanguage.ITALIAN to Example(
                "Dalla scheda di un luogo, racconta in una sola frase di 12 parole al massimo il fatto più curioso e concreto: una leggenda, una data, " +
                    "un trucco, un oggetto. Nomina il luogo nella frase. Solo ciò che dice la scheda. Scrivi in italiano.",
                "Ponte Carlo",
                "Il Ponte Carlo è il ponte più antico di Praga e attraversa la Moldava dalla Città Vecchia a Malá Strana. La costruzione iniziò nel 1357. " +
                    "È lungo 516 metri e ha 16 arcate. Si dice che alla malta furono aggiunte uova per renderla più forte. " +
                    "È uno dei luoghi più visitati della città.",
                "Il Ponte Carlo, si dice, ha delle uova nella malta.",
            ),
        )
    }
}
