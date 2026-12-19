package com.secretworld.auto.domain

/**
 * Un itinerario guardado en el dispositivo: se arma en el hotel y se empieza
 * otro día. Las horas de [proposal] son las de salir ahora; las de cuando se
 * guardó ya no valen.
 */
data class SavedItinerary(val id: String, val savedAt: Long, val proposal: ItineraryProposal)

/**
 * Qué se pide con la ventana de los guardados delante: "el segundo", "empieza el
 * del castillo", "borra el primero". Solo decide; abrir, arrancar o borrar es
 * cosa de quien lo usa.
 */
object ItineraryLibrary {

    enum class Action { OPEN, START, DELETE }

    data class Choice(val index: Int, val action: Action)

    /**
     * El guardado al que se refiere la frase y qué hacer con él, o `null` si no
     * nombra ninguno. Con uno solo, "empiézalo" o "bórralo" bastan.
     */
    fun choose(heard: String, saved: List<SavedItinerary>): Choice? {
        if (saved.isEmpty()) return null
        val action = when {
            ItineraryRequests.removes(heard) -> Action.DELETE
            ItineraryRequests.startsNow(heard) -> Action.START
            else -> Action.OPEN
        }
        val index = (VoiceGrammar.ordinal(heard) ?: ItineraryRequests.numbered(heard))?.takeIf { it in saved.indices }
            ?: byTitle(heard, saved)
            ?: byStop(heard, saved)
            ?: if (saved.size == 1 && action != Action.OPEN) 0 else return null
        return Choice(index, action)
    }

    /**
     * «Muéstrame el tercero», «abre el de Roma»: se pide verlo, no empezarlo.
     * Con la pregunta de los guardados —«¿quieres iniciar alguno?»— nombrar uno a
     * secas es empezarlo; con uno de estos verbos, solo se abre.
     */
    fun wantsToSee(heard: String): Boolean {
        val plain = java.text.Normalizer.normalize(heard.lowercase(), java.text.Normalizer.Form.NFD)
            .filter { it.isLetter() || it.isWhitespace() }
        return plain.split(Regex("\\s+")).any { word -> SEE.any { word.startsWith(it) } || SEE_INSIDE.any { it in word } } ||
            SEE_PHRASES.any { it in " $plain " }
    }

    /** Si la frase habla de itinerarios, no de una parada: «el cuarto itinerario» frente a «el cuarto». */
    fun mentionsItinerary(heard: String): Boolean {
        val plain = java.text.Normalizer.normalize(heard.lowercase(), java.text.Normalizer.Form.NFD)
        return ITINERARY_WORDS.any { it in plain }
    }

    /**
     * «Muéstrame los itinerarios» aunque el reconocedor pegue las palabras:
     * «muestremelos itinerarios», «te redmuéstrame…». En plural, que en singular
     * es pedir uno nuevo.
     */
    fun asksForList(heard: String): Boolean {
        val plain = java.text.Normalizer.normalize(heard.lowercase(), java.text.Normalizer.Form.NFD)
        return LIST_WORDS.any { it in "$plain " } && wantsToSee(heard)
    }

    private val ITINERARY_WORDS = listOf("itinerari", "itinerary", "itineraries")
    private val LIST_WORDS = listOf("itinerarios", "itinerari ", "itineraries")

    // Dentro de otra palabra, solo raíces largas que no se confunden: «redmuéstrame».
    private val SEE_INSIDE = listOf("muestr", "mustr", "ensen", "mostra")

    // «Mústreme»: el reconocedor se come la «e». «Ver» entero: «verde» no es ver.
    private val SEE = listOf("muestr", "mustr", "ensen", "abre", "abrir", "mostra", "apri", "show", "open")
    private val SEE_PHRASES = listOf(" ver ", " mira ", "quiero ver", "fammi vedere", "let me see", "vorrei vedere")

    /** "Roma en voz baja": por cómo se llama, con las mismas reglas que un sitio. */
    private fun byTitle(heard: String, saved: List<SavedItinerary>): Int? {
        val titles = saved.mapIndexedNotNull { index, item ->
            item.proposal.title?.let { title -> item.proposal.stops.firstOrNull()?.copy(id = "$index", name = title) }
        }
        return VoiceGrammar.resolve(heard, titles)?.id?.toInt()
    }

    /** "El del castillo": el primero que pase por un sitio nombrado. */
    private fun byStop(heard: String, saved: List<SavedItinerary>): Int? =
        saved.indexOfFirst { VoiceGrammar.resolve(heard, it.proposal.stops) != null }.takeIf { it >= 0 }
}
