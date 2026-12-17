package com.secretworld.auto.domain

import kotlin.math.abs

/**
 * Lo que le puede interesar a quien viaja. Es la forma de pedir un itinerario
 * sin elegir parada por parada.
 */
enum class Interest { HISTORY, ART, RELIGION, NATURE, CITY }

/** Lo que se pide al generar un itinerario. Sin intereses, vale todo. */
data class ItineraryPreferences(
    val interests: Set<Interest> = emptySet(),
    /** Tiempo disponible, conducción incluida. */
    val minutes: Int = 120,
)

/**
 * Qué es un lugar, deducido de cómo se llama y de lo que cuenta su ficha.
 *
 * Los lugares del catálogo no traen categoría: solo nombre y texto. Se leen
 * palabras clave en los tres idiomas, y un lugar puede ser varias cosas a la
 * vez (una catedral es historia y religión). Es aproximado a propósito: se
 * equivoca en algún caso, y a cambio funciona sin red y sin modelo.
 */
object PlaceKinds {

    /**
     * Una guía de la ciudad entera y no un sitio: "Cartagena de Indias, the
     * Jewel of the Caribbean". Se llama como la ciudad y sigue con una coletilla.
     * En un itinerario no es una parada: está en el centro y no hay nada que ver.
     */
    fun isCityGuide(place: Place): Boolean {
        val city = place.city?.let(::normalise)?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val name = place.name.lowercase()
        val head = name.substringBefore(',').substringBefore(':').substringBefore('|')
        val start = normalise(head).trim()
        // Solo el nombre de la ciudad, y en otro idioma que el del campo ciudad:
        // «Rome» con ciudad «Roma». Como parada se leía «de Rome a…».
        if (head == name) return sameCity(start, city)
        return start.startsWith(city) || sameCity(start, city)
    }

    /** «rome» y «roma», «seville» y «sevilla»: la misma ciudad en otro idioma. */
    private fun sameCity(name: String, city: String): Boolean {
        if (name.length < MIN_CITY_CHARS || city.length < MIN_CITY_CHARS) return false
        return editDistance(name, city) <= maxOf(1, city.length / 3)
    }

    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val change = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + change)
            }
            previous = current
        }
        return previous[b.length]
    }

    private const val MIN_CITY_CHARS = 4

    /** Si el nombre del lugar contiene alguna de estas raíces ("castill", "muse"). */
    fun nameMentions(place: Place, stems: Set<String>): Boolean {
        val name = normalise(place.name)
        return stems.any { stem -> " $stem" in name }
    }

    fun interestsOf(place: Place): Set<Interest> {
        val text = normalise("${place.name} ${place.summary.orEmpty().take(SUMMARY_CHARS)}")
        return KEYWORDS.filterValues { words -> words.any { it in text } }.keys
    }

    private fun normalise(text: String): String =
        " " + text.lowercase().map { ACCENTS[it] ?: it }.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("") + " "

    /** Del resumen basta el principio: es donde se dice qué es el sitio. */
    private const val SUMMARY_CHARS = 300

    private val KEYWORDS: Map<Interest, List<String>> = mapOf(
        Interest.RELIGION to listOf(
            "church", "cathedral", "basilica", "chapel", "convent", "monastery", "sanctuary", "abbey",
            "iglesia", "catedral", "capilla", "convento", "monasterio", "santuario",
            "chiesa", "cattedrale", "cappella", "duomo", "monastero", "abbazia",
        ),
        Interest.HISTORY to listOf(
            "castle", "fort", "fortress", "wall", "palace", "ruins", "historic", "colonial", "century", "battle", "monument",
            "castillo", "fuerte", "fortaleza", "muralla", "palacio", "ruinas", "historico", "siglo", "batalla", "monumento",
            "castello", "forte", "fortezza", "mura", "palazzo", "rovine", "storico", "secolo", "battaglia",
        ),
        Interest.ART to listOf(
            "museum", "gallery", "art ", "theatre", "theater", "sculpture", "mosaic", "fresco", "painting",
            "museo", "galeria", "arte ", "teatro", "escultura", "mosaico", "pintura",
            "galleria", "scultura", "affresco", "dipinto",
        ),
        Interest.NATURE to listOf(
            "beach", "park", "garden", "island", "bay", "hill", "lake", "river", "nature", "viewpoint", "reserve",
            "playa", "parque", "jardin", "isla", "bahia", "cerro", "lago", "rio ", "naturaleza", "mirador", "reserva",
            "spiaggia", "parco", "giardino", "isola", "baia", "collina", "fiume", "natura", "belvedere", "riserva",
        ),
        Interest.CITY to listOf(
            "square", "plaza", "street", "market", "neighbourhood", "neighborhood", "district", "old town", "bridge",
            "calle", "mercado", "barrio", "centro historico", "puente",
            "piazza", "via ", "mercato", "quartiere", "centro storico", "ponte",
        ).map { " $it" },
    )

    private val ACCENTS = mapOf(
        'á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'ñ' to 'n',
        'à' to 'a', 'è' to 'e', 'ì' to 'i', 'ò' to 'o', 'ù' to 'u',
    )
}

/**
 * Qué tipo de parada es, para saber **cuánto se queda uno**. Un itinerario no es
 * un paseo en coche: en un castillo se está una hora larga y en una estatua
 * diez minutos. Los intereses ([Interest]) dicen qué le gusta; esto, cuánto dura.
 *
 * @param minutes la estancia típica, con ritmo normal.
 */
enum class StopKind(val minutes: Int) {
    FORTRESS(75), MUSEUM(75), BEACH(90), PALACE(45), PARK(45), MARKET(45),
    VIEWPOINT(40), NEIGHBOURHOOD(45), CHURCH(25), SQUARE(20), MONUMENT(10), OTHER(30);

    companion object {
        /**
         * El nombre manda —"Castillo San Felipe" es un castillo aunque su ficha
         * hable de iglesias—; si no dice nada, el principio de la ficha.
         */
        fun of(place: Place): StopKind {
            val name = normalise(place.name)
            KEYWORDS.firstOrNull { (_, words) -> words.any { it in name } }?.let { return it.first }
            val summary = normalise(place.summary.orEmpty().take(SUMMARY_CHARS))
            return KEYWORDS.firstOrNull { (_, words) -> words.any { it in summary } }?.first ?: OTHER
        }

        private fun normalise(text: String): String =
            " " + text.lowercase().map { ACCENTS[it] ?: it }.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("") + " "

        private const val SUMMARY_CHARS = 200

        /** En orden: lo más específico primero ("museo del castillo" es museo). */
        private val KEYWORDS: List<Pair<StopKind, List<String>>> = listOf(
            MUSEUM to listOf(" museo", " museum", " musei", " galeria", " gallery", " galleria", " pinacoteca"),
            FORTRESS to listOf(" castillo", " castello", " castle", " fuerte ", " forte ", " fort ", " fortaleza", " fortezza", " fortress", " ciudadela", " murallas", " mura "),
            BEACH to listOf(" playa", " spiaggia", " beach", " isla ", " isola ", " island"),
            PALACE to listOf(" palacio", " palazzo", " palace", " villa ", " teatro", " theatre", " theater"),
            CHURCH to listOf(" iglesia", " chiesa", " church", " catedral", " cattedrale", " cathedral", " basilica", " capilla", " cappella", " chapel", " convento", " convent", " monasterio", " monastero", " santuario", " duomo"),
            PARK to listOf(" parque", " parco", " park", " jardin", " giardino", " garden", " cienaga", " lago", " lake", " reserva"),
            MARKET to listOf(" mercado", " mercato", " market", " bazar"),
            VIEWPOINT to listOf(" mirador", " belvedere", " viewpoint", " cerro", " collina", " hill", " torre ", " tower"),
            NEIGHBOURHOOD to listOf(" barrio", " quartiere", " neighbourhood", " neighborhood", " centro historico", " centro storico", " old town", " ciudad amurallada"),
            SQUARE to listOf(" plaza", " piazza", " square", " plazuela", " calle ", " via ", " street"),
            MONUMENT to listOf(" estatua", " statua", " statue", " monumento", " monument", " busto", " fuente", " fontana", " fountain", " obelisco", " india catalina", " zapatos viejos"),
        )

        private val ACCENTS = mapOf(
            'á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'ñ' to 'n',
            'à' to 'a', 'è' to 'e', 'ì' to 'i', 'ò' to 'o', 'ù' to 'u',
        )
    }
}

/**
 * Arma itinerarios: en qué orden ir, cuánto se tarda y, si se pide, qué
 * paradas elegir.
 */
object ItineraryPlanner {

    /** Lo que se estima que se queda uno en cada parada, además de oírla. */
    const val VISIT_MINUTES = 15

    /** Como mucho: más paradas no se recorren en un día, ni se recuerdan. */
    const val MAX_STOPS = 8

    /**
     * El orden de recorrido: la más cercana primero y, desde cada una, la más
     * cercana de las que quedan. No es el óptimo exacto, pero con ocho paradas
     * como mucho la diferencia es de minutos, y no hay que explicarlo.
     */
    fun order(from: Coordinates, stops: List<Place>): List<Place> {
        val remaining = stops.distinctBy { it.id }.toMutableList()
        val ordered = ArrayList<Place>(remaining.size)
        var here = from
        while (remaining.isNotEmpty()) {
            val next = remaining.minBy { here.distanceTo(it.position) }
            remaining.remove(next)
            ordered += next
            here = next.position
        }
        return ordered
    }

    /** Minutos de todo el recorrido: conducir entre paradas, oírlas y visitarlas. */
    fun estimateMinutes(from: Coordinates, stops: List<Place>): Int {
        var here = from
        var minutes = 0
        stops.forEach { stop ->
            minutes += Phrasebook.drivingMinutes(here.distanceTo(stop.position))
            minutes += (stop.narrationSeconds + 59) / 60 + VISIT_MINUTES
            here = stop.position
        }
        return minutes
    }

    /**
     * Un itinerario según lo que le interesa a quien viaja y el tiempo que
     * tiene. Se va eligiendo siempre la parada más cercana que encaje, mientras
     * quepa en el tiempo: así sale ya en orden y sin idas y vueltas.
     */
    fun generate(from: Coordinates, candidates: List<Place>, preferences: ItineraryPreferences): List<Place> {
        val matching = candidates
            .distinctBy { it.id }
            // Lo que salió de una búsqueda —un bar, una gasolinera— no es una parada de tour.
            .filter { it.kind == null }
            .filter { preferences.interests.isEmpty() || PlaceKinds.interestsOf(it).any(preferences.interests::contains) }
            .toMutableList()
        val chosen = ArrayList<Place>()
        var here = from
        while (matching.isNotEmpty() && chosen.size < MAX_STOPS) {
            val next = matching.minBy { here.distanceTo(it.position) }
            matching.remove(next)
            if (estimateMinutes(from, chosen + next) > preferences.minutes) break
            chosen += next
            here = next.position
        }
        return chosen
    }
}

/**
 * Lo que se propone al conductor antes de empezar (SPEC RF-8.4).
 *
 * @param minutes duración estimada de todo, conducción y comida incluidas.
 * @param mealAfter tras qué parada (índice) se para a comer, o `null` si no se para.
 * @param from desde dónde se sale: con él se recalcula al quitar una parada.
 * @param startMinute a qué hora se empieza, en minutos desde medianoche.
 * @param arrivals a qué hora se llega a cada parada, en el mismo orden que [stops].
 * @param stays cuántos minutos se queda uno en cada parada: visitarla y oírla.
 * @param title cómo se llama, si se hizo alrededor de una idea; si no, se conoce por su primera parada.
 */
data class ItineraryProposal(
    val stops: List<Place>,
    val minutes: Int,
    val mealAfter: Int?,
    val request: ItineraryRequest,
    val from: Coordinates? = null,
    val startMinute: Int = 0,
    val arrivals: List<Int> = emptyList(),
    val stays: List<Int> = emptyList(),
    /** Dónde comer, buscado cerca de la parada tras la que toca. `null`: no se ha podido buscar. */
    val meal: MealPlan? = null,
    val title: String? = null,
) {
    /** Con qué nombre se enseña. Vacío solo si no tiene ni título ni paradas. */
    val name: String get() = title ?: stops.firstOrNull()?.name?.trim().orEmpty()

    /** La ciudad del viaje: la de la mayoría de sus paradas. Del coche llega «Barrio (Ciudad)»: aquí, la ciudad. */
    val city: String?
        get() = stops.mapNotNull { it.city }.map { it.substringAfter('(').substringBefore(')').trim() }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
}

/**
 * Dónde comer en un itinerario: [options], lo que hay cerca de la parada, lo que
 * menos rodeo supone primero. Vacía, se buscó y no hay nada cerca: hay que decirlo
 * antes de salir, no al llegar la hora.
 */
data class MealPlan(val options: List<Place>) {
    /** Donde se propone comer. */
    val place: Place? get() = options.firstOrNull()
}

/**
 * Arma el itinerario a la medida de una petición (SPEC RF-8.7–8.9).
 *
 * Frente a [ItineraryPlanner.generate], que solo mira la cercanía, aquí pesa
 * **qué merece la pena**: lo editorial de Secret World antes que Wikipedia, lo
 * que encaja con lo que le gusta antes que lo que no, y nunca lo que pidió
 * evitar ni lo ya visitado. Sigue eligiendo parada a parada, para que el
 * recorrido salga en orden y sin idas y vueltas.
 */
object ItineraryDesigner {

    /** Tiempo para comer, reservado dentro del total. */
    const val MEAL_MINUTES = 60

    /** La hora de comer: si el plan la cruza, se para. Minutos desde medianoche. */
    const val LUNCH_FROM = 13 * 60

    /** Por buen sitio que haya, antes de las doce no se come. */
    private const val LUNCH_EARLIEST = 12 * 60

    /** Lo que se puede adelantar o atrasar la comida para tener dónde. */
    const val MEAL_SHIFT = 90

    /** Comer un minuto antes o después de lo previsto vale lo que estos metros de rodeo. */
    private const val METERS_PER_SHIFTED_MINUTE = 10.0

    /** Cuántos sitios para comer se guardan para elegir. */
    const val MEAL_OPTIONS = 6

    /** Sin decir cuánto: lo que dura una tarde corriente. */
    const val DEFAULT_MINUTES = 180

    /** Lo mínimo que dura un itinerario: dos horas. */
    const val MIN_MINUTES = 120

    /**
     * @param startMinute la hora de empezar, en minutos desde medianoche. Decide
     *   cuánto dura "esta tarde" y si toca comer.
     */
    fun plan(
        from: Coordinates,
        candidates: List<Place>,
        request: ItineraryRequest,
        profile: TravellerProfile,
        startMinute: Int,
    ): ItineraryProposal {
        val wanted = request.withProfile(profile)
        val pace = wanted.pace ?: Pace.NORMAL
        // "Esta tarde" pedida a las once empieza a las dos, no ahora.
        val start = startOf(wanted, startMinute)
        val budget = budgetMinutes(wanted, startMinute)
        val meal = wanted.meal ?: crossesLunch(start, budget)
        val available = budget - if (meal) MEAL_MINUTES else 0

        val pool = candidates
            .distinctBy { it.id }
            // Lo que salió de una búsqueda —un bar, una gasolinera— no es una parada de tour.
            .filter { it.kind == null && it.id !in profile.visited && !PlaceKinds.isCityGuide(it) }
            .filter { place -> PlaceKinds.interestsOf(place).none(wanted.avoid::contains) }
        // Con intereses, solo lo que encaja; si encaja muy poco, se completa con
        // lo demás antes que proponer un itinerario de una parada.
        val matching = pool.filter { matches(it, wanted.interests) }
        val chosenFrom = if (wanted.interests.isEmpty() || matching.size >= MIN_MATCHING) matching.ifEmpty { pool } else pool

        val remaining = chosenFrom.toMutableList()
        val chosen = ArrayList<Place>()
        var here = from
        var minutes = 0
        while (remaining.isNotEmpty() && chosen.size < maxStops(pace)) {
            // La más cercana, pero la distancia pesa menos cuanto más vale el sitio.
            val next = remaining.minBy { here.distanceTo(it.position) / weight(it, wanted) }
            remaining.remove(next)
            val cost = Phrasebook.drivingMinutes(here.distanceTo(next.position)) + stopMinutes(next, pace)
            if (minutes + cost > available) continue
            chosen += next
            minutes += cost
            here = next.position
        }

        val mealAfter = if (meal && chosen.isNotEmpty()) mealIndex(from, chosen, pace, start) else null
        return ItineraryProposal(
            stops = chosen,
            minutes = minutes + if (mealAfter != null) MEAL_MINUTES else 0,
            mealAfter = mealAfter,
            request = wanted,
            from = from,
            startMinute = start,
            arrivals = arrivals(from, chosen, pace, start, mealAfter),
            stays = chosen.map { stopMinutes(it, pace) },
        )
    }

    /**
     * A qué hora se llega a cada parada: conducir hasta ella, y antes visitar
     * las anteriores y comer donde toque. Es lo que enseña la línea de tiempo.
     */
    fun arrivals(from: Coordinates, stops: List<Place>, pace: Pace, startMinute: Int, mealAfter: Int?): List<Int> {
        var clock = startMinute
        var here = from
        return stops.mapIndexed { index, stop ->
            clock += Phrasebook.drivingMinutes(here.distanceTo(stop.position))
            val arrival = clock
            clock += stopMinutes(stop, pace) + if (index == mealAfter) MEAL_MINUTES else 0
            here = stop.position
            arrival
        }
    }

    /** La misma propuesta sin una parada, con la duración rehecha (RF-8.4: "quita el museo"). */
    fun without(proposal: ItineraryProposal, place: Place): ItineraryProposal {
        val index = proposal.stops.indexOf(place)
        if (index < 0) return proposal
        return rebuild(proposal, proposal.stops - place, staysOf(proposal).filterIndexed { i, _ -> i != index })
    }

    /** Una parada pasa a otro puesto del orden: "empieza por el castillo", "la catedral al final". */
    fun moved(proposal: ItineraryProposal, place: Place, to: Int): ItineraryProposal {
        val from = proposal.stops.indexOf(place)
        if (from < 0) return proposal
        val stays = staysOf(proposal).toMutableList()
        val stops = proposal.stops.toMutableList()
        val stay = stays.removeAt(from)
        stops.removeAt(from)
        val target = to.coerceIn(0, stops.size)
        stops.add(target, place)
        stays.add(target, stay)
        return rebuild(proposal, stops, stays)
    }

    /**
     * Una parada más, donde menos rodeo suponga: se prueba en cada hueco y se
     * queda el que deja el recorrido más corto.
     */
    fun added(proposal: ItineraryProposal, place: Place): ItineraryProposal {
        if (proposal.stops.any { it.id == place.id }) return proposal
        val pace = proposal.request.pace ?: Pace.NORMAL
        val stays = staysOf(proposal)
        return (0..proposal.stops.size)
            .map { slot ->
                rebuild(
                    proposal,
                    proposal.stops.toMutableList().apply { add(slot, place) },
                    stays.toMutableList().apply { add(slot, stopMinutes(place, pace)) },
                )
            }
            .minBy { it.minutes }
    }

    /**
     * Uno armado a mano, empezando por [place]: sin petición ni perfil, solo
     * lo que el conductor elige. Sale ahora desde [from].
     */
    fun startedWith(place: Place, from: Coordinates, startMinute: Int): ItineraryProposal =
        appended(ItineraryProposal(emptyList(), 0, mealAfter = null, request = ItineraryRequest(), from = from, startMinute = startMinute), place)

    /**
     * Al final, en el orden en que se eligen: armándolo a mano, lo que se toca
     * después va después. Para reordenar está la voz ("empieza por…").
     */
    fun appended(proposal: ItineraryProposal, place: Place): ItineraryProposal {
        if (proposal.stops.any { it.id == place.id }) return proposal
        val pace = proposal.request.pace ?: Pace.NORMAL
        return rebuild(proposal, proposal.stops + place, staysOf(proposal) + stopMinutes(place, pace))
    }

    /** Más o menos tiempo en una parada: "más tiempo en el castillo". */
    fun restayed(proposal: ItineraryProposal, place: Place, factor: Double): ItineraryProposal {
        val index = proposal.stops.indexOf(place)
        if (index < 0) return proposal
        val stays = staysOf(proposal).toMutableList()
        stays[index] = (stays[index] * factor).toInt().coerceAtLeast(MIN_STAY)
        return rebuild(proposal, proposal.stops, stays)
    }

    /**
     * Rehace horas y duración con estas paradas y estancias, en este orden. La
     * comida se queda tras la misma posición, si sigue habiendo paradas.
     */
    fun rebuild(proposal: ItineraryProposal, stops: List<Place>, stays: List<Int>): ItineraryProposal {
        val mealAfter = proposal.mealAfter?.let { meal -> if (stops.isEmpty()) null else meal.coerceAtMost(stops.size - 1) }
        // Lo buscado vale mientras se coma tras la misma parada; si no, hay que buscar otra vez.
        val meal = proposal.meal.takeIf {
            mealAfter != null && stops[mealAfter].id == proposal.mealAfter?.let(proposal.stops::getOrNull)?.id
        }
        val from = proposal.from ?: return proposal.copy(stops = stops, stays = stays, mealAfter = mealAfter, meal = meal)
        var clock = proposal.startMinute
        var here = from
        val arrivals = stops.mapIndexed { index, stop ->
            clock += Phrasebook.drivingMinutes(here.distanceTo(stop.position))
            val arrival = clock
            clock += stays.getOrElse(index) { DEFAULT_STAY } + if (index == mealAfter) MEAL_MINUTES else 0
            here = stop.position
            // El rodeo para ir a comer también cuenta.
            meal?.place?.takeIf { index == mealAfter }?.let { food ->
                clock += Phrasebook.drivingMinutes(here.distanceTo(food.position))
                here = food.position
            }
            arrival
        }
        return proposal.copy(
            stops = stops,
            stays = stays,
            mealAfter = mealAfter,
            meal = meal,
            arrivals = arrivals,
            minutes = clock - proposal.startMinute,
        )
    }

    /**
     * El plan visto desde casa: se empieza en la primera parada a [minute], sin
     * contar el viaje hasta ella, que aún no se sabe desde dónde será.
     */
    fun startingAt(proposal: ItineraryProposal, minute: Int): ItineraryProposal {
        val first = proposal.stops.firstOrNull() ?: return proposal
        // Ningún trayecto se cuenta como cero: el de la primera a sí misma, que aquí no existe, se descuenta.
        val none = Phrasebook.drivingMinutes(0.0)
        val plan = rebuild(proposal.copy(from = first.position, startMinute = minute - none), proposal.stops, staysOf(proposal))
        return plan.copy(startMinute = minute, minutes = plan.minutes - none)
    }

    /** Una hora de empezar razonable: por la mañana y, si se come de camino, la que deja la comida a su hora. */
    fun usualStart(proposal: ItineraryProposal): Int {
        val meal = proposal.mealAfter?.takeIf { it in proposal.stops.indices } ?: return USUAL_START
        val plan = startingAt(proposal, 0)
        val start = LUNCH_FROM + 30 - (plan.arrivals[meal] + plan.stays[meal])
        return (start / 15 * 15).coerceIn(EARLIEST_START, LUNCH_FROM)
    }

    /**
     * Tras qué paradas se puede comer, por orden de preferencia: la prevista y,
     * por si allí no hay dónde, las que se dejan a una hora parecida.
     */
    fun mealSlots(proposal: ItineraryProposal): List<Int> {
        val planned = proposal.mealAfter ?: return emptyList()
        val others = proposal.stops.indices
            .filter { it != planned && mealShift(proposal, it) <= MEAL_SHIFT && proposal.arrivals.getOrElse(it) { LUNCH_FROM } + (proposal.stays.getOrNull(it) ?: 0) >= LUNCH_EARLIEST }
            .sortedBy { mealShift(proposal, it) }
        return listOf(planned) + others
    }

    /** Cuántos minutos se mueve la comida si se come tras [index] y no tras la parada prevista. */
    private fun mealShift(proposal: ItineraryProposal, index: Int): Int {
        val planned = proposal.mealAfter ?: return 0
        val stays = staysOf(proposal)
        // A qué hora se sale de cada una, sin contar la comida.
        fun leaves(at: Int) = (proposal.arrivals.getOrNull(at) ?: 0) + stays[at] - if (at > planned) MEAL_MINUTES else 0
        return abs(leaves(index) - leaves(planned))
    }

    /**
     * Comer donde mejor cae en la ruta: de lo encontrado cerca de cada parada
     * ([found], por su índice), lo que menos rodeo da, sin mover mucho la hora.
     * Bajar de un cerro a comer para volver a subirlo no es un buen plan. `null`
     * si no se encontró nada.
     */
    fun withBestMeal(proposal: ItineraryProposal, found: Map<Int, List<Place>>): ItineraryProposal? = found
        .filterValues { it.isNotEmpty() }
        .minByOrNull { (slot, options) -> options.minOf { detour(proposal, slot, it) } + mealShift(proposal, slot) * METERS_PER_SHIFTED_MINUTE }
        ?.let { (slot, options) -> withMeal(proposal, slot, options) }

    /** Los metros de más por ir a [food] tras la parada [after]; tras la última, ir y volver. */
    private fun detour(proposal: ItineraryProposal, after: Int, food: Place): Double {
        val stop = proposal.stops[after].position
        val next = proposal.stops.getOrNull(after + 1)?.position ?: stop
        return stop.distanceTo(food.position) + food.position.distanceTo(next) - stop.distanceTo(next)
    }

    /** Comer tras la parada [after], en lo que de [options] menos desvíe hacia la siguiente. */
    fun withMeal(proposal: ItineraryProposal, after: Int, options: List<Place>): ItineraryProposal {
        if (after !in proposal.stops.indices) return proposal
        val ordered = options.sortedBy { detour(proposal, after, it) }
        val changed = proposal.copy(mealAfter = after, meal = MealPlan(ordered.take(MEAL_OPTIONS)))
        return rebuild(changed, proposal.stops, staysOf(proposal))
    }

    /** Otra de las opciones para comer. */
    fun eatingAt(proposal: ItineraryProposal, place: Place): ItineraryProposal {
        val meal = proposal.meal?.takeIf { place in it.options } ?: return proposal
        val changed = proposal.copy(meal = MealPlan(listOf(place) + (meal.options - place)))
        return rebuild(changed, proposal.stops, staysOf(proposal))
    }

    /**
     * Lo mejor de [places] para preparar un viaje desde casa: lo editorial, y de
     * Wikipedia lo más conocido —[ranking], del más al menos— que encaja con
     * [interests]. Sin esto se elige lo más cercano al centro, aunque al lado esté
     * el Duomo. Lo conocido que no encaja va también: completa si falta. Quien no
     * pide arte no quiere dos museos pegados, que se llevan la mañana: el mejor.
     *
     * @param editorial lo de Secret World, de lo más visto a lo menos: con el
     * catálogo entero de una ciudad, también ahí se elige lo mejor.
     */
    fun highlights(places: List<Place>, ranking: List<String>, interests: Set<Interest>, editorial: List<String> = emptyList()): List<Place> {
        val rank = ranking.withIndex().associate { (index, id) -> id to index }
        val known = places.filter { it.id in rank }.sortedBy { rank.getValue(it.id) }.fold(emptyList<Place>()) { kept, place ->
            val again = Interest.ART !in interests && StopKind.of(place) == StopKind.MUSEUM &&
                kept.any { StopKind.of(it) == StopKind.MUSEUM && it.position.distanceTo(place.position) < MUSEUMS_APART_M }
            if (again) kept else kept + place
        }
        val best = (known.filter { interests.isEmpty() || matches(it, interests) }.take(HIGHLIGHTS) + known.take(HIGHLIGHTS)).mapTo(HashSet()) { it.id }
        // Varias fichas en el mismo punto son temas, no sitios: «Sunday roast», en el centro de Londres.
        val piled = places.filter { it.id !in rank }.groupingBy { it.position }.eachCount().filterValues { it >= PILED }.keys
        val seen = editorial.withIndex().associate { (index, id) -> id to index }
        val own = places.filter { it.id !in rank && it.position !in piled }.sortedBy { seen[it.id] ?: Int.MAX_VALUE }
        val ownBest = if (editorial.isEmpty()) own else own.filter { interests.isEmpty() || matches(it, interests) }.take(HIGHLIGHTS) + own.take(HIGHLIGHTS)
        ownBest.mapTo(best) { it.id }
        return places.filter { it.id in best }
    }

    /** Con parada para comer, tras la visita que termina pasada la hora; si ninguna, tras la última. Falta buscar dónde. */
    fun withLunch(proposal: ItineraryProposal): ItineraryProposal {
        if (proposal.mealAfter != null || proposal.stops.isEmpty()) return proposal
        val stays = staysOf(proposal)
        val after = proposal.arrivals.indices.firstOrNull { proposal.arrivals[it] + stays[it] >= LUNCH_FROM } ?: proposal.stops.lastIndex
        return rebuild(proposal.copy(mealAfter = after, meal = null), proposal.stops, stays)
    }

    /** Sin parar a comer. */
    fun withoutMeal(proposal: ItineraryProposal): ItineraryProposal =
        rebuild(proposal.copy(mealAfter = null, meal = null), proposal.stops, staysOf(proposal))

    /** [minutes] en una parada, dichos tal cual. */
    fun staying(proposal: ItineraryProposal, place: Place, minutes: Int): ItineraryProposal =
        rebuild(proposal, proposal.stops, staysOf(proposal).mapIndexed { i, stay -> if (proposal.stops[i].id == place.id) minutes.coerceAtLeast(MIN_STAY) else stay })

    /** Las estancias de la propuesta; si es antigua y no las trae, las de siempre. */
    private fun staysOf(proposal: ItineraryProposal): List<Int> {
        val pace = proposal.request.pace ?: Pace.NORMAL
        return proposal.stops.mapIndexed { index, stop -> proposal.stays.getOrNull(index) ?: stopMinutes(stop, pace) }
    }

    /**
     * Cuándo empieza: ahora, o el principio de la franja si aún no ha llegado.
     * "Esta tarde" dicho a las once es a partir de las dos.
     */
    fun startOf(request: ItineraryRequest, nowMinute: Int): Int {
        if (request.minutes != null) return nowMinute
        val opens = when (request.dayPart) {
            DayPart.MORNING, DayPart.FULL_DAY -> 9 * 60
            DayPart.AFTERNOON -> 14 * 60
            DayPart.EVENING -> 18 * 60
            null -> nowMinute
        }
        return maxOf(nowMinute, opens)
    }

    /**
     * Cuánto tiempo hay. Lo dicho manda; si no, la franja: la mañana hasta la
     * una, la tarde de dos a siete, la noche tres horas. Nunca menos de dos
     * horas ([MIN_MINUTES]), tampoco si se pidió menos: pedir una tarde a las
     * seis y media no es pedir veinte minutos, y en una hora no cabe un itinerario.
     */
    fun budgetMinutes(request: ItineraryRequest, nowMinute: Int): Int {
        request.minutes?.let { return it.coerceAtLeast(MIN_MINUTES) }
        val start = startOf(request, nowMinute)
        val until = when (request.dayPart) {
            DayPart.MORNING -> 13 * 60
            DayPart.AFTERNOON, DayPart.FULL_DAY -> 19 * 60
            DayPart.EVENING, null -> start + DEFAULT_MINUTES
        }
        val floor = if (request.dayPart == DayPart.FULL_DAY) 4 * 60 else MIN_MINUTES
        return (until - start).coerceAtLeast(floor)
    }

    /** Visita y narración de una parada, según qué es y el ritmo pedido. */
    fun stopMinutes(place: Place, pace: Pace): Int {
        val visit = StopKind.of(place).minutes
        val factor = when (pace) {
            Pace.RELAXED -> 1.4
            Pace.NORMAL -> 1.0
            Pace.PACKED -> 0.75
        }
        return (visit * factor).toInt() + (place.narrationSeconds + 59) / 60
    }

    /** Empezar a las dos ya es haber comido: hace falta empezar antes de la una y media. */
    private fun crossesLunch(startMinute: Int, budget: Int): Boolean =
        budget >= 3 * 60 && startMinute < LUNCH_FROM + 30 && startMinute + budget > LUNCH_FROM

    /** Tras la parada en la que el reloj pasa de la una; si nunca pasa, de las doce y media; y si tampoco, a mitad. */
    private fun mealIndex(from: Coordinates, stops: List<Place>, pace: Pace, startMinute: Int): Int {
        var late: Int? = null
        var clock = startMinute
        var here = from
        stops.forEachIndexed { index, stop ->
            clock += Phrasebook.drivingMinutes(here.distanceTo(stop.position)) + stopMinutes(stop, pace)
            here = stop.position
            if (clock >= LUNCH_FROM) return index
            if (late == null && clock >= LUNCH_FROM - 30) late = index
        }
        return late ?: ((stops.size - 1) / 2)
    }

    private fun matches(place: Place, interests: Set<Interest>): Boolean =
        interests.isNotEmpty() && PlaceKinds.interestsOf(place).any(interests::contains)

    /**
     * Cuánto vale un sitio, para elegir entre dos parecidos de distancia. Lo
     * editorial vale el doble; lo que encaja con sus gustos, más; y en
     * Wikipedia un artículo largo suele ser un sitio importante.
     */
    private fun weight(place: Place, request: ItineraryRequest): Double {
        val editorial = if (place.isFromWikipedia) 0.0 else 1.0
        val liked = PlaceKinds.interestsOf(place).count(request.interests::contains) * 0.5
        val depth = (place.summary?.length ?: 0) / 4000.0
        // Lo que nombró: quien pide castillos quiere el castillo, no "algo de historia".
        val named = if (request.mentions.isNotEmpty() && PlaceKinds.nameMentions(place, request.mentions)) 4.0 else 0.0
        return 1.0 + editorial + liked + depth.coerceAtMost(0.5) + named
    }

    private fun maxStops(pace: Pace): Int = when (pace) {
        Pace.RELAXED -> 5
        Pace.NORMAL -> NORMAL_STOPS
        Pace.PACKED -> 10
    }

    /** Entre cuántos de los más conocidos se elige: el doble de las paradas de un día. */
    private const val HIGHLIGHTS = 12
    private const val MUSEUMS_APART_M = 1_500.0
    private const val PILED = 3

    private const val USUAL_START = 10 * 60
    private const val EARLIEST_START = 8 * 60

    private const val MIN_MATCHING = 2
    /** Por muy poco tiempo que se pida, una parada no baja de esto. */
    private const val MIN_STAY = 5
    private const val DEFAULT_STAY = 30
    /** Más paradas no se recorren con gusto en una tarde, ni se recuerdan. */
    private const val NORMAL_STOPS = 6

}

/**
 * Un itinerario en marcha: las paradas y por cuál se va.
 *
 * @param index la parada a la que se está yendo, o que se está oyendo.
 */
data class Tour(val stops: List<Place>, val index: Int = 0) {
    val current: Place get() = stops[index]
    val next: Place? get() = stops.getOrNull(index + 1)
    val isLast: Boolean get() = index == stops.lastIndex

    fun advanced(): Tour? = if (isLast) null else copy(index = index + 1)
}
