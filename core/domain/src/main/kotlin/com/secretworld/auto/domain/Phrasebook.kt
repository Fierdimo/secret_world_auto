package com.secretworld.auto.domain

/**
 * Lo que el asistente **dice** cuando la gramática entiende la orden.
 *
 * Es la capa rápida: el modelo de lenguaje sabe redactar, pero cuesta un segundo
 * por frase; para las órdenes que la gramática resuelve al instante la respuesta
 * también tiene que ser instantánea. Lo que la hace natural no es el modelo,
 * es el **contexto**: nombrar lo que se acaba de enumerar, el lugar del que se
 * habla, lo que viene después. Y no repetirse: varias formas de decir lo mismo,
 * elegidas por turno.
 *
 * Inglés, español e italiano. Cada idioma es otra tabla, no otra lógica: cada
 * función elige con [VoiceLanguage.say], que exige los tres.
 */
object Phrasebook {

    /** Lo que hace falta saber para contestar con sentido. */
    data class Context(
        val here: Coordinates,
        /** Lo cercano, en orden de la cola. */
        val around: List<Place>,
        val memory: ConversationMemory,
        val language: VoiceLanguage = VoiceLanguage.ENGLISH,
        /** Si se habla desde el coche. Solo en el móvil no se empiezan recorridos: no se ofrece. */
        val driving: Boolean = true,
    ) {
        val turn: Int get() = memory.exchanges

        fun <T> say(en: T, es: T, it: T): T = language.say(en, es, it)
    }

    /** Un lugar con su distancia dicha, para enumerar. */
    fun named(place: Place, from: Coordinates, language: VoiceLanguage = VoiceLanguage.ENGLISH): String =
        "${shortName(place)}, ${spokenDistance(from.distanceTo(place.position), language)}"

    fun nothingNearby(c: Context): String = pick(
        c,
        c.say(
            en = listOf(
                "I don't have anything worth a stop around here yet.",
                "Nothing on my list around here. I'll tell you when something comes up.",
            ),
            es = listOf(
                "Por aquí no tengo nada que merezca una parada, de momento.",
                "No tengo nada en la lista por aquí. Te aviso cuando aparezca algo.",
            ),
            it = listOf(
                "Per ora qui intorno non ho niente che valga una sosta.",
                "Qui vicino non ho niente in lista. Ti avviso quando compare qualcosa.",
            ),
        ),
    )

    /** Enumera y pregunta: lo que hace que "el segundo" signifique algo después. */
    fun nearby(c: Context, listed: List<Place>, total: Int = listed.size): String {
        val list = joined(c, listed.map { named(it, c.here, c.language) })
        // Hay más de los que se dicen: cuántos, y que se pueden oír los siguientes.
        if (total > listed.size) {
            return c.say(
                en = "There are $total places near you. The closest: $list. Want to hear about one, or shall I tell you more?",
                es = "Tienes $total sitios cerca. Los más cercanos: $list. ¿Te cuento alguno, o te digo más?",
                it = "Ci sono $total posti vicino a te. I più vicini: $list. Te ne racconto uno, o te ne dico altri?",
            )
        }
        val opening = pick(
            c,
            c.say(
                en = listOf("Around you: ", "Nearby there's ", "Close to you: "),
                es = listOf("A tu alrededor: ", "Cerca tienes ", "Por aquí hay "),
                it = listOf("Intorno a te: ", "Qui vicino c'è ", "Vicino a te: "),
            ),
        )
        val ask = pick(
            c,
            c.say(
                en = listOf("Which one?", "Want to hear about any of them?", "Which one do you fancy?"),
                es = listOf("¿Cuál?", "¿Te cuento alguno?", "¿Cuál te interesa?"),
                it = listOf("Quale?", "Vuoi che te ne racconti uno?", "Quale ti interessa?"),
            ),
        )
        return "$opening$list. $ask"
    }

    /** Los siguientes de alrededor, tras «dime más». [left], los que aún quedan después de estos. */
    fun nearbyMore(c: Context, listed: List<Place>, left: Int): String {
        if (listed.isEmpty()) return c.say(
            en = "That's all there is nearby. Want to hear about one of them?",
            es = "No hay más cerca. ¿Te cuento alguno de los que te dije?",
            it = "Qui vicino non c'è altro. Te ne racconto uno di quelli?",
        )
        val list = joined(c, listed.map { named(it, c.here, c.language) })
        return if (left > 0) c.say(
            en = "Next: $list. Want to hear about one, or more?",
            es = "Después: $list. ¿Te cuento alguno, o te digo más?",
            it = "Poi: $list. Te ne racconto uno, o altri?",
        ) else c.say(
            en = "And last: $list. Want to hear about one?",
            es = "Y por último: $list. ¿Te cuento alguno?",
            it = "E per ultimi: $list. Te ne racconto uno?",
        )
    }

    /** Cuando la historia no está preparada: se avisa, que la espera con aviso no es espera. */
    fun preparing(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf(
                    "One moment, let me find what I know about $name.",
                    "Give me a second and I'll tell you about $name.",
                    "Coming right up: $name. Just preparing it.",
                ),
                es = listOf(
                    "Un momento, busco lo que sé de $name.",
                    "Dame un segundo y te cuento $name.",
                    "Ahora te cuento $name; lo estoy preparando.",
                ),
                it = listOf(
                    "Un momento, cerco quello che so su $name.",
                    "Dammi un secondo e ti racconto $name.",
                    "Arriva subito: $name. Lo sto preparando.",
                ),
            ),
        )
    }

    fun playing(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf("Here's $name.", "$name, coming up.", "Sure — $name."),
                es = listOf("Aquí va: $name.", "$name, ahí voy.", "Claro. $name."),
                it = listOf("Ecco $name.", "$name, arriva.", "Certo. $name."),
            ),
        )
    }

    fun noMore(c: Context): String {
        val focus = c.memory.focus ?: return c.say(
            en = "Nothing is playing right now. Ask me what's nearby.",
            es = "Ahora no suena nada. Pregúntame qué hay cerca.",
            it = "Adesso non c'è niente in riproduzione. Chiedimi cosa c'è qui vicino.",
        )
        val name = shortName(focus)
        return pick(
            c,
            c.say(
                en = listOf(
                    "That's all I have on $name for now.",
                    "I've told you what I know about $name. Want to hear what else is around?",
                ),
                es = listOf(
                    "Eso es todo lo que tengo de $name por ahora.",
                    "Ya te conté lo que sé de $name. ¿Quieres saber qué más hay cerca?",
                ),
                it = listOf(
                    "Per ora è tutto quello che ho su $name.",
                    "Ti ho detto quello che so su $name. Vuoi sapere cos'altro c'è qui intorno?",
                ),
            ),
        )
    }

    // ---- búsqueda de sitios

    fun searching(c: Context, query: String): String = pick(c, searchingVariants(c, query))

    /**
     * Todas las formas de decir que se busca [query]. Se preparan de antemano
     * para las búsquedas habituales: sintetizar una frase nueva tardaba más de
     * dos segundos en un móvil lento, y así suena la que toque al instante.
     */
    fun searchingVariants(c: Context, query: String): List<String> = c.say(
        en = listOf("Sure, let me look for $query nearby.", "Okay, let me see what's around for $query.", "One moment, I'm checking $query near you."),
        es = listOf("Vale, busco $query por aquí cerca.", "Muy bien, a ver qué hay de $query cerca.", "Un momento, miro $query cerca de ti."),
        it = listOf("Va bene, cerco $query qui vicino.", "D'accordo, vediamo cosa c'è di $query qui intorno.", "Un momento, controllo $query vicino a te."),
    )

    fun lookingFor(c: Context, name: String): String = c.say(
        en = "Looking for $name.",
        es = "Busco $name.",
        it = "Cerco $name.",
    )

    /** No está el sitio pedido, pero hay parecidos: se dice, y se ofrecen. */
    fun closestTo(c: Context, name: String, results: List<Place>): String {
        val options = joined(c, results.map(::shortName))
        return c.say(
            en = "I can't find $name exactly. The closest: $options. Any of these?",
            es = "No encuentro $name exactamente. Lo más parecido: $options. ¿Alguno de estos?",
            it = "Non trovo esattamente $name. I più simili: $options. Uno di questi?",
        )
    }

    fun namedNotFound(c: Context, name: String): String = c.say(
        en = "I can't find $name around here. Try saying it another way, or the neighbourhood.",
        es = "No encuentro $name por aquí. Prueba a decirlo de otra forma, o el barrio.",
        it = "Non trovo $name qui intorno. Prova a dirlo in un altro modo, o il quartiere.",
    )

    /** ¿Es este el sitio pedido? Ver [NameMatcher]. */
    fun sameName(asked: String, found: String): Boolean = NameMatcher.matches(asked, found)

    /** Se dice nada más pedirlo, para que no haya un silencio de varios segundos mientras se busca. */
    fun searchingIn(c: Context, query: String, area: String): String = pick(
        c,
        c.say(
            en = listOf("Sure, let me look for $query in $area. One moment.", "Okay, I'm checking what $query there are in $area."),
            es = listOf("Vale, busco $query en $area. Dame un momento.", "Muy bien, miro qué $query hay en $area."),
            it = listOf("Va bene, cerco $query a $area. Un attimo.", "D'accordo, guardo che $query ci sono a $area."),
        ),
    )

    fun areaNotFound(c: Context, area: String): String = c.say(
        en = "I can't find $area around here.",
        es = "No encuentro $area por aquí.",
        it = "Non trovo $area qui intorno.",
    )

    /** Cómo se dice "el centro" cuando se contesta. */
    fun cityCentre(c: Context): String = c.say(en = "the city centre", es = "el centro", it = "centro")

    /** Sin red y sin nada guardado de lo que se pide. */
    fun offline(c: Context): String = c.say(
        en = "There's no connection right now, and I have nothing saved for that here.",
        es = "Ahora mismo no hay conexión, y de eso no tengo nada guardado aquí.",
        it = "Adesso non c'è connessione, e di questo non ho niente di salvato qui.",
    )

    fun nothingFound(c: Context, query: String, area: String? = null): String = if (area != null) c.say(
        en = "I've looked in $area and I can't find $query there, not even close by. Want me to look for something else?",
        es = "He mirado en $area y no encuentro $query, ni siquiera cerca. ¿Busco otra cosa?",
        it = "Ho guardato a $area e non trovo $query, neanche lì vicino. Cerco qualcos'altro?",
    ) else c.say(
        en = "I can't find $query around here. Want me to look for something else?",
        es = "No encuentro $query por aquí cerca. ¿Busco otra cosa?",
        it = "Non trovo $query qui vicino. Cerco qualcos'altro?",
    )

    /**
     * Los resultados, como los daría alguien que va en el coche.
     *
     * Cerca: cuántos hay, y de cada uno el nombre y cuánto se tarda
     * **conduciendo**, que es lo que importa al volante.
     * En otra zona ([area]): cuántos hay allí y, como la distancia al coche no
     * dice nada, lo que se sabe de cada uno, empezando por los más conocidos.
     * [beside]: en la zona no había, y estos son de justo al lado.
     * Termina ofreciendo llevar, y deja la lista en memoria para "el segundo".
     */
    fun found(c: Context, query: String, results: List<Place>, area: String? = null, total: Int = results.size, beside: String? = null): String {
        val elsewhere = area != null || beside != null
        val items = results.map { place ->
            if (elsewhere) {
                listOfNotNull(shortName(place), PlaceFacts.spoken(place, c.language)).joinToString(", ")
            } else {
                val minutes = drivingMinutes(c.here.distanceTo(place.position))
                val what = place.kind?.takeIf { !place.name.contains(it, ignoreCase = true) }?.let { ", $it" }.orEmpty()
                "${shortName(place)}$what, " + c.say(
                    en = if (minutes <= 1) "a minute away" else "$minutes minutes away",
                    es = if (minutes <= 1) "a un minuto" else "a $minutes minutos",
                    it = if (minutes <= 1) "a un minuto" else "a $minutes minuti",
                )
            }
        }
        val count = when {
            beside != null -> c.say(
                en = "Inside $beside itself I didn't find any, but right next to it there are a few.",
                es = "Dentro de $beside no he encontrado, pero justo al lado hay algunos.",
                it = "Proprio a $beside non ne ho trovati, ma qui accanto ce ne sono alcuni.",
            )
            area != null -> when (total) {
                1 -> c.say(en = "In $area I found just one option.", es = "En $area he encontrado una sola opción.", it = "A $area ho trovato una sola opzione.")
                else -> c.say(en = "In $area I found $total options.", es = "En $area he encontrado $total opciones.", it = "A $area ho trovato $total opzioni.")
            }
            else -> when (total) {
                1 -> c.say(en = "There's one nearby.", es = "Hay uno cerca.", it = "Ce n'è uno qui vicino.")
                else -> c.say(en = "I found $total nearby.", es = "He encontrado $total cerca.", it = "Ne ho trovati $total qui vicino.")
            }
        }
        // Se dice por qué van esos primero, si se sabe algo de ellos; si no, que son solo algunos.
        val lead = when {
            results.size == 1 -> ""
            elsewhere && results.any { PlaceFacts.spoken(it, c.language) != null } ->
                c.say(en = "I'll start with the best known: ", es = "Te cuento primero los más conocidos: ", it = "Ti dico prima i più noti: ")
            elsewhere -> c.say(en = "Some of them: ", es = "Algunos son ", it = "Alcuni sono ")
            else -> c.say(en = "The closest: ", es = "Los más cercanos son ", it = "I più vicini sono ")
        }
        val ask = pick(
            c,
            c.say(
                en = listOf("Want me to take you to one?", "Which one shall we go to?"),
                es = listOf("¿Te llevo a alguno?", "¿A cuál vamos?"),
                it = listOf("Ti porto in uno di questi?", "Dove andiamo?"),
            ),
        )
        return "$count $lead${joined(c, items)}. $ask"
    }

    /**
     * Se nombró un lugar sin decir qué hacer: llevar o contar, que elija.
     * Corta a propósito: cada palabra es tiempo de síntesis, y en un móvil
     * lento la versión con distancia tardaba segundos en empezar a sonar.
     */
    fun chooseAction(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf("$name: shall I take you, or tell you about it?", "$name. Go there, or hear its story?"),
                es = listOf("$name: ¿te llevo o te la cuento?", "$name. ¿Vamos, o te cuento su historia?"),
                it = listOf("$name: ti ci porto o te la racconto?", "$name. Ci andiamo, o te la racconto?"),
            ),
        )
    }

    /**
     * El nombre encaja con varios: cuál. Se numeran, porque con nombres largos
     * nadie recuerda cuál era cuál, y así "la segunda" contesta.
     */
    fun whichOne(c: Context, places: List<Place>): String {
        val ordinals = c.say(
            en = listOf("the first", "the second", "the third"),
            es = listOf("el primero", "el segundo", "el tercero"),
            it = listOf("il primo", "il secondo", "il terzo"),
        )
        val options = places.take(ordinals.size).mapIndexed { i, place -> "${ordinals[i]}, ${shortName(place)}" }.joinToString("; ")
        val count = places.size.coerceAtMost(ordinals.size)
        return c.say(
            en = "I have $count: $options. Which one?",
            es = "Tengo $count: $options. ¿Cuál?",
            it = "Ne ho ${if (count == 2) "due" else "tre"}: $options. Quale?",
        )
    }

    /** Un sitio sin historia pero con dirección: se ofrece llevar. */
    fun offerRoute(c: Context, place: Place): String {
        val minutes = drivingMinutes(c.here.distanceTo(place.position))
        val name = shortName(place)
        val where = place.address?.let { c.say(en = ", at $it", es = ", en $it", it = ", in $it") }.orEmpty()
        return c.say(
            en = "$name is about $minutes minutes away by car$where. Shall I take you?",
            es = "$name está a unos $minutes minutos en coche$where. ¿Te llevo?",
            it = "$name è a circa $minutes minuti in macchina$where. Ti ci porto?",
        )
    }

    /**
     * Minutos conduciendo por ciudad a partir de la distancia en línea recta:
     * la ruta real es más larga y se va más despacio de lo que parece. Es una
     * estimación para elegir; el tiempo de verdad lo da la ruta.
     */
    fun drivingMinutes(meters: Double): Int = (meters * CITY_DETOUR / CITY_METERS_PER_MINUTE).toInt().coerceAtLeast(1)

    private const val CITY_DETOUR = 1.4
    /** Unos 22 km/h de media en ciudad, semáforos incluidos. */
    private const val CITY_METERS_PER_MINUTE = 370.0

    // ---- navegación

    fun routingTo(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf(
                    "Sure, taking you to $name. One moment.",
                    "Happy to. Finding the route to $name.",
                    "Okay, off to $name. Give me a second.",
                ),
                es = listOf(
                    "Claro, te llevo a $name. Un momento.",
                    "Con gusto. Buscando la ruta a $name.",
                    "Vale, vamos a $name. Dame un segundo.",
                ),
                it = listOf(
                    "Certo, ti porto a $name. Un momento.",
                    "Volentieri. Cerco il percorso per $name.",
                    "Va bene, andiamo a $name. Dammi un secondo.",
                ),
            ),
        )
    }

    fun noRoute(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf(
                    "I couldn't find a road route to $name from here.",
                    "No route to $name right now — I may be missing a connection.",
                ),
                es = listOf(
                    "No encuentro una ruta por carretera hasta $name desde aquí.",
                    "Ahora mismo no tengo ruta hasta $name.",
                ),
                it = listOf(
                    "Non trovo un percorso stradale per $name da qui.",
                    "In questo momento non ho un percorso per $name.",
                ),
            ),
        )
    }

    fun noDestination(c: Context): String = c.say(
        en = "Where to? Say a place, or ask what's nearby.",
        es = "¿A dónde? Dime un lugar, o pregúntame qué hay cerca.",
        it = "Dove andiamo? Dimmi un luogo, oppure chiedimi cosa c'è qui vicino.",
    )

    /** Se dice ya en el idioma nuevo, al volver a abrirse la app en él. */
    fun nowSpeaking(language: VoiceLanguage): String =
        language.say(en = "I'm speaking English now.", es = "Ahora hablo español.", it = "Ora parlo italiano.")

    fun routeEnded(c: Context): String = c.say(en = "Route ended.", es = "Ruta terminada.", it = "Percorso terminato.")

    /** El navegador del coche no pudo calcular la ruta: lejos, fuera de su mapa o sin servicio. */
    fun navigatorCannotRoute(c: Context, place: Place): String {
        val name = shortName(place)
        return c.say(
            en = "The car's navigation couldn't find a route to $name.",
            es = "La navegación del coche no encontró una ruta hasta $name.",
            it = "La navigazione dell'auto non ha trovato un percorso per $name.",
        )
    }

    /** No hay historia en este idioma, pero se puede traducir: se pregunta, que tarda. */
    fun offerTranslation(c: Context, place: Place): String {
        val name = shortName(place)
        return c.say(
            en = "I don't have the story of $name in English. Shall I translate it for you? It'll take a moment.",
            es = "No tengo la historia de $name en español. ¿Quieres que te la traduzca? Tardaré un momento.",
            it = "Non ho la storia di $name in italiano. Vuoi che te la traduca? Ci vorrà un momento.",
        )
    }

    /** Traduciendo: que se sepa por qué no suena todavía. */
    fun translating(c: Context, place: Place): String {
        val name = shortName(place)
        return c.say(
            en = "Translating $name, one moment.",
            es = "Traduciendo $name, un momento.",
            it = "Sto traducendo $name, un momento.",
        )
    }

    /** No hay historia en este idioma, ni forma de traducirla aquí. */
    fun noStoryInLanguage(c: Context, place: Place): String {
        val name = shortName(place)
        return c.say(
            en = "I don't have the story of $name in English. I can take you there.",
            es = "No tengo la historia de $name en español. Puedo llevarte.",
            it = "Non ho la storia di $name in italiano. Posso portartici.",
        )
    }

    fun noStory(c: Context, place: Place): String {
        val name = shortName(place)
        return pick(
            c,
            c.say(
                en = listOf(
                    "$name is on the map, but I don't have a story for it yet. I can take you there.",
                    "I know where $name is, not its story. Want directions?",
                ),
                es = listOf(
                    "$name está en el mapa, pero todavía no tengo su historia. Puedo llevarte.",
                    "Sé dónde está $name, no su historia. ¿Quieres que te lleve?",
                ),
                it = listOf(
                    "$name è sulla mappa, ma non ho ancora la sua storia. Posso portartici.",
                    "So dov'è $name, non la sua storia. Vuoi che ti ci porti?",
                ),
            ),
        )
    }

    /** "6 minutes", "about an hour", "1 hour 20". */
    fun spokenDuration(seconds: Double, language: VoiceLanguage = VoiceLanguage.ENGLISH): String {
        val minutes = (seconds / 60).toInt().coerceAtLeast(1)
        val hours = minutes / 60
        val rest = minutes % 60
        return when (language) {
            VoiceLanguage.SPANISH -> when {
                minutes < 60 -> "$minutes ${if (minutes == 1) "minuto" else "minutos"}"
                rest < 5 -> "$hours ${if (hours == 1) "hora" else "horas"}"
                else -> "$hours ${if (hours == 1) "hora" else "horas"} y $rest"
            }
            VoiceLanguage.ITALIAN -> when {
                minutes < 60 -> "$minutes ${if (minutes == 1) "minuto" else "minuti"}"
                rest < 5 -> if (hours == 1) "un'ora" else "$hours ore"
                else -> "${if (hours == 1) "un'ora" else "$hours ore"} e $rest"
            }
            VoiceLanguage.ENGLISH -> when {
                minutes < 60 -> "$minutes ${if (minutes == 1) "minute" else "minutes"}"
                rest < 5 -> "$hours ${if (hours == 1) "hour" else "hours"}"
                else -> "$hours ${if (hours == 1) "hour" else "hours"} $rest"
            }
        }
    }

    // ---- itinerarios (SPEC §2.4, RF-8)

    /** Una sola pregunta con todo lo que falta (RF-8.3). */
    fun askItinerary(c: Context, missing: Set<ItineraryRequest.Missing>): String {
        val time = ItineraryRequest.Missing.TIME in missing
        val interests = ItineraryRequest.Missing.INTERESTS in missing
        return when {
            time && interests -> c.say(
                en = "Happy to. How much time do you have, and what do you fancy most: history, art, churches, nature or strolling the city?",
                es = "Claro. ¿Cuánto tiempo tienes, y qué te apetece más: historia, arte, iglesias, naturaleza o pasear por la ciudad?",
                it = "Volentieri. Quanto tempo hai, e cosa ti va di più: storia, arte, chiese, natura o passeggiare in città?",
            )
            time -> c.say(
                en = "How much time do you have?",
                es = "¿Cuánto tiempo tienes?",
                it = "Quanto tempo hai?",
            )
            else -> c.say(
                en = "What do you fancy most: history, art, churches, nature or strolling the city?",
                es = "¿Qué te apetece más: historia, arte, iglesias, naturaleza o pasear por la ciudad?",
                it = "Cosa ti va di più: storia, arte, chiese, natura o passeggiare in città?",
            )
        }
    }

    fun planningItinerary(c: Context): String = pick(
        c,
        c.say(
            en = listOf("Let me put something together.", "Give me a moment to plan it."),
            es = listOf("Déjame pensar algo.", "Dame un momento para armarlo."),
            it = listOf("Fammi pensare a qualcosa.", "Dammi un momento per organizzarlo."),
        ),
    )

    /**
     * La propuesta, para confirmar (RF-8.4): cuántas paradas, cuánto tiempo y
     * cuáles, con la comida en su sitio. Termina en pregunta.
     */
    fun proposeItinerary(c: Context, proposal: ItineraryProposal): String {
        // Todas las paradas, cada una con lo que se queda uno: un itinerario no es
        // pasar por delante. La comida, en su sitio.
        val names = proposal.stops.mapIndexed { index, stop ->
            val stay = proposal.stays.getOrNull(index)?.let { ", " + spokenDuration(it * 60.0, c.language) }.orEmpty()
            val food = proposal.meal?.place?.let(::shortName)
            val lunch = if (proposal.mealAfter == index && food != null) {
                c.say(en = ", then lunch at $food", es = ", luego a comer en $food", it = ", poi pranzo da $food")
            } else if (proposal.mealAfter == index && index < proposal.stops.lastIndex) {
                c.say(en = ", then lunch", es = ", luego a comer", it = ", poi pranzo")
            } else {
                ""
            }
            shortName(stop) + stay + lunch
        }
        // Sin dónde comer cerca, se dice ahora, que aún se puede comer antes o llevar algo.
        val list = joined(c, names) + if (proposal.meal?.options?.isEmpty() == true) ". " + nowhereToEat(c) else "."
        val duration = spokenDuration(proposal.minutes * 60.0, c.language)
        val count = proposal.stops.size
        return if (count == 1) {
            c.say(
                en = "I'd suggest one stop, about $duration in all: $list Shall I save it, or start now?",
                es = "Te propongo una parada, unas $duration en total: $list ¿Lo guardo o empezamos ya?",
                it = "Ti propongo una tappa, circa $duration in tutto: $list Lo salvo o partiamo subito?",
            )
        } else {
            c.say(
                en = "I'd suggest $count stops in about $duration: $list Shall I save it, or start now?",
                es = "Te propongo $count paradas en unas $duration: $list ¿Lo guardo o empezamos ya?",
                it = "Ti propongo $count tappe in circa $duration: $list Lo salvo o partiamo subito?",
            )
        }
    }

    private fun nowhereToEat(c: Context): String = c.say(
        en = "I found nowhere to eat near the stops, so eat before or bring something.",
        es = "No encontré dónde comer cerca de las paradas: mejor comer antes o llevar algo.",
        it = "Non ho trovato dove mangiare vicino alle tappe: meglio mangiare prima o portare qualcosa.",
    )

    /** La hora de comer, con el sitio ya pensado al armar el itinerario. */
    fun lunchTimeAt(c: Context, place: Place): String {
        val name = shortName(place)
        return c.say(
            en = "It's a good time for lunch. Shall I take you to $name?",
            es = "Es buen momento para comer. ¿Te llevo a $name?",
            it = "È un buon momento per pranzare. Ti porto da $name?",
        )
    }

    /**
     * Un itinerario guardado, abierto: ya es del conductor y ya está guardado, así
     * que no se propone ni se ofrece guardarlo. Las paradas y el tiempo, y empezar.
     */
    fun savedItinerary(c: Context, proposal: ItineraryProposal): String {
        val list = joined(c, proposal.stops.map(::shortName))
        val duration = spokenDuration(proposal.minutes * 60.0, c.language)
        val count = proposal.stops.size
        if (!c.driving) {
            return if (count == 1) c.say(
                en = "Your itinerary, one stop, about $duration: $list.",
                es = "Tu itinerario, una parada, unas $duration: $list.",
                it = "Il tuo itinerario, una tappa, circa $duration: $list.",
            ) else c.say(
                en = "Your itinerary, $count stops in about $duration: $list.",
                es = "Tu itinerario, $count paradas en unas $duration: $list.",
                it = "Il tuo itinerario, $count tappe in circa $duration: $list.",
            )
        }
        return if (count == 1) {
            c.say(
                en = "Your itinerary, one stop, about $duration: $list. Shall we start?",
                es = "Tu itinerario, una parada, unas $duration: $list. ¿Empezamos?",
                it = "Il tuo itinerario, una tappa, circa $duration: $list. Partiamo?",
            )
        } else {
            c.say(
                en = "Your itinerary, $count stops in about $duration: $list. Shall we start?",
                es = "Tu itinerario, $count paradas en unas $duration: $list. ¿Empezamos?",
                it = "Il tuo itinerario, $count tappe in circa $duration: $list. Partiamo?",
            )
        }
    }

    /**
     * Tras un cambio, solo el cambio y el total nuevo: el itinerario entero ya
     * se oyó y se ve en el mapa.
     */
    fun itineraryChanged(c: Context, proposal: ItineraryProposal, change: ItineraryEdit): String {
        val what = when (change) {
            is ItineraryEdit.Move -> shortName(change.place).let { name ->
                if (change.first) {
                    c.say(en = "Done, we start at $name.", es = "Hecho, empezamos por $name.", it = "Fatto, si parte da $name.")
                } else {
                    c.say(en = "Done, $name goes last.", es = "Hecho, $name queda al final.", it = "Fatto, $name va per ultimo.")
                }
            }
            is ItineraryEdit.Relative -> {
                val name = shortName(change.place)
                val anchor = shortName(change.anchor)
                if (change.before) {
                    c.say(en = "Done, $name before $anchor.", es = "Hecho, $name antes de $anchor.", it = "Fatto, $name prima di $anchor.")
                } else {
                    c.say(en = "Done, $name after $anchor.", es = "Hecho, $name después de $anchor.", it = "Fatto, $name dopo $anchor.")
                }
            }
            is ItineraryEdit.Add -> shortName(change.place).let { name ->
                c.say(en = "Added $name.", es = "Añadido $name.", it = "Aggiunto $name.")
            }
            is ItineraryEdit.Remove -> shortName(change.place).let { name ->
                c.say(en = "$name is out.", es = "Fuera $name.", it = "Tolto $name.")
            }
            is ItineraryEdit.Stay -> {
                val name = shortName(change.place)
                val stay = proposal.stops.indexOfFirst { it.id == change.place.id }
                    .let { proposal.stays.getOrNull(it) }
                    ?.let { spokenDuration(it * 60.0, c.language) }
                if (stay == null) {
                    c.say(en = "Done.", es = "Hecho.", it = "Fatto.")
                } else {
                    c.say(en = "Done, $stay at $name.", es = "Hecho, $stay en $name.", it = "Fatto, $stay a $name.")
                }
            }
        }
        val duration = spokenDuration(proposal.minutes * 60.0, c.language)
        return what + " " + c.say(en = "Now about $duration.", es = "Ahora son unas $duration.", it = "Ora circa $duration.")
    }

    /** Confirmada la propuesta: guardada, y la pregunta de si empezar ya. */
    fun itinerarySaved(c: Context): String = if (!c.driving) startNeedsCar(c) else c.say(
        en = "Saved. Shall we start now?",
        es = "Guardado. ¿Empezamos ahora?",
        it = "Salvato. Partiamo adesso?",
    )

    fun itineraryShelved(c: Context): String = c.say(
        en = "I'll keep it. Whenever you want, say \"my itineraries\".",
        es = "Lo dejo guardado. Cuando quieras, di «mis itinerarios».",
        it = "Lo tengo salvato. Quando vuoi, di «i miei itinerari».",
    )

    /**
     * Pedido empezar uno desde el móvil, sin coche: queda guardado, y se dice
     * dónde se empieza. El recorrido —el navegador, los avisos al pasar— es del coche.
     */
    fun startNeedsCar(c: Context): String = c.say(
        en = "It's saved. To start the route, connect your phone to the car and say «start my itinerary».",
        es = "Lo tienes guardado. Para iniciar el recorrido, conecta el móvil al coche y dime «empieza mi itinerario».",
        it = "È salvato. Per iniziare il percorso, collega il telefono all'auto e dimmi «inizia il mio itinerario».",
    )

    /** Abierto uno de los guardados: cómo es ahora y si empezar. */
    fun resumeItinerary(c: Context, proposal: ItineraryProposal): String {
        val duration = spokenDuration(proposal.minutes * 60.0, c.language)
        if (!c.driving) return c.say(
            en = "${proposal.stops.size} stops, about $duration.",
            es = "${proposal.stops.size} paradas, unas $duration.",
            it = "${proposal.stops.size} tappe, circa $duration.",
        )
        return c.say(
            en = "${proposal.stops.size} stops, about $duration. Shall we start?",
            es = "${proposal.stops.size} paradas, unas $duration. ¿Empezamos?",
            it = "${proposal.stops.size} tappe, circa $duration. Partiamo?",
        )
    }

    /** Armándolo a mano, aún sin nada: cómo elegir. */
    fun draftItinerary(c: Context): String = c.say(
        en = "Let's build it. Tap the places you want on the map, or tell me \"add…\".",
        es = "Vale, armémoslo. Toca en el mapa los sitios que quieras, o dime «añade…».",
        it = "Va bene, costruiamolo. Tocca sulla mappa i posti che vuoi, o dimmi «aggiungi…».",
    )

    /** El primer sitio de uno armado a mano. */
    fun itineraryStartedWith(c: Context, place: Place): String = shortName(place).let { name ->
        c.say(
            en = "We start with $name. Add more, or say \"save it\".",
            es = "Empezamos con $name. Añade más, o di «guárdalo».",
            it = "Si parte da $name. Aggiungine altri, o di «salvalo».",
        )
    }

    /** Uno en blanco, desde el móvil: se arma mirando sitios y diciendo cuáles. */
    fun blankItinerary(c: Context): String = c.say(
        en = "Okay, a blank one. Look at places on the map and, when you see one you like, say «add» and its name.",
        es = "Vale, uno en blanco. Mira sitios en el mapa y, cuando veas uno que te guste, dime «agrega» y su nombre.",
        it = "Va bene, uno vuoto. Guarda i posti sulla mappa e, quando ne vedi uno che ti piace, dimmi «aggiungi» e il suo nome.",
    )

    /** Un sitio tocado sin itinerario abierto: a cuál va. */
    fun whichItineraryFor(c: Context, place: Place): String = shortName(place).let { name ->
        c.say(
            en = "Which itinerary should $name go to?",
            es = "¿A qué itinerario añado $name?",
            it = "A quale itinerario aggiungo $name?",
        )
    }

    /** Cuántos hay, sin leerlos: ya se ven en la lista. */
    fun savedItineraries(c: Context, saved: List<SavedItinerary>): String = if (!c.driving) {
        // En el móvil solo se ven: empezarlos es en el coche.
        if (saved.size == 1) c.say(
            en = "You have one saved itinerary. Would you like to see it or create a new one?",
            es = "Tienes un itinerario guardado. ¿Quieres verlo o crear uno nuevo?",
            it = "Hai un itinerario salvato. Vuoi vederlo o crearne uno nuovo?",
        ) else c.say(
            en = "You have ${saved.size} saved itineraries. Would you like to see one or create a new one?",
            es = "Tienes ${saved.size} itinerarios guardados. ¿Quieres ver alguno o crear uno nuevo?",
            it = "Hai ${saved.size} itinerari salvati. Vuoi vederne uno o crearne uno nuovo?",
        )
    } else if (saved.size == 1) {
        c.say(
            en = "You have one saved itinerary. Would you like to start it or create a new one?",
            es = "Tienes un itinerario guardado. ¿Quieres iniciarlo o crear uno nuevo?",
            it = "Hai un itinerario salvato. Vuoi iniziarlo o crearne uno nuovo?",
        )
    } else {
        c.say(
            en = "You have ${saved.size} saved itineraries. Would you like to start one or create a new one?",
            es = "Tienes ${saved.size} itinerarios guardados. ¿Quieres iniciar alguno o crear uno nuevo?",
            it = "Hai ${saved.size} itinerari salvati. Vuoi iniziarne uno o crearne uno nuovo?",
        )
    }

    /** Quiere empezar uno de varios, sin decir cuál. */
    fun whichSaved(c: Context): String = c.say(
        en = "Which one? Tell me its name or its number.",
        es = "¿Cuál? Dime su nombre o su número.",
        it = "Quale? Dimmi il nome o il numero.",
    )

    /** Quiere uno nuevo: si se le proponen o ya sabe por dónde. */
    fun howToCreate(c: Context): String = c.say(
        en = "Shall I suggest a few, or did you already have something in mind?",
        es = "¿Te sugiero algunos o ya tenías algo pensado?",
        it = "Te ne suggerisco qualcuno o avevi già qualcosa in mente?",
    )

    fun noneSavedYet(c: Context): String = c.say(
        en = "You have no saved itineraries yet. ",
        es = "Todavía no tienes itinerarios guardados. ",
        it = "Non hai ancora itinerari salvati. ",
    ) + howToCreate(c)

    /** Ya lo tiene pensado: por qué sitio empieza. */
    fun firstStop(c: Context): String = c.say(
        en = "Great. Which place shall we start with?",
        es = "Perfecto. ¿Con qué lugar empezamos?",
        it = "Perfetto. Da quale luogo iniziamo?",
    )

    /** Varios recorridos para elegir: cómo se llama cada uno y cuánto dura. */
    fun routes(c: Context, routes: List<SavedItinerary>): String {
        val names = routes.take(MAX_SAVED_SPOKEN).map { "${it.proposal.name}, ${spokenDuration(it.proposal.minutes * 60.0, c.language)}" }
        return c.say(
            en = "I have ${routes.size} routes: ${joined(c, names)}. Which one would you like?",
            es = "Tengo ${routes.size} recorridos: ${joined(c, names)}. ¿Cuál te apetece?",
            it = "Ho ${routes.size} percorsi: ${joined(c, names)}. Quale preferisci?",
        )
    }

    fun noMoreRoutes(c: Context): String = c.say(
        en = "There are no new routes left here.",
        es = "No quedan recorridos nuevos por aquí.",
        it = "Qui non ci sono altri percorsi nuovi.",
    )

    /** Más de estos no se recuerdan al oírlos. */
    private const val MAX_SAVED_SPOKEN = 3

    fun itineraryDeleted(c: Context): String = c.say(en = "Deleted.", es = "Borrado.", it = "Cancellato.")

    fun noSavedItinerary(c: Context): String = c.say(
        en = "There's no saved itinerary yet. Ask me to plan one.",
        es = "Todavía no hay ningún itinerario guardado. Pídeme que te arme uno.",
        it = "Non c'è ancora nessun itinerario salvato. Chiedimi di organizzarne uno.",
    )

    fun noItinerary(c: Context): String = c.say(
        en = "I can't find places that fit around here. Shall we try other interests, or another area?",
        es = "No encuentro lugares que encajen por aquí. ¿Probamos con otros intereses, o en otra zona?",
        it = "Non trovo posti adatti qui intorno. Proviamo con altri interessi, o in un'altra zona?",
    )

    fun itineraryAreaNotFound(c: Context, area: String): String = c.say(
        en = "I can't find $area. Could you say it another way?",
        es = "No encuentro $area. ¿Puedes decirlo de otra forma?",
        it = "Non trovo $area. Puoi dirlo in un altro modo?",
    )

    fun itineraryDiscarded(c: Context): String = pick(
        c,
        c.say(
            en = listOf("Fine, we'll leave it.", "No problem, another time."),
            es = listOf("Vale, lo dejamos.", "Sin problema, en otro momento."),
            it = listOf("Va bene, lasciamo stare.", "Nessun problema, un'altra volta."),
        ),
    )

    /** Al arrancar: la primera parada y cuánto queda para llegar. */
    /**
     * Al empezar, el viaje entero en una frase —cuántas paradas, de dónde a
     * dónde y cuánto dura— y la primera. Es el arranque del relato: corto.
     */
    fun itineraryStarted(c: Context, stops: List<Place>, totalMinutes: Int? = null, onTheWay: List<Place> = emptyList()): String {
        val first = stops.first()
        val minutes = drivingMinutes(c.here.distanceTo(first.position))
        val name = shortName(first)
        // Uno guardado de otra ciudad: los minutos hasta allí no dicen nada («a 30618 minutos»).
        val firstStop = if (c.here.distanceTo(first.position) > FAR_START_METERS) c.say(
            en = "First stop: $name.",
            es = "Primera parada: $name.",
            it = "Prima tappa: $name.",
        ) else c.say(
            en = "First stop: $name, $minutes minutes away.",
            es = "Primera parada: $name, a $minutes minutos.",
            it = "Prima tappa: $name, a $minutes minuti.",
        )
        val arc = if (stops.size < 2) {
            c.say(en = "Great.", es = "Perfecto.", it = "Perfetto.")
        } else {
            val last = shortName(stops.last())
            val duration = totalMinutes?.let { spokenDuration(it * 60.0, c.language) }
            c.say(
                en = "Great: ${stops.size} stops, from $name to $last" + (duration?.let { ", about $it." } ?: "."),
                es = "Perfecto: ${stops.size} paradas, de $name a $last" + (duration?.let { ", unas $it." } ?: "."),
                it = "Perfetto: ${stops.size} tappe, da $name a $last" + (duration?.let { ", circa $it." } ?: "."),
            )
        }
        return listOf(arc, firstStop, onTheWay(c, onTheWay)).filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun nextStop(c: Context, place: Place, isLast: Boolean, onTheWay: List<Place> = emptyList()): String {
        val minutes = drivingMinutes(c.here.distanceTo(place.position))
        val name = shortName(place)
        val stop = if (isLast) {
            c.say(
                en = "Last stop: $name, $minutes minutes away.",
                es = "Última parada: $name, a $minutes minutos.",
                it = "Ultima tappa: $name, a $minutes minuti.",
            )
        } else {
            c.say(
                en = "Next stop: $name, $minutes minutes away.",
                es = "Siguiente parada: $name, a $minutes minutos.",
                it = "Prossima tappa: $name, a $minutes minuti.",
            )
        }
        return listOf(stop, onTheWay(c, onTheWay)).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** «De camino, A y B.» Solo los nombres: al pasar se avisa y se ofrece la historia. */
    fun onTheWay(c: Context, places: List<Place>): String {
        if (places.isEmpty()) return ""
        val names = joined(c, places.map(::shortName))
        return c.say(en = "On the way: $names.", es = "De camino: $names.", it = "Lungo la strada: $names.")
    }

    /**
     * Al pasar por delante de algo: de qué lado, qué es y una frase, y la
     * pregunta. Corto a propósito: termina cuando el sitio está a la vista. La
     * historia entera, solo si se pide.
     *
     * Si la frase ya empieza por el nombre —la primera de la Wikipedia casi
     * siempre—, el nombre no se dice dos veces.
     */
    fun passingBy(c: Context, place: Place, side: PassingBy.Side, teaser: String?): String {
        val name = shortName(place)
        val where = when (side) {
            PassingBy.Side.LEFT -> c.say(en = "On your left", es = "A tu izquierda", it = "Alla tua sinistra")
            PassingBy.Side.RIGHT -> c.say(en = "On your right", es = "A tu derecha", it = "Alla tua destra")
            PassingBy.Side.AHEAD -> c.say(en = "Just ahead", es = "Justo delante", it = "Proprio davanti")
        }
        val namesIt = teaser != null && teaser.take(name.length + 12).contains(name, ignoreCase = true)
        val what = when {
            teaser == null -> "$where: $name."
            namesIt -> "$where: $teaser"
            else -> "$where: $name. $teaser"
        }
        val ask = pick(
            c,
            c.say(
                en = listOf("Want to hear more?", "Shall I tell you more?"),
                es = listOf("¿Te cuento más?", "¿Quieres saber más?"),
                it = listOf("Vuoi saperne di più?", "Ti racconto di più?"),
            ),
        )
        return "$what $ask"
    }

    /**
     * Al llegar a una parada se **ofrece** la narración y se espera el sí
     * (SPEC §2.4): no se narra sin pedirlo.
     */
    fun arrivedAtStop(c: Context, place: Place, stayMinutes: Int? = null): String {
        val name = shortName(place)
        val stay = stayMinutes?.let { spokenDuration(it * 60.0, c.language) }
        val time = stay?.let { c.say(en = " You have about $it here.", es = " Tienes unas $it aquí.", it = " Hai circa $it qui.") }.orEmpty()
        return pick(
            c,
            c.say(
                en = listOf("We're at $name.$time Shall I tell you its story?", "Here's $name.$time Want to hear about it?"),
                es = listOf("Hemos llegado a $name.$time ¿Te cuento su historia?", "Ya estamos en $name.$time ¿Quieres que te la cuente?"),
                it = listOf("Siamo arrivati a $name.$time Ti racconto la sua storia?", "Eccoci a $name.$time Vuoi che te la racconti?"),
            ),
        )
    }

    /**
     * Se cumplió el tiempo previsto en una parada: se **propone** seguir y se
     * espera el sí. No se va solo: quien está a gusto se queda.
     */
    fun timeToMoveOn(c: Context, here: Place, next: Place?): String {
        val name = shortName(here)
        if (next == null) {
            return c.say(
                en = "That's the time we planned at $name, the last stop. Shall we finish the itinerary?",
                es = "Se cumple el tiempo previsto en $name, la última parada. ¿Terminamos el itinerario?",
                it = "È passato il tempo previsto a $name, l'ultima tappa. Chiudiamo l'itinerario?",
            )
        }
        val minutes = drivingMinutes(here.position.distanceTo(next.position))
        val nextName = shortName(next)
        return c.say(
            en = "That's the time we planned at $name. Shall we move on to $nextName, $minutes minutes away?",
            es = "Se cumple el tiempo previsto en $name. ¿Seguimos hacia $nextName, a $minutes minutos?",
            it = "È passato il tempo previsto a $name. Andiamo a $nextName, a $minutes minuti?",
        )
    }

    /** Dijo que no a seguir: sin prisa. */
    fun stayLonger(c: Context): String = c.say(
        en = "No rush. Say \"next stop\" whenever you want.",
        es = "Sin prisa. Di «siguiente parada» cuando quieras.",
        it = "Nessuna fretta. Di «prossima tappa» quando vuoi.",
    )

    /** Tras la narración de una parada: cómo seguir. */
    fun whenReadyForNext(c: Context): String = c.say(
        en = "When you're ready, say \"next stop\".",
        es = "Cuando quieras, di «siguiente parada».",
        it = "Quando vuoi, di «prossima tappa».",
    )

    fun lunchTime(c: Context): String = c.say(
        en = "It's a good time for lunch. Shall I look for somewhere to eat nearby?",
        es = "Es buen momento para comer. ¿Busco dónde por aquí?",
        it = "È un buon momento per pranzare. Cerco dove mangiare qui vicino?",
    )

    /**
     * El cierre: lo que dio de sí el viaje, en una frase. Sin datos, la
     * despedida de siempre.
     */
    fun itineraryFinished(c: Context, visited: Int = 0, stories: Int = 0, minutes: Int? = null): String {
        val bye = c.say(
            en = "That's the end of the itinerary. I hope you enjoyed it.",
            es = "Hasta aquí el itinerario. Espero que lo hayas disfrutado.",
            it = "Fine dell'itinerario. Spero ti sia piaciuto.",
        )
        if (visited == 0) return bye
        val time = minutes?.takeIf { it > 0 }?.let { spokenDuration(it * 60.0, c.language) }
        val places = c.say(
            en = if (visited == 1) "1 place" else "$visited places",
            es = if (visited == 1) "1 sitio" else "$visited sitios",
            it = if (visited == 1) "1 luogo" else "$visited luoghi",
        )
        val heard = when (stories) {
            0 -> ""
            1 -> c.say(en = " and one story", es = " y una historia", it = " e una storia")
            else -> c.say(en = " and $stories stories", es = " y $stories historias", it = " e $stories storie")
        }
        val summary = c.say(
            en = "That's the end of the itinerary: $places$heard" + (time?.let { " in $it." } ?: "."),
            es = "Hasta aquí el itinerario: $places$heard" + (time?.let { " en $it." } ?: "."),
            it = "Fine dell'itinerario: $places$heard" + (time?.let { " in $it." } ?: "."),
        )
        return summary + " " + c.say(en = "I hope you enjoyed it.", es = "Espero que lo hayas disfrutado.", it = "Spero ti sia piaciuto.")
    }

    fun itineraryEnded(c: Context): String = c.say(
        en = "Itinerary finished.",
        es = "Itinerario terminado.",
        it = "Itinerario terminato.",
    )

    /**
     * En el móvil, una app no puede cerrar la ruta de otra ni volver sola desde
     * la ventana flotante: se le dice al conductor qué hacer.
     */
    fun closeNavigatorHint(c: Context, floating: Boolean): String = if (floating) {
        c.say(
            en = "You can close the route in the navigation app, and tap my window to come back.",
            es = "Puedes cerrar la ruta en el navegador, y tocar mi ventana para volver.",
            it = "Puoi chiudere il percorso nel navigatore, e toccare la mia finestra per tornare.",
        )
    } else {
        c.say(
            en = "You can close the route in the navigation app.",
            es = "Puedes cerrar la ruta en el navegador.",
            it = "Puoi chiudere il percorso nel navigatore.",
        )
    }

    fun profileForgotten(c: Context): String = c.say(
        en = "Done, I've forgotten your preferences.",
        es = "Hecho, he olvidado tus preferencias.",
        it = "Fatto, ho dimenticato le tue preferenze.",
    )

    fun noMoreStops(c: Context): String = c.say(
        en = "There are no more stops.",
        es = "No quedan más paradas.",
        it = "Non ci sono altre tappe.",
    )

    fun noNavigation(c: Context): String {
        val focus = c.memory.focus?.let(::shortName)
        return when (c.language) {
            VoiceLanguage.SPANISH ->
                "Todavía no puedo fijar destino${focus?.let { " a $it" }.orEmpty()}: esa parte no está conectada al navegador del coche."
            VoiceLanguage.ITALIAN ->
                "Non posso ancora impostare la destinazione${focus?.let { " per $it" }.orEmpty()}: questa parte non è collegata al navigatore dell'auto."
            VoiceLanguage.ENGLISH -> {
                val target = focus?.let { " to $it" }.orEmpty()
                pick(
                    c,
                    listOf(
                        "I can't set a destination$target yet — that part isn't wired to the car's navigation.",
                        "Navigation$target isn't available yet. I can keep telling you about it, though.",
                    ),
                )
            }
        }
    }

    fun skipped(c: Context, skipped: Place, next: Place?): String {
        val name = shortName(skipped)
        val onward = next?.let {
            c.say(en = " Next up is ${shortName(it)}.", es = " El siguiente es ${shortName(it)}.", it = " Il prossimo è ${shortName(it)}.")
        }.orEmpty()
        return pick(
            c,
            c.say(
                en = listOf("Skipping $name.$onward", "Okay, leaving $name.$onward"),
                es = listOf("Salto $name.$onward", "Vale, dejamos $name.$onward"),
                it = listOf("Salto $name.$onward", "Va bene, lasciamo $name.$onward"),
            ),
        )
    }

    fun nothingToSkip(c: Context): String = pick(
        c,
        c.say(
            en = listOf("There's nothing playing to skip.", "Nothing to skip right now."),
            es = listOf("No hay nada sonando que saltar.", "Nada que saltar ahora mismo."),
            it = listOf("Non c'è niente in riproduzione da saltare.", "Niente da saltare adesso."),
        ),
    )

    fun stopped(c: Context): String = pick(
        c,
        c.say(
            en = listOf("Okay.", "Sure.", "Alright, I'll be quiet."),
            es = listOf("Vale.", "Listo.", "Me callo."),
            it = listOf("Va bene.", "Fatto.", "D'accordo, faccio silenzio."),
        ),
    )

    fun notUnderstood(c: Context): String {
        val first = c.around.firstOrNull()?.let(::shortName)
        val hint = first?.let {
            c.say(en = " Or ask about $it.", es = " O pregúntame por $it.", it = " Oppure chiedimi di $it.")
        }.orEmpty()
        return pick(
            c,
            c.say(
                en = listOf(
                    "Sorry, I didn't catch that. You can ask what's nearby, or name a place.$hint",
                    "I didn't get that. Try \"what's nearby\", or say a place.$hint",
                    "Say that again? I can tell you what's around, or about a place.$hint",
                ),
                es = listOf(
                    "Perdona, no te entendí. Puedes preguntar qué hay cerca, o decir un lugar.$hint",
                    "No lo pillé. Prueba con \"qué hay cerca\", o di un lugar.$hint",
                    "¿Me lo repites? Puedo contarte qué hay alrededor, o hablarte de un lugar.$hint",
                ),
                it = listOf(
                    "Scusa, non ho capito. Puoi chiedermi cosa c'è qui vicino, o dirmi un luogo.$hint",
                    "Non ho capito bene. Prova con \"cosa c'è qui vicino\", o dimmi un luogo.$hint",
                    "Puoi ripetere? Posso dirti cosa c'è intorno, o parlarti di un luogo.$hint",
                ),
            ),
        )
    }

    /** Distancias como se dicen, no como se miden: nadie oye "1 437 metros". */
    fun spokenDistance(meters: Double, language: VoiceLanguage = VoiceLanguage.ENGLISH): String = when {
        meters < 100 -> language.say(en = "right here", es = "aquí mismo", it = "proprio qui")
        meters < 950 -> "${(meters / 50).toInt() * 50} ${language.say(en = "metres", es = "metros", it = "metri")}"
        else -> "%.1f ${language.say(en = "kilometres", es = "kilómetros", it = "chilometri")}"
            .format(meters / 1000).replace(".0 ", " ").replace(",0 ", " ")
    }

    /**
     * El nombre como se dice: "The mosaics of the Basilica of St. Cecilia in
     * Trastevere" es una ficha, no algo que un guía diga en voz alta.
     */
    /**
     * El nombre, como mucho de seis palabras. Al recortar, sin el artículo del
     * principio y sin acabar en «and», «al» o «di»: «The Basilica of Saints
     * Nereus and» sonaba a frase cortada.
     */
    fun shortName(place: Place): String {
        var words = place.name.split(' ').filter { it.isNotBlank() }
        if (words.size <= MAX_NAME_WORDS) return place.name
        if (words.first().lowercase() in ARTICLES) words = words.drop(1)
        return words.take(MAX_NAME_WORDS).dropLastWhile { it.lowercase() in CONNECTORS }.joinToString(" ")
    }

    private const val MAX_NAME_WORDS = 6
    private val ARTICLES = setOf("the", "el", "la", "los", "las", "il", "lo", "le", "gli", "i")
    private val CONNECTORS = setOf(
        "and", "of", "the", "in", "at", "on", "a", "to",
        "y", "e", "de", "del", "la", "el", "los", "las", "en", "al",
        "di", "del", "della", "dei", "delle", "degli", "al", "alla", "ai", "in", "a", "il", "lo",
    )

    /** "a, b; y c", con la conjunción del idioma. */
    private fun joined(c: Context, items: List<String>): String {
        val and = c.say(en = "and", es = "y", it = "e")
        return when (items.size) {
            1 -> items[0]
            2 -> "${items[0]} $and ${items[1]}"
            else -> items.dropLast(1).joinToString("; ") + "; $and " + items.last()
        }
    }

    /** Más lejos que esto, la primera parada no está a unos minutos: es otro viaje. */
    private const val FAR_START_METERS = 100_000.0

    /** Elige una variante por turno, para no decir siempre lo mismo. */
    private fun pick(c: Context, variants: List<String>): String = variants[c.turn % variants.size]
}
