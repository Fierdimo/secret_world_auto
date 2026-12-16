package com.secretworld.auto.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.secretworld.auto.core.data.PlaceCache
import com.secretworld.auto.core.data.SavedItineraries
import com.secretworld.auto.core.data.SecretWorldApi
import com.secretworld.auto.core.data.TravellerProfiles
import com.secretworld.auto.core.data.WikipediaPlaces
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.DayPart
import com.secretworld.auto.domain.Interest
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.TravellerProfile
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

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
        SecretWorldApi.create(DeviceIdentity.of(app)),
        // Desde casa interesa lo mejor de la ciudad, no lo que cae más cerca del centro.
        wikipedia = WikipediaPlaces(famous = true),
        cache = PlaceCache(app.filesDir),
        ownLanguageOnly = true,
    )
    private val meals = MealFinder(OsmPlaceSearch(areas, language))
    private val cities = CitySearch(app, language, areas)
    private val profiles = TravellerProfiles(app)

    // ------------------------------------------------------------------ lo que se pide

    /** @param hours cuánto tiempo hay; `null`, todo el día. */
    data class Form(
        val query: String = "",
        val city: City? = null,
        val hours: Int? = 3,
        val interests: Set<Interest> = emptySet(),
        val start: Int = 10 * 60,
    )

    enum class Status { IDLE, PLANNING, NOTHING, OFFLINE, NO_LOCATION }

    var form by mutableStateOf(Form())
        private set
    var suggestions by mutableStateOf<List<City>>(emptyList())
        private set
    var status by mutableStateOf(Status.IDLE)
        private set
    private var typing: Job? = null
    private var planning: Job? = null

    /** Uno nuevo, desde el principio; lo que le gusta ya se sabe de otras veces. */
    fun begin() {
        planning?.cancel()
        typing?.cancel()
        form = Form(interests = profiles.load().likes)
        suggestions = emptyList()
        status = Status.IDLE
        draft = null
    }

    fun change(next: Form) {
        form = next
    }

    fun type(query: String) {
        form = form.copy(query = query, city = null)
        status = Status.IDLE
        typing?.cancel()
        if (query.trim().length < 3) {
            suggestions = emptyList()
            return
        }
        typing = viewModelScope.launch {
            delay(TYPING_MS)
            val found = cities.find(query.trim())
            suggestions = found.orEmpty()
            if (found == null) status = Status.OFFLINE
        }
    }

    fun pick(city: City) {
        typing?.cancel()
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

    // ------------------------------------------------------------------ cerca de ti

    /** Lo que hay alrededor de donde se está, del más cercano al más lejano. */
    sealed interface Nearby {
        data object Looking : Nearby
        data object NoLocation : Nearby
        data object Offline : Nearby
        data object Nothing : Nearby
        data class Found(val me: Coordinates, val places: List<Place>, val at: Long) : Nearby
    }

    var nearby by mutableStateOf<Nearby>(Nearby.Looking)
        private set
    private var sensing: Job? = null

    fun lookNearMe() {
        // Volver al mapa poco después lo encuentra como estaba.
        (nearby as? Nearby.Found)?.let { if (System.currentTimeMillis() - it.at < FRESH_MS) return }
        sensing?.cancel()
        nearby = Nearby.Looking
        sensing = viewModelScope.launch {
            val me = locate()
            if (me == null) {
                nearby = Nearby.NoLocation
                return@launch
            }
            val places = around(me).take(NEARBY)
            nearby = when {
                places.isNotEmpty() -> Nearby.Found(me, places, System.currentTimeMillis())
                connected() -> Nearby.Nothing
                else -> Nearby.Offline
            }
        }
    }

    // ------------------------------------------------------------------ el nuevo

    var draft by mutableStateOf<SavedItinerary?>(null)
        private set

    /** El recorrido que propone Secret World con lo pedido. */
    fun propose() {
        val city = form.city ?: return
        val wanted = form
        status = Status.PLANNING
        planning?.cancel()
        planning = viewModelScope.launch {
            val found = runCatching { catalogue.nearby(city.position, language = language) }.getOrNull()
            // La ciudad se llama como la eligió: Wikipedia dice «Chelsea» o «Reino Unido» de lo que hay en Londres.
            val around = stopsOf(found, city.position).map { if (it.isFromWikipedia && city.detail != null) it.copy(city = city.name) else it }
            val places = ItineraryDesigner.highlights(around, found?.ranking.orEmpty(), wanted.interests)
            val request = ItineraryRequest(
                minutes = wanted.hours?.times(60),
                dayPart = DayPart.FULL_DAY.takeIf { wanted.hours == null },
                interests = wanted.interests,
            )
            // Lo que le gusta es lo marcado, no lo aprendido: aquí se ve y se puede quitar.
            val profile = TravellerProfile(visited = profiles.load().visited)
            val plan = ItineraryDesigner.plan(city.position, places, request, profile, wanted.start)
            if (plan.stops.isEmpty()) {
                status = if (connected()) Status.NOTHING else Status.OFFLINE
                return@launch
            }
            val fed = meals.complete(ItineraryDesigner.startingAt(plan, wanted.start))
            draft = SavedItinerary(DRAFT, 0, ItineraryDesigner.startingAt(fed, wanted.start))
            status = Status.IDLE
        }
    }

    /** Vacío, para elegir las paradas a mano. */
    fun byHand() {
        val city = form.city ?: return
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

    private var feeding: Job? = null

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
        feeding?.cancel()
        if (after.mealAfter == null || after.meal != null) return
        feeding = viewModelScope.launch {
            val fed = meals.complete(after)
            // Si mientras tanto se cambió otra cosa, esa edición ya busca por su cuenta.
            if (fed != after && current(id) == after) write(id, ItineraryDesigner.startingAt(fed, after.startMinute))
        }
    }

    fun start(id: String, minute: Int) {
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

    private fun stopsOf(found: CatalogueRepository.Result?, center: Coordinates): List<Place> =
        found?.around(center).orEmpty()
            // Como en el coche: se narra en su idioma, y la ciudad entera no es una parada.
            .filter { (it.contentLanguage == null || it.contentLanguage == language) && !PlaceKinds.isCityGuide(it) }
            .sortedBy { center.distanceTo(it.position) }

    private fun connected(): Boolean =
        getApplication<Application>().getSystemService(ConnectivityManager::class.java).activeNetwork != null

    private companion object {
        const val TYPING_MS = 350L
        const val LOCATE_MS = 8_000L
        const val FRESH_MS = 10 * 60_000L
        const val NEARBY = 40
    }
}
