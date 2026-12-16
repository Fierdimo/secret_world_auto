package com.secretworld.auto.domain

import java.text.Normalizer
import kotlin.math.pow
import kotlin.random.Random

/** La idea que une las paradas de un itinerario. Sin ella es una lista de sitios. */
enum class Theme {
    /** Lo más conocido de la ciudad. */
    ESSENTIAL,
    /** Un gran icono y lo poco visto que tiene cerca. */
    ICON,
    /** Lo que no es famoso. */
    SECRET,
    /** Todo en un mismo rincón. */
    QUARTER,
    ART, SACRED, GREEN, POWER, MYSTERY, LOCAL
}

/** Un itinerario con su idea. @param anchor el sitio alrededor del que se hizo. */
data class Experience(val theme: Theme, val anchor: Place, val proposal: ItineraryProposal)

/** Con quién se viaja. */
enum class Company { SOLO, COUPLE, CHILDREN, FRIENDS }

/**
 * Para quién es el recorrido. Lo que no se contesta no cambia nada.
 *
 * @param firstTime si es su primera vez en la ciudad: entonces, lo grande; si ya la conoce, lo demás.
 * @param easy andar poco: paradas juntas, con calma y sin cuestas ni escaleras, hasta donde lo cuentan las fichas.
 */
data class Travellers(val company: Company? = null, val firstTime: Boolean? = null, val easy: Boolean = false)

/** Lo que ya se propuso, para no repetirlo. @param stops los ids de sus paradas. */
data class PastProposal(val theme: Theme?, val stops: Set<String>)

/**
 * Propone varios itinerarios distintos para la misma petición, cada uno con un
 * hilo ([Theme]) sacado de lo que cuentan las fichas. Dos personas que piden lo
 * mismo no reciben lo mismo: se elige al azar entre lo bueno, y lo que ya se
 * propuso, se guardó o se quitó pesa menos cada vez.
 */
object Experiences {

    /**
     * @param ranking lo conocido, de más a menos; [editorial], lo de Secret World, de lo más visto a lo menos.
     * @param past lo propuesto antes; [saved], las paradas de los guardados; [dropped], lo que ha ido quitando.
     * @return hasta [count], sin paradas en común si la ciudad da para ello. Menos, o ninguno, si no queda nada nuevo.
     */
    fun propose(
        places: List<Place>,
        ranking: List<String>,
        editorial: List<String>,
        request: ItineraryRequest,
        profile: TravellerProfile,
        startMinute: Int,
        past: List<PastProposal> = emptyList(),
        saved: List<Set<String>> = emptyList(),
        dropped: Set<String> = emptySet(),
        random: Random = Random.Default,
        count: Int = 3,
        travellers: Travellers = Travellers(),
    ): List<Experience> {
        val pool = pool(places, ranking, request, profile, travellers)
        if (pool.size < MIN_STOPS) return emptyList()
        val ids = pool.mapTo(HashSet()) { it.id }
        val here = past.filter { old -> old.stops.any(ids::contains) }
        val shown = HashMap<String, Int>()
        here.forEach { old -> old.stops.forEach { shown.merge(it, 1, Int::plus) } }
        (saved + listOf(dropped)).forEach { stops -> stops.forEach { shown.merge(it, 2, Int::plus) } }
        val asked = if (travellers.easy) request.copy(pace = Pace.RELAXED) else request
        val maker = Maker(pool, ranking, editorial, asked, profile, startMinute, shown, random, travellers)

        val found = mutableListOf<Experience>()
        val first = travellers.firstTime
        val uses = here.groupingBy { it.theme }.eachCount()
        fun draw(themes: List<Theme>) = themes.sortedByDescending { theme ->
            random.nextDouble(0.5, 1.0) * maker.liking(theme) / (1 + (uses[theme] ?: 0))
        }
        // La primera, siempre con algo grande; las otras, con lo que la ciudad tenga.
        val big = when (first) {
            null -> draw(listOf(Theme.ESSENTIAL, Theme.ICON))
            true -> listOf(Theme.ESSENTIAL)
            // Lo más famoso ya lo vio.
            false -> listOf(Theme.SECRET)
        }
        val others = draw(Theme.entries - big.toSet() - setOfNotNull(Theme.ESSENTIAL.takeIf { first == false }))
        // Primero, que no se parezcan a nada de antes; si la ciudad es pequeña, que al menos no sean el mismo.
        for (alike in listOf(0.34, 0.5, 0.75)) {
            for (theme in big + others) {
                if (found.size >= count) return inOrder(found, travellers)
                if (found.any { it.theme == theme } || found.isNotEmpty() && theme in big && found.first().theme in big) continue
                repeat(TRIES) { attempt ->
                    if (found.any { it.theme == theme }) return@repeat
                    val made = maker.make(theme, found.flatMapTo(HashSet()) { e -> e.proposal.stops.map { it.id } }, short = attempt == TRIES - 1) ?: return@repeat
                    val stops = made.proposal.stops.mapTo(HashSet()) { it.id }
                    val old = here.map { it.stops } + saved + found.map { e -> e.proposal.stops.mapTo(HashSet()) { it.id } }
                    if (old.none { alike(it, stops) > alike }) found += made
                }
            }
        }
        return inOrder(found, travellers)
    }

    /** Aunque lo famoso haya costado más de encontrar, va delante, si no lo conoce ya. */
    private fun inOrder(found: List<Experience>, travellers: Travellers) =
        if (travellers.firstTime == false) found else found.sortedBy { if (it.theme == Theme.ESSENTIAL) 0 else if (it.theme == Theme.ICON) 1 else 2 }

    /** Qué parte comparten, de 0 a 1. */
    private fun alike(a: Set<String>, b: Set<String>): Double = (a intersect b).size.toDouble() / minOf(a.size, b.size).coerceAtLeast(1)

    /** Lo que puede ser una parada. Si hay de sobra de lo que pidió, solo eso. */
    private fun pool(places: List<Place>, ranking: List<String>, request: ItineraryRequest, profile: TravellerProfile, travellers: Travellers): List<Place> {
        val known = ranking.toSet()
        // Varias fichas en el mismo punto son temas, no sitios: «Sunday roast», en el centro de Londres.
        val piled = places.filter { it.id !in known }.groupingBy { it.position }.eachCount().filterValues { it >= PILED }.keys
        val all = places.distinctBy { it.id }.filter {
            it.kind == null && it.id !in profile.visited && !PlaceKinds.isCityGuide(it) && (it.id in known || it.position !in piled) &&
                PlaceKinds.interestsOf(it).none(request.avoid::contains) &&
                !(travellers.company == Company.CHILDREN && mentions(it, ADULT) >= TOO_MUCH) &&
                !(travellers.easy && plain(it.name).let { name -> STEEP.any(name::contains) })
        }
        val matching = all.filter { PlaceKinds.interestsOf(it).any(request.interests::contains) }
        return if (matching.size >= PLENTY) matching else all
    }

    private class Maker(
        private val pool: List<Place>,
        ranking: List<String>,
        editorial: List<String>,
        private val request: ItineraryRequest,
        private val profile: TravellerProfile,
        private val startMinute: Int,
        private val shown: Map<String, Int>,
        private val random: Random,
        private val travellers: Travellers,
    ) {
        private val fame = scale(ranking)
        private val views = scale(editorial)
        private val famous = ranking.filter { id -> pool.any { it.id == id } }.take(ICONS).toSet()
        private val wanted = pool.associate { it.id to if (PlaceKinds.interestsOf(it).any(request.interests::contains)) 3.0 else 1.0 }
        /** Lo primero que se enseña a quien viene por primera vez. */
        private val top = famous.take(TOP).toSet()
        private val suits = pool.associate { it.id to suits(it) }
        private val fits = Theme.entries.associateWith { theme ->
            pool.mapNotNull { place -> fit(theme, place).takeIf { it > 0 }?.let { place.id to it } }.toMap()
        }

        /** Del primero, 1, al último, 0. */
        private fun scale(ids: List<String>) = ids.withIndex().associate { (index, id) -> id to 1.0 - index.toDouble() / ids.size }

        fun liking(theme: Theme): Double {
            val company = TASTES[travellers.company]?.get(theme) ?: 1.0
            val first = if (theme != Theme.ICON) 1.0 else when (travellers.firstTime) { null -> 1.0; true -> 2.0; false -> 0.3 }
            val about = INTERESTS[theme]
            val asked = if (about == null || request.interests.isEmpty()) 1.0 else if (about.any(request.interests::contains)) 3.0 else 0.3
            return company * first * asked
        }

        /** Cuánto le va un sitio a quien viaja. */
        private fun suits(place: Place): Double {
            val kind = StopKind.of(place)
            val much = when (travellers.company) {
                Company.CHILDREN -> when (kind) {
                    StopKind.PARK, StopKind.FORTRESS, StopKind.BEACH, StopKind.MARKET, StopKind.SQUARE, StopKind.MONUMENT -> 1.5
                    StopKind.CHURCH, StopKind.MUSEUM -> 0.6
                    else -> 1.0
                }
                Company.COUPLE -> (if (kind == StopKind.PARK || kind == StopKind.VIEWPOINT || kind == StopKind.BEACH) 1.5 else 1.0) * (if (isAbout(place, LOVE)) 1.5 else 1.0)
                else -> 1.0
            }
            val steep = travellers.easy && (kind == StopKind.VIEWPOINT || isAbout(place, STEEP))
            val known = when (travellers.firstTime) {
                true -> if (place.id in top) 3.0 else 1.0
                false -> if (place.id in famous) 0.3 else 1.0
                null -> 1.0
            }
            return much * known * if (steep) 0.2 else 1.0
        }

        /** Las palabras de cada nombre que lo distinguen: las que se repiten por la ciudad («basílica») no dicen cuál es. */
        private val words = pool.associate { place -> place.id to plain(place.name).split(' ').filter { it.length >= 5 }.toSet() }
        private val common = words.values.flatten().groupingBy { it }.eachCount().filterValues { it >= COMMON }.keys
        private val squashed = pool.associate { it.id to plain(it.name).replace(" ", "") }

        /** El mismo sitio, o uno dentro de otro: «Kinkaku-ji» y «Kinkakuji» tienen cada uno su ficha. */
        private fun same(a: Place, b: Place): Boolean {
            if (a.id == b.id) return true
            val apart = a.position.distanceTo(b.position)
            if (apart < APART_M) return true
            if (apart > SAME_M) return false
            val (short, long) = listOf(squashed.getValue(a.id), squashed.getValue(b.id)).sortedBy { it.length }
            return short.length >= 7 && short in long || (words.getValue(a.id) intersect words.getValue(b.id)).any { it !in common }
        }

        private fun fit(theme: Theme, place: Place): Double = when (theme) {
            Theme.ESSENTIAL -> if (place.id in famous) 1.0 + (fame[place.id] ?: 0.0) * 2 else 0.0
            Theme.ICON, Theme.SECRET -> if (place.id in famous) 0.0 else 1.3 - (fame[place.id] ?: 0.0)
            Theme.QUARTER -> 1.0
            else -> {
                val score = mentions(place, STEMS.getValue(theme))
                if (score < ABOUT) 0.0 else 1.0 + minOf(score, 8) / 4.0
            }
        }

        private fun worth(place: Place): Double =
            (1.0 + maxOf(fame[place.id] ?: 0.0, views[place.id] ?: 0.0)) * wanted.getValue(place.id) * suits.getValue(place.id) / (1.0 + 1.5 * (shown[place.id] ?: 0))

        private fun roll(places: List<Place>, weight: (Place) -> Double): Place? {
            val weights = places.map(weight)
            var at = random.nextDouble() * weights.sum()
            return places.indices.firstOrNull { i -> at -= weights[i]; at <= 0 }?.let(places::get) ?: places.lastOrNull()
        }

        /** @param short si valen dos paradas: antes se prueba a que salgan más. */
        fun make(theme: Theme, used: Set<String>, short: Boolean): Experience? {
            // En una ciudad grande, nada en común con las otras; en una pequeña, lo menos posible.
            val taken = pool.filter { it.id in used }
            val free = if (pool.size - used.size >= PLENTY) pool.filter { place -> taken.none { same(it, place) } } else pool
            fun spare(place: Place) = if (place.id in used) 0.15 else 1.0
            val fit = fits.getValue(theme)
            val members = free.filter { it.id in fit }
            val heads = if (theme == Theme.ICON) free.filter { it.id in famous } else members
            val anchor = roll(heads) { (fit[it.id] ?: 1.0) * worth(it).pow(3) * spare(it) } ?: return null

            val near = theme == Theme.QUARTER || travellers.easy
            // Si de otro modo no sale nada, andar poco es hasta el doble.
            val reach = if (near) QUARTER_M * (if (short && travellers.easy) 2 else 1) else if (travellers.company == Company.CHILDREN) CHILDREN_M else REACH_M
            val step = if (near) 250.0 else 700.0
            val chosen = mutableListOf(anchor)
            fun grow(from: List<Place>, upTo: Int) {
                val left = from.filter { anchor.position.distanceTo(it.position) <= reach }.associateWithTo(LinkedHashMap()) { (fit[it.id] ?: 0.5) * worth(it) * spare(it) * random.nextDouble(0.5, 1.0) }
                while (chosen.size < upTo) {
                    left.keys.removeAll { place -> chosen.any { same(it, place) } }
                    val next = left.maxByOrNull { (place, value) -> value / (1 + chosen.minOf { it.position.distanceTo(place.position) } / step) }?.key ?: return
                    chosen += next
                }
            }
            grow(members, CANDIDATES)
            val own = chosen.size
            if (own < MIN_STOPS) return null
            // Con pocos que encajan, alguno de camino: los del hilo siguen siendo los más.
            if (own < CANDIDATES && theme in STEMS) grow(free.filter { it.id !in fit }, own + own / 2)

            val plan = chosen.mapNotNull { first ->
                ItineraryDesigner.plan(first.position, chosen, request.copy(interests = emptySet(), avoid = emptySet()), TravellerProfile(visited = profile.visited), startMinute)
                    .takeIf { plan -> enough(plan, short) && (!travellers.easy || travel(plan) <= EASY_M) && plan.stops.any { it.id == anchor.id } }
            }.maxWithOrNull(compareBy({ it.stops.size }, { -travel(it) })) ?: return null
            if (theme in STEMS && plan.stops.count { it.id in fit } * 2 <= plan.stops.size) return null
            return Experience(theme, anchor, plan.copy(request = request))
        }

        private val budget = ItineraryDesigner.budgetMinutes(request, startMinute)

        /** Tres paradas, o dos que ya llenan el tiempo: dos museos son una tarde. */
        private fun enough(plan: ItineraryProposal, short: Boolean) =
            plan.stops.size >= MIN_STOPS || short && plan.stops.size == 2 && plan.minutes >= budget * 0.6

        private fun travel(plan: ItineraryProposal) = plan.stops.zipWithNext { a, b -> a.position.distanceTo(b.position) }.sum()
    }

    /** Cuánto se habla de algo en una ficha. En el nombre cuenta más. */
    private fun mentions(place: Place, stems: List<String>): Int {
        val name = plain(place.name)
        val text = plain(place.summary.orEmpty())
        return stems.count { it in name } * 3 + stems.sumOf { stem -> text.split(stem).size - 1 }
    }

    /** De pasada no basta: o se llama así, o se habla de ello. */
    private fun isAbout(place: Place, stems: List<String>) = mentions(place, stems) >= ABOUT

    private fun plain(text: String): String =
        " " + Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("") + " "

    /** Menos no es un recorrido. */
    private const val MIN_STOPS = 3
    /** Cuántos se juntan antes de ver los que caben en el tiempo. */
    private const val CANDIDATES = 9
    private const val ICONS = 12
    /** Con tantos hay para elegir sin repetir. */
    private const val PLENTY = 24
    private const val TRIES = 6
    private const val PILED = 3
    /** Lo que está a la puerta de otro no es otra parada. */
    private const val APART_M = 110.0
    private const val SAME_M = 700.0
    /** En cuántos nombres tiene que salir una palabra para no distinguir a ninguno. */
    private const val COMMON = 5
    private const val REACH_M = 3_500.0
    private const val QUARTER_M = 700.0
    private const val CHILDREN_M = 1_500.0
    /** De parada en parada, en total, cuando se anda poco. */
    private const val EASY_M = 1_800.0
    private const val TOP = 5
    private const val ABOUT = 2
    private const val TOO_MUCH = 3

    /** Qué ideas le van a cada compañía: más de 1, más a menudo. */
    private val TASTES: Map<Company, Map<Theme, Double>> = mapOf(
        Company.SOLO to mapOf(Theme.SECRET to 1.5, Theme.ART to 1.4, Theme.QUARTER to 1.4, Theme.LOCAL to 1.3),
        Company.COUPLE to mapOf(Theme.GREEN to 1.8, Theme.LOCAL to 1.5, Theme.ART to 1.3, Theme.POWER to 0.7),
        Company.CHILDREN to mapOf(Theme.GREEN to 2.5, Theme.MYSTERY to 2.0, Theme.LOCAL to 1.5, Theme.ART to 0.4, Theme.SACRED to 0.3),
        Company.FRIENDS to mapOf(Theme.LOCAL to 2.2, Theme.MYSTERY to 1.6, Theme.SACRED to 0.6),
    )

    /** Lo que no se le cuenta a un niño. */
    private val ADULT = listOf(
        "burdel", "prostitu", "prostibul", "erotic", "sexual", "orgia", "violacion", "tortur", "descuartiz", "decapit",
        "brothel", "orgy", "orgies", "rape", "dismember", "behead", "bordell", "lupanar", "stupr",
        "horror", "espeluzn", "esquelet", "huesos", "calavera", "cadaver", "creepy", "gruesome", "skelet", "skull", "bones", "corpse", "orrore", "orrori", "scheletr", "teschi", "cadaveri",
    ).map { " $it" }

    private val LOVE = listOf("amor", "amante", "enamora", "romantic", "novios", "love ", "lover", "beloved", "amore", "innamora").map { " $it" }

    /** Lo que suele ser subir, bajar o agacharse. */
    private val STEEP = listOf(
        "escalera", "escalinata", "escalones", "peldano", "cuesta", "subterrane", "catacumba", "cripta", "campanario",
        "stairs", "staircase", "steps ", "climb", "uphill", "underground", "catacomb", "crypt", "bell tower",
        "scala ", "scale ", "scalinata", "gradini", "salita", "sotterrane", "cripta", "campanile",
    ).distinct().map { " $it" }

    private val INTERESTS = mapOf(
        Theme.ART to setOf(Interest.ART), Theme.SACRED to setOf(Interest.RELIGION), Theme.GREEN to setOf(Interest.NATURE),
        Theme.POWER to setOf(Interest.HISTORY), Theme.MYSTERY to setOf(Interest.HISTORY),
        Theme.LOCAL to setOf(Interest.CITY), Theme.QUARTER to setOf(Interest.CITY),
    )

    /** Cómo empieza lo que cuentan las fichas de cada hilo, en los tres idiomas y sin acentos. */
    private val STEMS: Map<Theme, List<String>> = mapOf(
        Theme.ART to listOf(
            "pintor", "pintura", "escultor", "escultura", "obra maestra", "caravaggio", "bernini", "artista", "mosaico", "museo de arte", "galeria",
            "painter", "painting", "sculpt", "masterpiece", "artist", "mosaic", "gallery", "fresco",
            "pittor", "pittura", "dipint", "scultor", "scultura", "capolavoro", "galleria", "affresc",
        ),
        Theme.SACRED to listOf(
            "iglesia", "basilica", "catedral", "capilla", "convento", "monasterio", "templo", "santuario", "reliquia",
            "church", "cathedral", "chapel", "monastery", "temple", "shrine", "relic", "abbey",
            "chiesa", "cattedrale", "cappella", "monastero", "tempio",
        ),
        Theme.GREEN to listOf(
            "jardin", "parque", "fuente", "lago ", "bosque", "mirador", "playa", "bahia",
            "garden", "park ", "fountain", "lake", "forest", "viewpoint", "beach",
            "giardin", "parco", "fontana", "bosco", "belvedere", "spiaggia",
        ),
        Theme.POWER to listOf(
            "emperador", "reina ", "rey ", "reyes ", "conspira", "asesin", "traicion", "batalla", "ejecu", "prision", "carcel", "guerra", "conquist", "fortaleza", "muralla",
            "emperor", "monarch", "conspir", "murder", "betray", "battle", "execut", "prison", "war ", "conquer", "fortress",
            "imperator", "regina", "re ", "congiur", "assassin", "tradiment", "battaglia", "prigion", "guerra", "fortezza",
        ),
        Theme.MYSTERY to listOf(
            "leyenda", "fantasma", "misteri", "maldicion", "embruj", "diablo", "demonio", "enigma", "magia", "subterrane", "cripta", "catacumba", "tumba", "infierno", "ocult",
            "legend", "ghost", "myster", "curse", "haunted", "devil", "underground", "crypt", "catacomb", "tomb", "hidden",
            "leggenda", "mistero", "maledizion", "diavolo", "sotterrane", "catacomb", "tomba", "nascost",
        ),
        Theme.LOCAL to listOf(
            "cafe ", "taberna", "mercado", "chocolate", "cerveza", "vino ", "tienda", "artesan", "taller", "libreria", "barrio", "pelicula", "cine ", "novela", "escritor",
            "coffee", "tavern", "pub ", "market", "beer", "wine", "shop", "craft", "workshop", "bookshop", "neighbo", "film", "novel", "writer",
            "caffe", "taverna", "mercato", "cioccolat", "birra", "bottega", "artigian", "quartiere", "romanzo", "scrittor",
        ),
    ).mapValues { (_, stems) -> stems.distinct().map { " $it" } }
}
