package com.secretworld.auto.domain

import kotlin.test.Test
import kotlin.test.fail

/**
 * Cada orden dicha **como la dice la gente**, no como la escribimos nosotros.
 *
 * Sin modelo de lenguaje en el coche (Pleos retiró el suyo y el propio pesa
 * demasiado), lo que la gramática no entiende se queda en «no te entendí». Esta
 * es la lista de las maneras corrientes de pedir cada cosa en los tres idiomas
 * de la app: la de [VoiceCoverageTest] comprueba que cada orden exista en cada
 * idioma; esta, que se entiendan sus variantes habituales.
 *
 * Cuando falla, enseña todas las frases que fallan de una vez.
 */
class VoiceParaphraseTest {

    private val castle = place("castle", "Castillo San Felipe de Barajas")
    private val tower = place("tower", "Torre del Reloj")
    private val catalogue = listOf(castle, tower)

    private val en = VoiceLanguage.ENGLISH
    private val es = VoiceLanguage.SPANISH
    private val it = VoiceLanguage.ITALIAN

    private val failures = mutableListOf<String>()

    private fun expect(language: VoiceLanguage, phrases: List<String>, focus: Place? = null, what: String, ok: (VoiceCommand) -> Boolean) {
        phrases.forEach { phrase ->
            val command = VoiceGrammar.parse(phrase, catalogue, focus, emptyList(), language)
            if (!ok(command)) failures += "[${language.code}] $what «$phrase» → $command"
        }
    }

    @Test
    fun `las maneras corrientes de pedir cada cosa`() {
        // Callar.
        val stop: (VoiceCommand) -> Boolean = { it == VoiceCommand.Stop }
        expect(en, listOf("stop talking", "that's enough", "pause", "quiet please", "hush", "stop it", "please stop"), what = "callar", ok = stop)
        expect(es, listOf("calla", "silencio por favor", "ya basta", "pausa", "para de hablar", "deja de hablar", "cállate ya", "pausa la historia"), what = "callar", ok = stop)
        expect(it, listOf("smetti di parlare", "silenzio per favore", "pausa", "basta così", "zitto", "fermati", "stop per favore"), what = "callar", ok = stop)

        // Saltar.
        val skip: (VoiceCommand) -> Boolean = { it == VoiceCommand.Skip }
        expect(en, listOf("skip this one", "next", "move on", "not interested", "skip it", "pass"), what = "saltar", ok = skip)
        expect(es, listOf("el siguiente", "pasa al siguiente", "no me interesa", "salta este", "sáltate este", "otro sitio"), what = "saltar", ok = skip)
        expect(it, listOf("il prossimo", "passa al prossimo", "salta questo", "non mi interessa", "saltalo", "un altro posto"), what = "saltar", ok = skip)

        // Qué hay cerca.
        val nearby: (VoiceCommand) -> Boolean = { it == VoiceCommand.WhatIsNearby }
        expect(en, listOf("what's around", "anything interesting nearby", "what can I see here", "what's interesting around here", "what is there to see", "places to visit near me"), what = "cerca", ok = nearby)
        expect(es, listOf("qué hay para ver", "qué puedo ver aquí", "qué hay de interesante", "lugares cercanos", "sitios cerca", "qué se puede visitar por aquí"), what = "cerca", ok = nearby)
        expect(it, listOf("cosa c'è da vedere", "cosa posso vedere qui", "posti vicini", "cosa c'è di interessante", "cosa si può visitare qui", "luoghi da vedere qui intorno"), what = "cerca", ok = nearby)

        // Más de lo que suena.
        val more: (VoiceCommand) -> Boolean = { it == VoiceCommand.TellMeMore }
        expect(en, listOf("tell me more", "more details", "keep talking", "what else", "and then"), focus = castle, what = "más", ok = more)
        expect(es, listOf("cuéntame más", "más detalles", "sigue contando", "y qué más", "qué más"), focus = castle, what = "más", ok = more)
        expect(it, listOf("dimmi di più", "più dettagli", "continua a raccontare", "e poi", "cos'altro"), focus = castle, what = "más", ok = more)

        // Llevar al sitio de que se habla.
        val there: (VoiceCommand) -> Boolean = { it is VoiceCommand.TakeMeThere && it.place == castle }
        expect(en, listOf("let's go there", "take me there", "how do I get there", "navigate there", "let's go", "drive there", "I want to go there"), focus = castle, what = "llevar", ok = there)
        expect(es, listOf("vamos", "llévame allí", "cómo llego allí", "quiero ir", "vamos para allá", "quiero ir ahí", "llévame"), focus = castle, what = "llevar", ok = there)
        expect(it, listOf("andiamo", "portami lì", "come ci arrivo", "voglio andarci", "andiamoci", "portamici", "portami"), focus = castle, what = "llevar", ok = there)

        // Contar un sitio nombrado.
        val tell: (VoiceCommand) -> Boolean = { it is VoiceCommand.TellMeAbout && it.place == castle }
        expect(en, listOf("tell me about the castle", "what's the story of the castle", "I want to know about the castle", "what can you tell me about the castle", "talk about the castle"), what = "contar", ok = tell)
        expect(es, listOf("háblame del castillo", "qué historia tiene el castillo", "quiero saber del castillo", "cuál es la historia del castillo", "qué me cuentas del castillo"), what = "contar", ok = tell)
        expect(it, listOf("raccontami del castello", "qual è la storia del castello", "voglio sapere del castello", "parlami del castello", "cosa mi racconti del castello"), what = "contar", ok = tell)

        // Buscar.
        fun find(category: String): (VoiceCommand) -> Boolean = { it is VoiceCommand.FindPlaces && it.query.contains(category, ignoreCase = true) }
        expect(en, listOf("I'm hungry", "find a restaurant", "where can I eat", "somewhere to eat"), what = "comer", ok = find("restaurant"))
        expect(en, listOf("I need gas", "I need fuel", "where can I fill up", "low on fuel"), what = "gasolina", ok = find("petrol"))
        expect(en, listOf("I need to park", "where can I park", "find parking"), what = "aparcar", ok = find("parking"))
        expect(en, listOf("I need cash", "I need an ATM", "where can I get money"), what = "cajero", ok = find("cash"))
        expect(en, listOf("I need a coffee", "where can I get a coffee"), what = "café", ok = find("caf"))
        expect(es, listOf("tengo hambre", "dónde puedo comer", "busca un restaurante", "algo de comer"), what = "comer", ok = find("restaurante"))
        expect(es, listOf("necesito gasolina", "dónde echo gasolina", "me queda poca gasolina", "hay que tanquear"), what = "gasolina", ok = find("gasolinera"))
        expect(es, listOf("dónde puedo parquear", "necesito parqueadero", "dónde aparco"), what = "aparcar", ok = find("parqueadero"))
        expect(es, listOf("necesito plata", "necesito sacar dinero", "dónde hay un cajero"), what = "cajero", ok = find("cajero"))
        expect(es, listOf("quiero un café", "dónde tomo un café"), what = "café", ok = find("café"))
        expect(it, listOf("ho fame", "dove posso mangiare", "cerca un ristorante", "qualcosa da mangiare"), what = "comer", ok = find("ristorante"))
        expect(it, listOf("devo fare benzina", "ho bisogno di benzina", "sono in riserva", "dove faccio rifornimento"), what = "gasolina", ok = find("benzina"))
        expect(it, listOf("dove posso parcheggiare", "cerco parcheggio", "mi serve un parcheggio"), what = "aparcar", ok = find("parcheggio"))
        expect(it, listOf("devo prelevare", "mi servono contanti", "dove c'è un bancomat"), what = "cajero", ok = find("bancomat"))
        expect(it, listOf("voglio un caffè", "dove prendo un caffè"), what = "café", ok = find("caff"))

        // Terminar la ruta.
        val end: (VoiceCommand) -> Boolean = { it == VoiceCommand.EndRoute }
        expect(en, listOf("cancel navigation", "stop the navigation", "end the route", "quit navigation", "stop guiding me"), what = "terminar", ok = end)
        expect(es, listOf("cancela la ruta", "termina la navegación", "quita la ruta", "deja de guiarme", "ya no quiero ir"), what = "terminar", ok = end)
        expect(it, listOf("annulla il percorso", "ferma la navigazione", "togli il percorso", "smetti di guidarmi", "non voglio più andare"), what = "terminar", ok = end)

        // Sí y no.
        val yes: (VoiceCommand) -> Boolean = { it == VoiceCommand.Yes }
        val no: (VoiceCommand) -> Boolean = { it == VoiceCommand.No }
        expect(en, listOf("yes please", "sure thing", "go ahead", "of course", "yep", "alright"), what = "sí", ok = yes)
        expect(es, listOf("sí claro", "por supuesto", "venga", "sí por favor", "listo", "hágale"), what = "sí", ok = yes)
        expect(it, listOf("sì", "certamente", "ok vai", "sì certo", "va benissimo", "d'accordo"), what = "sí", ok = yes)
        expect(en, listOf("no thanks", "not really", "no way", "never mind"), what = "no", ok = no)
        expect(es, listOf("no gracias", "mejor no", "para nada", "olvídalo"), what = "no", ok = no)
        expect(it, listOf("no grazie", "meglio di no", "per niente", "lascia perdere"), what = "no", ok = no)

        // Cambiar el idioma.
        fun speaks(language: VoiceLanguage): (VoiceCommand) -> Boolean = { it == VoiceCommand.SwitchLanguage(language) }
        expect(en, listOf("switch to Spanish", "can you speak Italian", "in Spanish please"), what = "idioma", ok = { it is VoiceCommand.SwitchLanguage })
        expect(es, listOf("cambia a italiano", "en inglés por favor", "puedes hablar en inglés"), what = "idioma", ok = { it is VoiceCommand.SwitchLanguage })
        expect(it, listOf("parla in inglese", "passa allo spagnolo", "puoi parlare spagnolo"), what = "idioma", ok = speaks(VoiceLanguage.SPANISH).let { spanish -> { c -> spanish(c) || c == VoiceCommand.SwitchLanguage(VoiceLanguage.ENGLISH) } })

        // Pedir un itinerario.
        val plan: (VoiceCommand) -> Boolean = { it is VoiceCommand.PlanItinerary }
        expect(en, listOf("plan a trip", "make me an itinerary", "plan my day", "organise a tour", "suggest a route to visit", "what should I visit"), what = "itinerario", ok = plan)
        expect(es, listOf("arma un recorrido", "planea un paseo", "hazme un itinerario", "organiza un tour", "qué me recomiendas visitar", "sugiéreme una ruta"), what = "itinerario", ok = plan)
        expect(it, listOf("organizza un giro", "fammi un itinerario", "pianifica una gita", "cosa mi consigli di visitare", "suggeriscimi un percorso turistico"), what = "itinerario", ok = plan)

        if (failures.isNotEmpty()) fail("${failures.size} frases sin entender:\n" + failures.joinToString("\n"))
    }

    /** Lo añadido no puede cambiar lo que ya se entendía bien. */
    @Test
    fun `las palabras nuevas no se comen otras ordenes`() {
        fun parse(language: VoiceLanguage, phrase: String, focus: Place? = null) = VoiceGrammar.parse(phrase, catalogue, focus, emptyList(), language)
        fun check(label: String, ok: Boolean) { if (!ok) failures += label }

        check("ir a un sitio nombrado", parse(es, "vamos al castillo").let { it is VoiceCommand.TakeMeThere && it.place == castle })
        check("buscar con verbo de ir", parse(es, "quiero ir a un restaurante").let { it is VoiceCommand.FindPlaces && it.query.contains("restaurante") })
        check("otro restaurante es buscar", parse(it, "un altro ristorante") is VoiceCommand.FindPlaces)
        check("ver un sitio nombrado", parse(en, "I want to see the castle").let { it is VoiceCommand.TellMeAbout || it is VoiceCommand.ChooseAction })
        check("una calle no es callar", parse(es, "llévame a la calle 30") is VoiceCommand.NavigateToNamed)
        check("una reserva natural no es gasolina", parse(it, "portami alla riserva naturale") !is VoiceCommand.FindPlaces)
        check("recomendar un restaurante no es un itinerario", parse(es, "qué restaurante me recomiendas") !is VoiceCommand.PlanItinerary)
        check("no a secas sigue siendo no", parse(es, "no") == VoiceCommand.No)
        check("sí a secas sigue siendo sí", parse(it, "sì") == VoiceCommand.Yes)
        check("cuéntame más sigue siendo más", parse(es, "cuéntame más", castle) == VoiceCommand.TellMeMore)
        check("pasar por un sitio no es saltar", parse(en, "pass by the castle") != VoiceCommand.Skip)
        // En un itinerario, la parada siguiente lleva "stop" o "fermata": no es callar.
        listOf(en to "next stop", en to "go to the next stop", en to "skip this stop", es to "siguiente parada",
            es to "la próxima parada", it to "prossima fermata", it to "la prossima tappa", it to "vai alla prossima fermata",
        ).forEach { (language, phrase) -> check("«$phrase» es pasar a la siguiente", parse(language, phrase) == VoiceCommand.Skip) }
        check("hablar de esta parada no es saltarla", parse(en, "tell me about this stop", castle) != VoiceCommand.Skip)
        check("callar sigue siendo callar", parse(en, "stop") == VoiceCommand.Stop && parse(it, "fermati") == VoiceCommand.Stop)

        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    private fun place(id: String, name: String) =
        Place(id = id, name = name, position = Coordinates(10.42, -75.54), narrationSeconds = 60, languages = setOf(VoiceLanguage.SPANISH))
}
