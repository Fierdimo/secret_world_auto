package com.secretworld.auto.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.City
import com.secretworld.auto.core.data.CitySearch
import com.secretworld.auto.core.data.DeviceIdentity
import com.secretworld.auto.core.data.MealFinder
import com.secretworld.auto.core.data.NominatimAreas
import com.secretworld.auto.core.data.OsmPlaceSearch
import com.secretworld.auto.core.data.OsmRouter
import com.secretworld.auto.core.data.PlaceCache
import com.secretworld.auto.core.data.Proposals
import com.secretworld.auto.core.data.SavedItineraries
import com.secretworld.auto.core.data.SecretWorldApi
import com.secretworld.auto.core.data.TravellerProfiles
import com.secretworld.auto.core.data.WikipediaPlaces
import com.secretworld.auto.domain.Company
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.DayPart
import com.secretworld.auto.domain.Experience
import com.secretworld.auto.domain.Interest
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.TravellerProfile
import com.secretworld.auto.domain.Travellers
import com.secretworld.auto.domain.VoiceLanguage
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** El id del que se está creando, hasta que se guarda. */
internal const val DRAFT = "draft"

/**
 * Armar y cambiar itinerarios en el teléfono, con el mismo motor que el coche:
 * el mismo catálogo, el mismo [ItineraryDesigner] y los mismos guardados. Uno
 * guardado se cambia al momento, como en el coche; uno nuevo se queda en [draft]
 * hasta que se guarda.
 */
internal class PlanModel(app: Application) : AndroidViewModel(app) {

    val store = SavedItineraries(app)
    private val language = VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH
    private val areas = NominatimAreas()
    private val catalogue = CatalogueRepository(
        // El catálogo entero de una ciudad tarda más que lo de alrededor.
        SecretWorldApi.create(DeviceIdentity.of(app), readSeconds = 30),
        // Desde casa interesa lo mejor de la ciudad, no lo que cae más cerca del centro.
        wikipedia = WikipediaPlaces(famous = true),
        cache = PlaceCache(app.filesDir),
        ownLanguageOnly = true,
        everything = true,
    )
    private val meals = MealFinder(OsmPlaceSearch(areas, language))
    private val cities = CitySearch(app, language, areas)
    private val profiles = TravellerProfiles(app)
    /** Lo que Gemma lee en las fichas, si está. */
    val reading = Reading(app, viewModelScope, language)

    // ------------------------------------------------------------------ la ruta

    /** Por dónde se va de una parada a otra. @param byStreets si no, algún tramo va en línea recta porque no hubo red. */
    class Road(val points: List<Coordinates>, val byStreets: Boolean)

    private val router = OsmRouter()
    /** Los tramos ya pedidos: cambiar una parada solo pide los suyos. */
    private val legs = HashMap<Pair<Coordinates, Coordinates>, List<Coordinates>>()

    /** La ruta por calles, en orden, como en el coche. */
    suspend fun road(stops: List<Place>): Road = coroutineScope {
        val parts = stops.zipWithNext { from, to ->
            async {
                val key = from.position to to.position
                legs[key] ?: router.route(from.position, to)?.points?.also { legs[key] = it }
            }
        }.awaitAll()
        val points = parts.flatMapIndexed { index, part -> part ?: listOf(stops[index].position, stops[index + 1].position) }
        Road(points, byStreets = null !in parts)
    }

    // ------------------------------------------------------------------ lo que se pide

    /**
     * @param hours cuánto tiempo hay; `null`, todo el día.
     * @param firstTime si es su primera vez en [city]; `null`, no lo ha dicho.
     * @param easy andar poco.
     */
    data class Form(
        val query: String = "",
        val city: City? = null,
        val hours: Int? = 3,
        val interests: Set<Interest> = emptySet(),
        val start: Int = 10 * 60,
        val company: Company? = null,
        val firstTime: Boolean? = null,
        val easy: Boolean = false,
    )

    enum class Status { IDLE, PLANNING, READY, EXHAUSTED, NOTHING, OFFLINE, NO_LOCATION }

    var form by mutableStateOf(Form())
        private set
    var suggestions by mutableStateOf<List<City>>(emptyList())
        private set
    /** Se está buscando la ciudad escrita. */
    var searching by mutableStateOf(false)
        private set
    var status by mutableStateOf(Status.IDLE)
        private set
    private var typing: Job? = null
    private var planning: Job? = null

    /** Uno nuevo, desde el principio; lo que le gusta ya se sabe de otras veces. */
    fun begin() {
        planning?.cancel()
        typing?.cancel()
        searching = false
        form = profiles.load().let { Form(interests = it.likes, company = it.company, easy = it.easy) }
        reading.prepare()
        suggestions = emptyList()
        status = Status.IDLE
        draft = null
        options = null
        exhausted = false
    }

    fun change(next: Form) {
        form = next
    }

    fun type(query: String) {
        form = form.copy(query = query, city = null, firstTime = null)
        status = Status.IDLE
        typing?.cancel()
        searching = query.trim().length >= 3
        if (!searching) {
            suggestions = emptyList()
            return
        }
        typing = viewModelScope.launch {
            delay(TYPING_MS)
            val found = cities.find(query.trim()) { suggestions = it }
            searching = false
            suggestions = found.orEmpty()
            if (found == null) status = Status.OFFLINE
        }
    }

    fun pick(city: City) {
        typing?.cancel()
        searching = false
        form = form.copy(query = city.name, city = city)
        suggestions = emptyList()
        status = Status.IDLE
    }

    val canLocate: Boolean
        get() = getApplication<Application>().checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Donde está ahora: el que lo arma en el hotel. [name], cómo se llama eso en pantalla. */
    fun here(name: String) {
        typing?.cancel()
        typing = viewModelScope.launch {
            val at = locate()
            if (at == null) status = Status.NO_LOCATION else pick(City(name, null, at))
        }
    }

    @SuppressLint("MissingPermission") // Solo se ofrece con permiso: [canLocate].
    private suspend fun locate(): Coordinates? {
        if (!canLocate) return null
        val app = getApplication<Application>()
        val manager = app.getSystemService(LocationManager::class.java)
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < FRESH_MS) return Coordinates(last.latitude, last.longitude)
        // La red contesta antes; si no sabe, el GPS.
        val now: Location? = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter(providers::contains).firstNotNullOfOrNull { provider ->
            withTimeoutOrNull(LOCATE_MS) {
                suspendCancellableCoroutine<Location?> { waiting ->
                    runCatching {
                        LocationManagerCompat.getCurrentLocation(manager, provider, null as android.os.CancellationSignal?, app.mainExecutor) { fix -> if (waiting.isActive) waiting.resume(fix) }
                    }.onFailure { if (waiting.isActive) waiting.resume(null) }
                }
            }
        }
        return (now ?: last)?.let { Coordinates(it.latitude, it.longitude) }
    }

    // ------------------------------------------------------------------ explorar

    /** Lo que hay en un sitio: alrededor de donde se está, o lo mejor de una ciudad. */
    sealed interface Around {
        data object Looking : Around
        data object NoLocation : Around
        data object Offline : Around
        data object Nothing : Around

        /**
         * @param here si [center] es donde se está, y no el centro de una ciudad.
         * @param km hasta dónde se ha mirado.
         * @param places del más cercano a [center] al más lejano.
         * @param best los mismos, del más conocido al menos: sus puestos en [places].
         * @param more si falta lo de Secret World, que tarda más que Wikipedia.
         */
        data class Found(
            val center: Coordinates,
            val here: Boolean,
            val km: Int,
            val places: List<Place>,
            val best: List<Int>,
            val more: Boolean,
            val at: Long,
        ) : Around
    }

    /** La ciudad que se mira en el mapa; `null`, donde se está. */
    var exploring by mutableStateOf<City?>(null)
        private set
    var around by mutableStateOf<Around>(Around.Looking)
        private set
    private var sensing: Job? = null
    /** El sitio elegido en el mapa: al volver de un itinerario, sigue en él. */
    var chosen by mutableStateOf<String?>(null)

    private val prefs = app.getSharedPreferences("map", Application.MODE_PRIVATE)
    /** Hasta qué distancia se mira en el mapa, en kilómetros. */
    var radiusKm by mutableStateOf(prefs.getInt(RADIUS, DEFAULT_RADIUS_KM))
        private set

    fun reach(km: Int) {
        if (km == radiusKm) return
        radiusKm = km
        prefs.edit { putInt(RADIUS, km) }
        around = Around.Looking
        explore(exploring)
    }

    /** Si Android cerró la app por detrás, ya no se sabe de qué ciudad era el mapa: el de donde se está. */
    fun resumeExploring() {
        if (sensing == null) explore(exploring)
    }

    fun explore(city: City?) {
        // Volver al mapa poco después lo encuentra como estaba.
        (around as? Around.Found)?.let { if (city == exploring && System.currentTimeMillis() - it.at < FRESH_MS) return }
        exploring = city
        chosen = null
        sensing?.cancel()
        around = Around.Looking
        sensing = viewModelScope.launch {
            val center = city?.position ?: locate()
            if (center == null) {
                around = Around.NoLocation
                return@launch
            }
            val km = radiusKm
            val started = SystemClock.elapsedRealtime()
            fun shown(found: CatalogueRepository.Result?, more: Boolean): Around.Found? {
                val near = stopsOf(found, center, km)
                if (found == null || near.isEmpty()) return null
                // Si no caben todos, los mejores; en la lista, siempre por distancia.
                val best = bestFirst(near, found).take(SHOWN)
                val kept = best.map { it.id }.toSet()
                val places = near.filter { it.id in kept }
                val at = places.withIndex().associate { (index, place) -> place.id to index }
                return Around.Found(center, city == null, km, places, best.map { at.getValue(it.id) }, more, System.currentTimeMillis())
            }
            val found = runCatching {
                catalogue.nearby(center, km, language) { early ->
                    Log.i(TAG, "de momento, ${early.places.size} en ${SystemClock.elapsedRealtime() - started} ms")
                    shown(early, more = true)?.let { around = it }
                }
            }.getOrNull()
            val all = shown(found, more = false)
            Log.i(TAG, "todo, ${all?.places?.size ?: 0} en ${SystemClock.elapsedRealtime() - started} ms")
            around = when {
                all != null -> all
                connected() -> Around.Nothing
                else -> Around.Offline
            }
        }
    }

    /** Una de lo más conocido y una de lo más visto en Secret World, por turnos; detrás, el resto. */
    private fun bestFirst(near: List<Place>, found: CatalogueRepository.Result): List<Place> {
        val own = found.editorial - found.ranking.toSet()
        val order = (0 until maxOf(found.ranking.size, own.size)).flatMap { listOfNotNull(found.ranking.getOrNull(it), own.getOrNull(it)) }
        val rank = order.withIndex().associate { (index, id) -> id to index }
        return near.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    // ------------------------------------------------------------------ el nuevo

    var draft by mutableStateOf<SavedItinerary?>(null)
        private set

    /** Si el nuevo se ha cambiado: salir sin guardarlo perdería algo. */
    var touched by mutableStateOf(false)
        private set

    /** @param round cada vez que se piden otros, uno más. */
    class Options(val round: Int, val all: List<Proposals.Route>)

    /** Los recorridos que se proponen, para elegir. */
    var options by mutableStateOf<Options?>(null)
        private set
    /** No queda ninguno que no se haya propuesto ya. */
    var exhausted by mutableStateOf(false)
        private set
    private val proposals = Proposals(app)

    /** Cómo va la búsqueda. @param places los encontrados hasta ahora. @param photo uno de los más conocidos. */
    class Search(val places: Int = 0, val photo: Place? = null)

    var search by mutableStateOf(Search())
        private set

    /** Varios recorridos distintos con lo pedido, que no se hayan propuesto antes. */
    fun suggest() {
        val city = form.city ?: return
        status = Status.PLANNING
        search = Search()
        planning?.cancel()
        // Con quién viaja y si anda poco no cambia de una ciudad a otra: la próxima vez ya está puesto.
        profiles.update { it.copy(company = form.company, easy = form.easy) }
        planning = viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            val (found, made) = make(city)
            delay(SEARCHING_MS - (SystemClock.elapsedRealtime() - started))
            exhausted = false
            if (made.isNotEmpty()) options = Options((options?.round ?: 0) + 1, made)
            status = when {
                made.isNotEmpty() -> Status.READY
                found >= A_FEW -> Status.EXHAUSTED
                connected() -> Status.NOTHING
                else -> Status.OFFLINE
            }
        }
    }

    /** Se están buscando otros. */
    var renewing by mutableStateOf(false)
        private set

    /** Otros, en lugar de los que se ven. */
    fun suggestMore() {
        val city = form.city ?: return
        if (planning?.isActive == true) return
        renewing = true
        planning = viewModelScope.launch {
            try {
                val started = SystemClock.elapsedRealtime()
                val (_, made) = make(city)
                // Con todo ya en el teléfono sale al instante: que dé tiempo a ver que son otros.
                delay(RENEWING_MS - (SystemClock.elapsedRealtime() - started))
                if (made.isEmpty()) exhausted = true else options = Options((options?.round ?: 0) + 1, made)
            } finally {
                renewing = false
            }
        }
    }

    /** Ya se ven. */
    fun seen() {
        if (status == Status.READY) status = Status.IDLE
    }

    /** @return cuántos sitios hay y los recorridos hechos con ellos. */
    private suspend fun make(city: City): Pair<Int, List<Proposals.Route>> {
        val wanted = form
        // Sin salir de la ciudad.
        fun seen(found: CatalogueRepository.Result) {
            val places = stopsOf(found, city.position)
            val famous = found.ranking.asSequence().mapNotNull { id -> places.firstOrNull { it.id == id && it.imageUrl != null } }.firstOrNull()
            search = Search(places.size, search.photo ?: famous)
        }
        val found = runCatching { catalogue.nearby(city.position, CITY_KM, language, ::seen) }.getOrNull()
        found?.let(::seen)
        // La ciudad se llama como la eligió: de lo que hay en Londres se dice también «Chelsea» o «Reino Unido».
        val places = stopsOf(found, city.position).map { if (city.detail != null) it.copy(city = city.name) else it }
        val request = ItineraryRequest(
            minutes = wanted.hours?.times(60),
            dayPart = DayPart.FULL_DAY.takeIf { wanted.hours == null },
            interests = wanted.interests,
        )
        val unfit = if (wanted.company == Company.CHILDREN) reading.unfit() else emptySet()
        val made = withContext(Dispatchers.Default) {
            proposals.propose(
                places, found, request,
                // Lo que le gusta es lo marcado, no lo aprendido: aquí se ve y se puede quitar.
                TravellerProfile(visited = profiles.load().visited + unfit), wanted.start,
                saved = store.planned().map { trip -> trip.proposal.stops.mapTo(HashSet()) { it.id } },
                travellers = Travellers(wanted.company, wanted.firstTime, wanted.easy),
            )
        }
        return places.size to made
    }

    /** Con Gemma: lo que no es para niños, fuera, y el dato curioso del sitio de cada foto. */
    suspend fun study() {
        val shown = options ?: return
        // De uno en uno: el primero está entero mientras se leen los demás.
        for (option in shown.all) {
            val (_, anchor, plan) = option.experience
            if (form.company == Company.CHILDREN) plan.stops.forEach { if (reading.unfit(it)) leaveOut(it) }
            if (options?.all.orEmpty().any { it.experience.anchor.id == anchor.id }) reading.learn(listOf(anchor))
        }
        if (options?.all?.isEmpty() == true) suggestMore()
    }

    /** Un recorrido sin esa parada; si era la suya, o se queda en nada, ya no se propone. */
    private fun leaveOut(stop: Place) {
        val shown = options ?: return
        options = Options(shown.round, shown.all.mapNotNull { option ->
            val (theme, anchor, plan) = option.experience
            when {
                plan.stops.none { it.id == stop.id } -> option
                anchor.id == stop.id || plan.stops.size <= 2 -> null
                else -> Proposals.Route(Experience(theme, anchor, ItineraryDesigner.without(plan, stop)), option.turn)
            }
        })
    }

    override fun onCleared() = reading.close()

    /** El elegido, para verlo, cambiarlo o guardarlo; mientras, se busca dónde comer. */
    fun choose(option: Proposals.Route, title: String) {
        val start = form.start
        touched = false
        draft = SavedItinerary(DRAFT, 0, ItineraryDesigner.startingAt(option.experience.proposal, start).copy(title = title))
        feed(DRAFT)
    }

    /**
     * «Entra en Londres»: la ciudad por su nombre, la primera que da el buscador,
     * que es la más conocida. Salvo si una de las que salen es donde se está:
     * desde Cartagena de Colombia, «Cartagena» es esa y no la de España. Con el
     * país dicho, «Cartagena Colombia», la que da el buscador.
     */
    fun findCity(name: String, then: (City?) -> Unit) {
        viewModelScope.launch {
            val found = runCatching { cities.find(name) }.getOrNull().orEmpty()
            val here = if (found.size > 1 && !name.trim().contains(' ')) locate() else null
            val mine = here?.let { at -> found.filter { at.distanceTo(it.position) < HOME_CITY_METERS }.minByOrNull { at.distanceTo(it.position) } }
            val city = mine ?: found.firstOrNull()
            Log.i(TAG, "ciudad «$name»: ${city?.let { "${it.name} (${it.detail}) en ${it.position}" }} de ${found.size}")
            then(city)
        }
    }


    /** Uno propuesto de viva voz, a la vista antes de guardarlo. */
    fun showSpoken(proposal: ItineraryProposal) {
        touched = false
        draft = SavedItinerary(DRAFT, 0, proposal)
    }

    /** Vacío, para elegir las paradas a mano. */
    fun byHand() {
        val city = form.city ?: return
        touched = false
        draft = SavedItinerary(
            DRAFT, 0,
            ItineraryProposal(emptyList(), 0, mealAfter = null, request = ItineraryRequest(), from = city.position, startMinute = form.start),
        )
    }

    /** Deja de buscar, si se vuelve atrás a medias. */
    fun cancel() {
        planning?.cancel()
        status = Status.IDLE
    }

    /** El nuevo, guardado: ya está también en el coche. */
    fun keep() {
        val plan = draft?.proposal ?: return
        store.save(store.newId(), plan, plan.startMinute)
        if (form.interests.isNotEmpty()) profiles.update { it.learn(ItineraryRequest(interests = form.interests)) }
        draft = null
    }

    fun discard() {
        draft = null
    }

    // ------------------------------------------------------------------ cambiarlo

    /** Buscando dónde comer, uno por itinerario: cambiar otro no lo corta. */
    private val feeding = HashMap<String, Job>()

    private fun current(id: String): ItineraryProposal? =
        if (id == DRAFT) draft?.proposal else store.planned().firstOrNull { it.id == id }?.proposal

    private fun write(id: String, plan: ItineraryProposal) {
        if (id == DRAFT) draft = draft?.copy(proposal = plan) else store.save(id, plan, plan.startMinute)
    }

    /** Un cambio en las paradas o en la comida; si hay que buscar otra vez dónde comer, se busca. */
    fun edit(id: String, change: (ItineraryProposal) -> ItineraryProposal) {
        val before = current(id) ?: return
        val after = ItineraryDesigner.startingAt(change(before), before.startMinute)
        if (after == before) return
        write(id, after)
        if (id == DRAFT) {
            touched = true
            // Lo que quita de una propuesta no le interesaba: saldrá menos.
            if (after.title != null) (before.stops - after.stops.toSet()).mapTo(HashSet()) { it.id }.takeIf { it.isNotEmpty() }?.let(proposals::drop)
        }
        feed(id)
    }

    /** Busca dónde comer, si toca y aún no se sabe. */
    private fun feed(id: String) {
        feeding.remove(id)?.cancel()
        val after = current(id) ?: return
        if (after.mealAfter == null || after.meal != null) return
        feeding[id] = viewModelScope.launch {
            val fed = meals.complete(after)
            // Si mientras tanto se cambió otra cosa, esa edición ya busca por su cuenta.
            if (fed != after && current(id) == after) write(id, ItineraryDesigner.startingAt(fed, after.startMinute))
        }
    }

    /** Uno nuevo que empieza en un sitio del mapa, ya guardado: se sigue mirando y se le añaden más. */
    fun startWith(place: Place): String {
        val stop = named(place)
        val id = store.newId()
        store.save(id, ItineraryDesigner.startedWith(stop, stop.position, Form().start), Form().start)
        return id
    }

    /** Un sitio del mapa en un itinerario guardado, donde menos rodeo dé; si ya estaba, se quita. */
    fun toggle(id: String, place: Place) = edit(id) { plan ->
        val there = plan.stops.firstOrNull { it.id == place.id }
        when {
            there == null -> {
                val stop = named(place)
                // La primera sigue siéndolo: es la que le da nombre.
                ItineraryDesigner.added(plan, stop).let { if (it.stops.first().id == stop.id) ItineraryDesigner.moved(it, stop, 1) else it }
            }
            // Sin paradas no se puede quedar: para eso está borrarlo.
            plan.stops.size > 1 -> ItineraryDesigner.without(plan, there)
            else -> plan
        }
    }

    /** En la ciudad que se mira, con el nombre con que se eligió: de lo de Londres se dice también «Chelsea». */
    private fun named(place: Place): Place {
        val city = exploring?.takeIf { it.detail != null && it.position.distanceTo(place.position) < CITY_KM * 1_000 }
        return if (city == null) place else place.copy(city = city.name)
    }

    fun start(id: String, minute: Int) {
        if (id == DRAFT) touched = true
        if (id == DRAFT) draft = draft?.let { it.copy(proposal = ItineraryDesigner.startingAt(it.proposal, minute).copy(startMinute = minute)) }
        else store.setStart(id, minute)
    }

    // ------------------------------------------------------------------ qué añadir

    /** Lo que se puede añadir; `null` mientras se busca. */
    var candidates by mutableStateOf<List<Place>?>(null)
        private set
    /** Lo que encaja con lo escrito y no está en el catálogo. */
    var extra by mutableStateOf<List<Place>>(emptyList())
        private set
    private var looking: Job? = null

    fun lookAround(center: Coordinates) {
        candidates = null
        extra = emptyList()
        viewModelScope.launch { candidates = around(center) }
    }

    /** Un sitio por su nombre, en la ciudad: no todo está en el catálogo. */
    fun lookFor(query: String, center: Coordinates) {
        looking?.cancel()
        extra = emptyList()
        if (query.trim().length < 3) return
        looking = viewModelScope.launch {
            delay(TYPING_MS)
            extra = areas.find(query.trim(), center, within = null, language = language).distinctBy { it.name.lowercase() }
        }
    }

    private suspend fun around(center: Coordinates): List<Place> =
        stopsOf(runCatching { catalogue.nearby(center, language = language) }.getOrNull(), center)

    private fun stopsOf(found: CatalogueRepository.Result?, center: Coordinates, km: Int = DEFAULT_RADIUS_KM): List<Place> =
        found?.around(center, km * 1_000.0).orEmpty()
            // Como en el coche: se narra en su idioma, y la ciudad entera no es una parada.
            .filter { (it.contentLanguage == null || it.contentLanguage == language) && !PlaceKinds.isCityGuide(it) }
            .sortedBy { center.distanceTo(it.position) }

    private fun connected(): Boolean =
        getApplication<Application>().getSystemService(ConnectivityManager::class.java).activeNetwork != null

    companion object {
        /** Los mismos pasos que en la app de Secret World. */
        val RADII_KM = com.secretworld.auto.domain.RadiusRequests.STEPS
        private const val DEFAULT_RADIUS_KM = 50
        private const val TAG = "SWExplore"
        private const val RADIUS = "radius_km"
        /** Un recorrido no sale de la ciudad. */
        private const val CITY_KM = 8
        /** Con menos sitios no hay recorrido que hacer. */
        private const val A_FEW = 3
        private const val RENEWING_MS = 800L
        /** Lo mínimo que se ve la búsqueda: menos es un parpadeo. */
        private const val SEARCHING_MS = 1_200L
        private const val TYPING_MS = 350L
        private const val LOCATE_MS = 8_000L
        private const val FRESH_MS = 10 * 60_000L
        private const val SHOWN = 300
        /** Una ciudad que sale al buscar y está a menos de esto es la de uno. */
        private const val HOME_CITY_METERS = 60_000.0
    }
}
