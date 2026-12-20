package com.secretworld.auto.feature.car

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.MealFinder
import com.secretworld.auto.core.data.NominatimAreas
import com.secretworld.auto.core.data.OsmPlaceSearch
import com.secretworld.auto.core.data.PlaceNotes
import com.secretworld.auto.core.data.Proposals
import com.secretworld.auto.core.data.SavedItineraries
import com.secretworld.auto.core.data.TourStore
import com.secretworld.auto.core.data.TravellerProfiles
import com.secretworld.auto.domain.Company
import com.secretworld.auto.domain.ConversationMemory
import com.secretworld.auto.domain.Area
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryConversation
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryEdit
import com.secretworld.auto.domain.ItineraryLibrary
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.ItineraryRequests
import com.secretworld.auto.domain.OnTheWay
import com.secretworld.auto.domain.Phrasebook
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.Tour
import com.secretworld.auto.domain.Travellers
import com.secretworld.auto.domain.VoiceCommand
import com.secretworld.auto.domain.VoiceGrammar
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

/**
 * Los itinerarios en el coche: lo mismo que en Pleos —pedirlo, que pregunte lo
 * que falta, la propuesta, guardarlo o empezarlo, y el recorrido parada a
 * parada—, con la voz por delante. La pantalla del coche solo acompaña: el
 * conductor no lee listas.
 *
 * Las decisiones son del dominio ([ItineraryConversation], [ItineraryDesigner],
 * [ItineraryLibrary]) y las frases, del [Phrasebook]: aquí se ejecutan. Los
 * guardados y el perfil son los mismos ficheros que en Pleos.
 */
class CarItineraries internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val catalogue: CatalogueRepository,
    /** La ciudad entera y lo más conocido de ella, para los recorridos: lo mismo que usa el teléfono. */
    private val city: CatalogueRepository,
    private val language: VoiceLanguage,
    private val memory: ConversationMemory,
    private val here: () -> Coordinates,
    private val around: () -> List<Place>,
    private val voice: Voice,
    private val online: () -> Boolean,
    /** Empieza un recorrido por estas paradas, o se acaba (`null`). */
    private val onTour: (List<Place>?) -> Unit,
    /** Si hay coche. Sin él —la app del móvil sola— no se empiezan recorridos. */
    private val driving: Boolean = true,
    /** Dónde está una zona dicha: un barrio de por aquí o, si no lo hay, una ciudad de cualquier parte. */
    private val locate: suspend (String, Coordinates) -> Area? = { _, _ -> null },
) {

    /** Lo que hace falta del resto de la app: hablar, escuchar y el navegador. */
    interface Voice {
        /** Dice [text] y, al terminar, hace [then]. */
        fun say(text: String, then: (() -> Unit)? = null)

        /** Dice [text] y, al terminar, escucha la respuesta. */
        fun ask(text: String)

        fun navigate(place: Place)

        /** Enseña los sitios de alrededor, para elegir el primero de uno nuevo. */
        fun pickStop()

        /** Todas las paradas que quedan, en orden, al navegador. */
        fun route(stops: List<Place>)

        /** Busca dónde comer alrededor y lo enseña. */
        fun eat()
        fun narrate(place: Place)
    }

    /** Lo que enseña la pantalla: la propuesta o el recorrido, con la parada en curso. */
    data class View(val proposal: ItineraryProposal, val tour: Tour?, val moment: Moment = Moment.DRIVING,
        /** Si tras la parada de ahora queda por parar a comer. */
        val mealNext: Boolean = false,
        /** Quedó a medias antes de cerrarse la app: se ofrece volver a él, no se abre solo. */
        val resumed: Boolean = false,
    )

    /** Por dónde va el recorrido: de camino a la parada, en ella, a la hora de comer o comiendo. */
    enum class Moment { DRIVING, ARRIVED, LUNCH, EATING }

    /** Lo que se pregunta para armar uno, también en pantalla; y mientras se arma. */
    enum class Question { TIME, INTERESTS, PLANNING }

    private val conversation = ItineraryConversation()
    private val profiles = TravellerProfiles(context)
    private val saved = SavedItineraries(context)
    private val store = TourStore(context.filesDir)
    private val areas = NominatimAreas()

    private val _view = MutableStateFlow<View?>(null)
    val view: StateFlow<View?> = _view.asStateFlow()

    private val _question = MutableStateFlow<Question?>(null)
    val question: StateFlow<Question?> = _question.asStateFlow()

    /** Mientras se arma uno: dónde —la zona dicha o alrededor— y, ya encontrada, en qué punto. */
    data class Planning(val area: String?, val position: Coordinates?)

    private val _planningAt = MutableStateFlow(Planning(null, null))

    /** Lo que se está armando, solo mientras se arma: el móvil lo enseña para que se vea que se piensa. */
    val planning: StateFlow<Planning?> = combine(_question, _planningAt) { question, at -> at.takeIf { question == Question.PLANNING } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _library = MutableStateFlow<List<SavedItinerary>?>(null)

    /** Los guardados, mientras se elige uno. */
    val library: StateFlow<List<SavedItinerary>?> = _library.asStateFlow()

    /** Un recorrido propuesto. @param anchor el sitio del que salió. */
    data class Route(val anchor: Place, val item: SavedItinerary)

    /** Los recorridos para elegir. @param searching se buscan otros. @param exhausted no quedan más. */
    data class Routes(val all: List<Route>, val searching: Boolean = false, val exhausted: Boolean = false)

    private val _routes = MutableStateFlow<Routes?>(null)
    val routes: StateFlow<Routes?> = _routes.asStateFlow()

    /** Lo que se acaba de preguntar para crear uno: cómo, o por qué sitio empieza. */
    private enum class Creating { HOW, FIRST_STOP }

    private var creating: Creating? = null

    private val proposals = Proposals(context)
    private val notes = PlaceNotes(context)
    /** Lo que se pidió y desde dónde, para buscar otros. */
    private var asked: Pair<ItineraryRequest, Coordinates>? = null

    /** El guardado que se está cambiando o recorriendo: los cambios van encima de él. */
    private var editingId: String? = null
    private var planJob: Job? = null

    private var tour: Tour? = null
    private var plan: ItineraryProposal? = null
    private var tourStartedAt = 0L
    private val visited = mutableSetOf<String>()
    private val heard = mutableSetOf<String>()
    private var arrivedAt: String? = null
    private var arrivedAtMs = 0L
    private var mealAfter: Int? = null
    private var storyOffered: Place? = null
    private var moveOnOffered = false
    private var lunchOffered = false
    /** Donde se fue a comer, hasta seguir con la siguiente parada. */
    private var eating: Place? = null
    private val meals = MealFinder(OsmPlaceSearch(areas, language))
    private var foodJob: Job? = null
    private var moveOnJob: Job? = null

    /** La parada a la que se va: los avisos al pasar no la anuncian, ya se ofrece al llegar. */
    val currentStop: Place? get() = tour?.current

    /** Si hay una pregunta del recorrido en el aire: entonces no se avisa de nada más. */
    val waiting: Boolean get() = storyOffered != null || moveOnOffered || lunchOffered

    /**
     * Lo que se oye, antes que como una orden suelta: puede ser la respuesta a
     * algo del itinerario. Devuelve lo que se dice, o `null` si no va con él.
     */
    fun hear(order: String, grammarSays: VoiceCommand?, c: Phrasebook.Context): String? {
        // Con los guardados delante —o "empieza mi itinerario" sin nada pendiente—,
        // "el segundo" o "empieza el del castillo" eligen uno.
        // Con uno de ellos abierto a la vista, lo que se dice va con ese, no con la lista.
        creating?.takeIf { _view.value == null }?.let { asked ->
            hearCreating(asked, order, grammarSays, c)?.let { return it }
        }
        // La lista, si es lo de encima: abierta sin nada delante, o pedida con un recorrido en marcha.
        // Con uno de ella abierto, «el cuarto itinerario» es de la lista; «el cuarto», una parada.
        val shelf = _library.value.takeIf {
            _view.value == null || shelfOnTop || (_view.value?.tour == null && ItineraryLibrary.mentionsItinerary(order))
        }
        if (shelf != null && createsNew(order, grammarSays)) return askHow(c)
        if (shelf != null || (grammarSays == VoiceCommand.StartItinerary && !conversation.busy)) {
            val list = shelf ?: savedList()
            // En el coche la pregunta es cuál empezar: nombrar uno es empezarlo,
            // no abrirlo para verlo, como en la pantalla de Pleos. Salvo si se pide
            // verlo: «muéstrame el tercero».
            val choice = ItineraryLibrary.choose(order, list)
                ?.let { if (it.action == ItineraryLibrary.Action.OPEN && !ItineraryLibrary.wantsToSee(order)) it.copy(action = ItineraryLibrary.Action.START) else it }
                ?: ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START)
                    .takeIf { shelf != null && list.size == 1 && grammarSays == VoiceCommand.Yes }
            when {
                choice != null -> return choose(list, choice, c)
                shelf != null && (grammarSays == VoiceCommand.No || ItineraryRequests.refuses(order)) -> {
                    _library.value = null
                    return voice.sayBack(Phrasebook.stopped(c))
                }
                // «Sí» o «iniciar alguno», con varios: falta cuál.
                shelf != null && list.size > 1 && (grammarSays == VoiceCommand.Yes || grammarSays == VoiceCommand.StartItinerary || ItineraryRequests.startsNow(order)) ->
                    return voice.askBack(Phrasebook.whichSaved(c))
            }
        }

        _routes.value?.takeIf { _view.value == null && !it.searching }?.let { shown ->
            hearRoutes(order, grammarSays, shown, c)?.let { return it }
        }

        // Las preguntas del recorrido: la historia al llegar, seguir, comer.
        if (waiting && (grammarSays == VoiceCommand.Yes || grammarSays == VoiceCommand.No || grammarSays == VoiceCommand.Skip)) {
            return answerTour(grammarSays, c)
        }

        if (!conversation.busy) return null
        val step = conversation.hear(order, grammarSays ?: VoiceCommand.NotUnderstood(order), profiles.load())
        // Contestada, o pasó a otra cosa: si hay que preguntar algo más, lo pone el paso.
        _question.value = null
        Log.d(TAG, "«$order» con el itinerario: gramática ${grammarSays?.let { it::class.simpleName }}, paso ${step?.let { it::class.simpleName }}")
        if (step == null) {
            // Pasó a otra cosa: la propuesta deja de enseñarse, salvo en marcha.
            if (!conversation.busy && tour == null) _view.value = null
            return null
        }
        return step(step, c)
    }

    /** Un itinerario nuevo, sin decir nada más de él: si ya dice cómo («dos horas de iglesias»), se hace. */
    private fun createsNew(order: String, grammarSays: VoiceCommand?): Boolean = when {
        // «Muéstrame el quinto itinerario» lleva «itinerario» y es elegir uno de la lista, no crear otro.
        VoiceGrammar.ordinal(order) != null || ItineraryLibrary.wantsToSee(order) -> false
        else -> createsNewByGrammar(order, grammarSays)
    }

    private fun createsNewByGrammar(order: String, grammarSays: VoiceCommand?): Boolean = when (grammarSays) {
        VoiceCommand.BuildItinerary, is VoiceCommand.NavigateToNamed, is VoiceCommand.FindPlaces, is VoiceCommand.TakeMeThere -> false
        is VoiceCommand.PlanItinerary -> grammarSays.request == ItineraryRequest()
        else -> ItineraryRequests.creates(order)
    }

    private fun askHow(c: Phrasebook.Context): String {
        creating = Creating.HOW
        return voice.askBack(Phrasebook.howToCreate(c))
    }

    /** La respuesta a [creating]. `null` si no contesta a eso: se atiende como cualquier otra cosa. */
    private fun hearCreating(asked: Creating, order: String, grammarSays: VoiceCommand?, c: Phrasebook.Context): String? {
        val named = when (grammarSays) {
            is VoiceCommand.TellMeAbout -> grammarSays.place
            is VoiceCommand.ChooseAction -> grammarSays.place
            is VoiceCommand.TakeMeThere -> grammarSays.place
            is VoiceCommand.AddToItinerary -> grammarSays.place
            else -> null
        }
        val how = ItineraryRequests.making(order)
        val details = ItineraryRequests.details(order)
        creating = null
        return when {
            // El sitio que tenía pensado, aunque solo se le preguntara cómo.
            named != null -> addStop(named)
            asked == Creating.FIRST_STOP && grammarSays is VoiceCommand.NavigateToNamed -> addNamed(listOfNotNull(grammarSays.name, grammarSays.area).joinToString(", "), c)
            how == ItineraryRequests.Making.SUGGESTED || asked == Creating.HOW && grammarSays == VoiceCommand.Yes -> suggest()
            grammarSays is VoiceCommand.PlanItinerary -> null
            // «Unas iglesias, dos horas»: con eso ya se propone.
            details.copy(area = null) != ItineraryRequest() -> {
                _library.value = null
                step(conversation.request(details, profiles.load()), c)
            }
            asked == Creating.HOW && how == ItineraryRequests.Making.OWN -> {
                voice.pickStop()
                startManual()
                voice.askBack(Phrasebook.firstStop(c))
            }
            grammarSays == VoiceCommand.No || ItineraryRequests.refuses(order) -> {
                _library.value = null
                voice.sayBack(Phrasebook.stopped(c))
            }
            else -> {
                // Ruido, o no se entendió: la pregunta sigue ahí.
                if (grammarSays == null) creating = asked
                null
            }
        }
    }

    /** Un sitio que no está entre los de alrededor: se busca por su nombre. */
    private fun addNamed(name: String, c: Phrasebook.Context): String {
        planJob?.cancel()
        planJob = scope.launch {
            val place = runCatching { areas.find(name, lookingAt() ?: here(), within = null, language = language) }.getOrNull()?.firstOrNull()
            when {
                // Lo que se busca por nombre puede ser un café; aquí es una parada.
                place != null -> addStop(place.copy(kind = null))
                online() -> {
                    creating = Creating.FIRST_STOP
                    voice.ask(Phrasebook.itineraryAreaNotFound(c, name.replaceFirstChar { it.uppercase() }))
                }
                else -> voice.say(Phrasebook.offline(c))
            }
        }
        return voice.sayBack(Phrasebook.lookingFor(c, name))
    }

    /** Con varios recorridos delante: cuál, otros, ninguno o un cambio en lo pedido. */
    private fun hearRoutes(order: String, grammarSays: VoiceCommand?, shown: Routes, c: Phrasebook.Context): String? {
        if (ItineraryRequests.wantsOthers(order)) return moreRoutes()
        // Ir a otro sitio o buscar algo no es elegir, aunque se llame como un recorrido.
        if (grammarSays is VoiceCommand.NavigateToNamed || grammarSays is VoiceCommand.FindPlaces) return null
        val choice = ItineraryLibrary.choose(order, shown.all.map { it.item })
        return when {
            choice != null && choice.action != ItineraryLibrary.Action.DELETE -> pick(shown.all[choice.index], start = choice.action == ItineraryLibrary.Action.START, c)
            grammarSays == VoiceCommand.No || ItineraryRequests.refuses(order) -> {
                routesClosed()
                voice.sayBack(Phrasebook.itineraryDiscarded(c))
            }
            // «Mejor dos horas», «sin iglesias».
            grammarSays == null -> asked?.first?.let { before ->
                before.plus(ItineraryRequests.details(order)).takeIf { it != before }?.let { step(conversation.request(it, profiles.load()), c) }
            }
            else -> null
        }
    }

    /** Las órdenes de itinerario. `null` si no es una de ellas o no toca ahora. */
    fun obey(command: VoiceCommand, c: Phrasebook.Context): String? = when (command) {
        is VoiceCommand.PlanItinerary -> step(conversation.request(command.request, profiles.load()), c)
        // En el coche no se arma a mano tocando el mapa: se pide, y pregunta lo que falte.
        // En el móvil sí: uno en blanco, y se le añade lo que se vaya viendo.
        VoiceCommand.BuildItinerary -> if (driving) step(conversation.request(ItineraryRequest(), profiles.load()), c) else blank(c)
        VoiceCommand.StartItinerary -> {
            val list = savedList()
            when (list.size) {
                0 -> openLibrary(list, c)
                1 -> choose(list, ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START), c)
                else -> openLibrary(list, c, Phrasebook.whichSaved(c))
            }
        }
        VoiceCommand.ShowItineraries -> {
            val list = savedList()
            openLibrary(list, c)
        }
        is VoiceCommand.AddToItinerary -> add(command.place, c)
        VoiceCommand.ForgetProfile -> {
            profiles.clear()
            voice.sayBack(Phrasebook.profileForgotten(c))
        }
        // En un recorrido, saltar es pasar a la siguiente parada.
        VoiceCommand.Skip -> if (tour != null) advance(c) else null
        // Terminar la ruta en un recorrido es terminar el recorrido.
        VoiceCommand.EndRoute -> if (tour != null) finish(c) else null
        else -> null
    }

    /** Cada vez que se mueve el coche: si se llegó a la parada en curso. */
    fun onMove(position: Coordinates) {
        val stop = tour?.current ?: return
        if (position.distanceTo(stop.position) <= ARRIVAL_METERS) arrive()
    }

    /** Se pidió la historia de un sitio: en un recorrido, cuenta para el resumen final. */
    fun heard(place: Place) {
        if (tour != null) {
            heard += place.id
            remember()
        }
        // Ya la está oyendo: no hay nada que contestar.
        if (storyOffered?.id == place.id) storyOffered = null
    }

    // ------------------------------------------------------------------ desde la pantalla

    /** "Empezar" tocado en la propuesta: lo mismo que decirlo. */
    fun startShown(): String? {
        val shown = _view.value?.takeIf { it.tour == null } ?: return null
        return step(ItineraryConversation.Step.Start(shown.proposal), context())
    }

    /** "Siguiente" tocado en el recorrido. */
    fun nextStop(): String? = if (tour != null) advance(context()) else null

    /** «Terminar» tocado en el recorrido: como decirlo. */
    fun end(): String? = if (tour != null) finish(context()) else null

    /** Contestado tocando si se busca dónde comer. */
    fun answerLunch(yes: Boolean): String? =
        if (lunchOffered) answerTour(if (yes) VoiceCommand.Yes else VoiceCommand.No, context()) else null

    /** Contestado tocando el tiempo o el gusto: con eso se propone. */
    fun fill(answer: ItineraryRequest): String? = conversation.filled(answer)?.let { step(it, context()) }

    /** Se cerró la pregunta con «atrás»: ya no se quiere uno. */
    fun questionClosed() {
        planJob?.cancel()
        conversation.reset()
        _question.value = null
    }

    /**
     * «Itinerarios» tocado en el mapa: los guardados en pantalla, aunque no haya
     * ninguno, que desde ahí también se empieza uno nuevo.
     */
    fun showLibrary(): String = openLibrary(savedList(), context())

    /** Uno de los guardados, tocado: a la vista con su recorrido, pendiente de empezar. */
    fun openSaved(index: Int): String? {
        val list = _library.value ?: return null
        if (index !in list.indices) return null
        return choose(list, ItineraryLibrary.Choice(index, ItineraryLibrary.Action.OPEN), context())
    }

    /** «Nuevo sugerido»: pregunta lo que falte (tiempo, gustos) y lo propone. */
    fun suggest(): String? {
        creating = null
        _library.value = null
        return obey(VoiceCommand.BuildItinerary, context())
    }

    /** Un recorrido propuesto, tocado: a la vista, pendiente de guardarlo o empezarlo. */
    fun pickRoute(index: Int): String? = _routes.value?.all?.getOrNull(index)?.let { pick(it, start = false, context()) }

    /** «Ver otros recorridos». */
    fun moreRoutes(): String {
        val c = context()
        val shown = _routes.value
        val (request, from) = asked ?: return ""
        if (shown == null || shown.searching) return ""
        _routes.value = shown.copy(searching = true)
        planJob?.cancel()
        planJob = scope.launch {
            val started = SystemClock.elapsedRealtime()
            val made = routesFor(from, request)
            // Con todo ya en el teléfono sale al instante: que dé tiempo a decir que se buscan.
            delay(PLANNING_MS - (SystemClock.elapsedRealtime() - started))
            if (made.isEmpty()) {
                _routes.value = shown.copy(exhausted = true)
                voice.ask(Phrasebook.noMoreRoutes(c))
            } else {
                offer(made, c)
            }
        }
        return voice.sayBack(Phrasebook.planningItinerary(c))
    }

    /** Se cerraron los recorridos con «atrás». */
    fun routesClosed() {
        if (_routes.value?.searching == true) planJob?.cancel()
        _routes.value = null
        if (_view.value == null) backToTour()
    }

    /** «Nuevo a mano»: se cierra la lista; las paradas se eligen de [candidates]. */
    fun startManual() {
        _library.value = null
        // También se puede decir.
        creating = Creating.FIRST_STOP
    }

    /** Uno en blanco: el primer sitio que se añada lo empieza. */
    private fun blank(c: Phrasebook.Context): String {
        planJob?.cancel()
        editingId = null
        conversation.reset()
        _library.value = null
        _routes.value = null
        _question.value = null
        _view.value = null
        return voice.sayBack(Phrasebook.blankItinerary(c))
    }

    /** El guardado que se está cambiando, si se cambia uno: lo que se añada va a él. */
    val editingSaved: String? get() = editingId

    /**
     * Uno guardado, abierto tocando en el móvil: lo que se añada o se quite de
     * viva voz va a ese y se guarda al momento, como al abrirlo diciéndolo.
     */
    fun edit(item: SavedItinerary) {
        if (tour != null || editingId == item.id) return
        creating = null
        editingId = item.id
        conversation.resumed(item.proposal)
        _view.value = View(item.proposal, tour = null)
        memory.listed(item.proposal.stops)
    }

    /** Lo que se mira en la pantalla del móvil: ahí se busca un sitio nombrado para añadirlo. */
    var lookingAt: () -> Coordinates? = { null }

    /** «Agrega el Museo Británico»: no está entre lo que se ve, se busca por su nombre. */
    fun addByName(name: String): String = addNamed(name, context())

    /** Un sitio elegido a mano: empieza un itinerario con él, o lo añade al de la vista. */
    fun addStop(place: Place): String? {
        creating = null
        return obey(VoiceCommand.AddToItinerary(place), context())
    }

    /** Lo que se puede añadir a mano: lo de alrededor que no esté ya, del más cercano al más lejano. */
    fun candidates(): List<Place> {
        val taken = _view.value?.proposal?.stops?.map { it.id }.orEmpty().toSet()
        val from = here()
        return around().filter { it.id !in taken }.sortedBy { from.distanceTo(it.position) }
    }

    /** Uno de los guardados, tocado en la lista: se empieza. */
    fun startSaved(index: Int): String? {
        val list = _library.value ?: return null
        if (index !in list.indices) return null
        return choose(list, ItineraryLibrary.Choice(index, ItineraryLibrary.Action.START), context())
    }

    /** Se cerró la lista de guardados con «atrás». */
    fun libraryClosed() {
        creating = null
        _library.value = null
    }

    /**
     * Se cerró la propuesta con «atrás». Si se abrió desde los guardados, la
     * lista sigue ahí y se vuelve a ella.
     */
    fun dismissed() {
        if (_view.value?.tour != null) return
        conversation.reset()
        // Vino de los recorridos propuestos: se vuelve a ellos.
        if (_routes.value != null) _view.value = null else backToTour()
    }

    /** Se miraba otro con uno en marcha: el que sigue es el que está en marcha. */
    private fun backToTour() {
        _view.value = tour?.let { now -> plan?.let { View(it, now, moment(), mealNext(now)) } }
    }

    fun release() {
        planJob?.cancel()
        foodJob?.cancel()
        moveOnJob?.cancel()
    }

    // ------------------------------------------------------------------ la conversación

    private fun step(step: ItineraryConversation.Step, c: Phrasebook.Context): String = when (step) {
        is ItineraryConversation.Step.Ask -> {
            _routes.value = null
            _question.value = if (ItineraryRequest.Missing.TIME in step.missing) Question.TIME else Question.INTERESTS
            voice.askBack(Phrasebook.askItinerary(c, step.missing))
        }
        is ItineraryConversation.Step.Plan -> {
            val reply = voice.sayBack(Phrasebook.planningItinerary(c))
            plan(step.request, c)
            reply
        }
        is ItineraryConversation.Step.Repropose -> {
            // Un cambio a uno guardado se guarda al momento: es ese mismo.
            editingId?.let { saved.save(it, step.proposal) }
            _library.value = null
            _routes.value = null
            _view.value = View(step.proposal, tour = null)
            memory.listed(step.proposal.stops)
            seekFood(step.proposal)
            voice.askBack(Phrasebook.itineraryChanged(c, step.proposal, step.change))
        }
        is ItineraryConversation.Step.Save -> {
            // Confirmado no es arrancado: se guarda y se pregunta si empezar ya.
            keep(step.proposal)
            _routes.value = null
            _view.value = View(step.proposal, tour = null)
            voice.askBack(Phrasebook.itinerarySaved(c))
        }
        // Solo en el móvil: se guarda y se dice que para empezar hay que ir al coche.
        is ItineraryConversation.Step.Start -> if (!driving) {
            _library.value = null
            _routes.value = null
            keep(step.proposal)
            conversation.resumed(step.proposal)
            _view.value = View(step.proposal, tour = null)
            voice.sayBack(Phrasebook.startNeedsCar(c))
        } else {
            _library.value = null
            _routes.value = null
            keep(step.proposal)
            start(step.proposal)
            val first = step.proposal.stops.first()
            // El viaje en una frase, y después el navegador: dos voces a la vez no
            // se entienden, así que la ruta se le pasa al terminar de hablar.
            val reply = Phrasebook.itineraryStarted(c, step.proposal.stops, step.proposal.minutes, onTheWay(first, step.proposal.stops))
            voice.say(reply) { voice.route(step.proposal.stops) }
            reply
        }
        is ItineraryConversation.Step.Shelved -> {
            _library.value = null
            _routes.value = null
            keep(step.proposal)
            _view.value = null
            voice.sayBack(Phrasebook.itineraryShelved(c))
        }
        ItineraryConversation.Step.Discarded -> {
            _library.value = null
            _routes.value = null
            _view.value = null
            voice.sayBack(Phrasebook.itineraryDiscarded(c))
        }
    }

    /** Busca candidatos —alrededor del coche o en la zona nombrada— y propone. */
    private fun plan(request: ItineraryRequest, c: Phrasebook.Context) {
        planJob?.cancel()
        // Uno nuevo: al confirmarlo se guarda aparte, no encima del que se viera antes.
        editingId = null
        _planningAt.value = Planning(request.area?.replaceFirstChar { it.uppercase() }, null)
        _question.value = Question.PLANNING
        _routes.value = null
        planJob = scope.launch {
            val started = SystemClock.elapsedRealtime()
            val from = request.area?.let { name ->
                val area = runCatching { locate(name, here()) }.getOrNull()
                if (area == null) {
                    conversation.reset()
                    _question.value = null
                    if (online()) voice.ask(Phrasebook.itineraryAreaNotFound(c, name.replaceFirstChar { it.uppercase() })) else voice.say(Phrasebook.offline(c))
                    return@launch
                }
                _planningAt.value = Planning(area.name, area.position)
                area.position
            } ?: here()
            _planningAt.value = _planningAt.value.copy(position = from)
            asked = request to from
            // Lo concreto («castillos») no es una idea de las de aquí: eso lo busca el otro.
            val made = if (request.mentions.isEmpty()) routesFor(from, request) else emptyList()
            if (made.size > 1) {
                delay(PLANNING_MS - (SystemClock.elapsedRealtime() - started))
                _view.value = null
                offer(made, c)
                _question.value = null
                return@launch
            }
            val candidates = runCatching { catalogue.nearby(from, language = language).around(from) }
                .onFailure { Log.w(TAG, "catálogo para el itinerario: $it") }
                .getOrDefault(emptyList())
                // Lo que se narra tiene que estar en el idioma del conductor: en el
                // coche no hay modelo que traduzca.
                .filter { it.contentLanguage == null || it.contentLanguage == language }
            val proposal = meals.complete(made.singleOrNull()?.item?.proposal ?: ItineraryDesigner.plan(from, candidates, request, profiles.load(), nowMinute()))
            Log.i(TAG, "$request → ${proposal.stops.size} paradas, ${proposal.minutes} min, comida tras ${proposal.mealAfter} en ${proposal.meal?.place?.name ?: proposal.meal}")
            if (proposal.stops.isEmpty()) {
                conversation.reset()
                _question.value = null
                if (online()) voice.ask(Phrasebook.noItinerary(c)) else voice.say(Phrasebook.offline(c))
                return@launch
            }
            conversation.proposed(proposal)
            _view.value = View(proposal, tour = null)
            _question.value = null
            memory.listed(proposal.stops)
            voice.ask(Phrasebook.proposeItinerary(c, proposal))
        }
    }

    /**
     * Varios recorridos con su idea, los mismos que en el teléfono y sin repetir
     * lo ya propuesto allí. Ninguno si en la ciudad no hay de qué, o si se está lejos.
     */
    private suspend fun routesFor(from: Coordinates, request: ItineraryRequest): List<Route> {
        val found = runCatching { city.nearby(from, CITY_KM, language) }.onFailure { Log.w(TAG, "la ciudad, para los recorridos: $it") }.getOrNull()
        val places = found?.around(from, CITY_KM * 1_000.0).orEmpty()
            .filter { (it.contentLanguage == null || it.contentLanguage == language) && !PlaceKinds.isCityGuide(it) }
        val profile = profiles.load()
        val now = nowMinute()
        val made = withContext(Dispatchers.Default) {
            val unfit = if (profile.company == Company.CHILDREN) notes.unfit() else emptySet()
            proposals.propose(
                places, found, request.withProfile(profile), profile.copy(visited = profile.visited + unfit), now,
                saved = saved.planned().map { trip -> trip.proposal.stops.mapTo(HashSet()) { it.id } },
                // Con quién viaja y si anda poco, lo que dijo en el teléfono.
                travellers = Travellers(profile.company, firstTime = null, easy = profile.easy),
            )
        }
        Log.i(TAG, "$request → ${made.size} recorridos de ${places.size} sitios: ${made.joinToString { it.experience.theme.name }}")
        return made.mapIndexed { index, route ->
            // Con lo que se tarda en llegar al primero desde donde se está.
            val plan = route.experience.proposal.copy(from = from, request = request, title = routeTitle(context, route))
            Route(route.experience.anchor, SavedItinerary("$index", 0, ItineraryDesigner.rebuild(plan, plan.stops, plan.stays)))
        }
    }

    /** Los recorridos, a la vista y dichos: cuál. */
    private fun offer(made: List<Route>, c: Phrasebook.Context) {
        _routes.value = Routes(made)
        voice.ask(Phrasebook.routes(c, made.map { it.item }))
    }

    private fun pick(route: Route, start: Boolean, c: Phrasebook.Context): String {
        val proposal = route.item.proposal
        // Aún no está guardado: si se guarda, aparte de lo que se viera antes.
        editingId = null
        if (start) return step(ItineraryConversation.Step.Start(proposal), c)
        conversation.proposed(proposal)
        _view.value = View(proposal, tour = null)
        memory.listed(proposal.stops)
        seekFood(proposal)
        return voice.askBack(Phrasebook.proposeItinerary(c, proposal))
    }

    /** Busca dónde comer en uno que ya está a la vista —cambiado o guardado—, sin hacerlo esperar. */
    private fun seekFood(proposal: ItineraryProposal) {
        foodJob?.cancel()
        if (proposal.mealAfter == null || proposal.meal != null) return
        foodJob = scope.launch {
            val found = meals.complete(proposal)
            if (found != proposal) replace(proposal, found)
        }
    }

    /** Cambia dónde se come, sin tocar nada más de lo que se esté haciendo con él. */
    private fun replace(before: ItineraryProposal, after: ItineraryProposal) {
        val shown = _view.value?.takeIf { it.proposal == before } ?: return
        val now = shown.tour
        // En marcha, la comida no puede pasar a una parada que ya quedó atrás.
        if (now != null && (mealAfter == null || (after.mealAfter ?: 0) < now.index)) return
        conversation.completed(before, after)
        editingId?.let { saved.save(it, after) }
        if (now == null) {
            _view.value = shown.copy(proposal = after)
        } else {
            plan = after
            mealAfter = after.mealAfter
            tour?.let(::show)
        }
    }

    /** Otro sitio para comer, elegido de la lista. */
    fun eatAt(place: Place) {
        val before = _view.value?.proposal ?: return
        replace(before, ItineraryDesigner.eatingAt(before, place))
    }

    /** Un sitio pedido: al itinerario a la vista, al final; sin ninguno, empieza uno con él. */
    private fun add(place: Place, c: Phrasebook.Context): String {
        conversation.edited(ItineraryEdit.Add(place, atEnd = true))?.let { return step(it, c) }
        editingId = null
        _library.value = null
        _routes.value = null
        // Armado mirando otra ciudad: se sale del primer sitio, no de donde se está.
        val from = here().takeIf { it.distanceTo(place.position) < FAR_FROM_METERS } ?: place.position
        val proposal = ItineraryDesigner.startedWith(place, from, nowMinute())
        conversation.proposed(proposal)
        _view.value = View(proposal, tour = null)
        memory.listed(proposal.stops)
        return voice.askBack(Phrasebook.itineraryStartedWith(c, place))
    }

    // ------------------------------------------------------------------ guardados

    /**
     * Los guardados se pidieron con un recorrido a la vista —en marcha, o
     * retomado al abrir la app—: «el tercero» es de la lista, no del recorrido.
     */
    private var shelfOnTop = false

    private fun savedList(): List<SavedItinerary> = saved.all(here(), nowMinute())

    private fun keep(proposal: ItineraryProposal) {
        val id = editingId ?: saved.newId().also { editingId = it }
        saved.save(id, proposal)
    }

    /** Los guardados en pantalla; de viva voz, cuántos hay y qué hacer con ellos. Sin ninguno, cómo hacer el primero. */
    private fun openLibrary(list: List<SavedItinerary>, c: Phrasebook.Context, ask: String = Phrasebook.savedItineraries(c, list)): String {
        planJob?.cancel()
        _question.value = null
        _routes.value = null
        _library.value = list
        shelfOnTop = _view.value != null
        creating = if (list.isEmpty()) Creating.HOW else null
        return voice.askBack(if (list.isEmpty()) Phrasebook.noneSavedYet(c) else ask)
    }

    /** Lo elegido de los guardados: empezarlo, verlo o borrarlo. */
    private fun choose(list: List<SavedItinerary>, choice: ItineraryLibrary.Choice, c: Phrasebook.Context): String {
        creating = null
        shelfOnTop = false
        val item = list[choice.index]
        return when (choice.action) {
            ItineraryLibrary.Action.START -> {
                _library.value = null
                editingId = item.id
                step(ItineraryConversation.Step.Start(item.proposal), c)
            }
            ItineraryLibrary.Action.OPEN -> {
                // A la vista y pendiente de empezar: "vamos" lo arranca, como en Pleos.
                // La lista se queda debajo: al volver atrás, se vuelve a ella.
                editingId = item.id
                conversation.resumed(item.proposal)
                _view.value = View(item.proposal, tour = null)
                memory.listed(item.proposal.stops)
                seekFood(item.proposal)
                voice.askBack(Phrasebook.savedItinerary(c, item.proposal))
            }
            ItineraryLibrary.Action.DELETE -> {
                saved.delete(item.id)
                if (editingId == item.id) editingId = null
                val rest = savedList()
                _library.value = rest.takeIf { it.isNotEmpty() }
                voice.sayBack(Phrasebook.itineraryDeleted(c))
            }
        }
    }

    // ------------------------------------------------------------------ el recorrido

    private fun start(proposal: ItineraryProposal) {
        // En marcha ya no se vuelve a la lista de guardados.
        _library.value = null
        // Lo dicho al pedir se aprende: la próxima vez no hace falta repetirlo.
        profiles.update { it.learn(proposal.request) }
        conversation.reset()
        plan = proposal
        tour = Tour(proposal.stops)
        tourStartedAt = System.currentTimeMillis()
        visited.clear()
        heard.clear()
        mealAfter = proposal.mealAfter
        arrivedAt = null
        eating = null
        clearOffers()
        tour?.let(::show)
        seekFood(proposal)
        memory.listed(proposal.stops)
        onTour(proposal.stops)
    }

    /**
     * Se llegó a la parada en curso: se apunta y se **ofrece** su historia. Sin
     * historia que contar, se sigue.
     */
    private fun arrive() {
        val current = tour ?: return
        val stop = current.current
        if (arrivedAt == stop.id) return
        arrivedAt = stop.id
        arrivedAtMs = System.currentTimeMillis()
        Log.i(TAG, "llegada a ${stop.name} (parada ${current.index + 1} de ${current.stops.size})")
        visited += stop.id
        profiles.update { it.visited(listOf(stop)) }
        val c = context()
        if (catalogue.textFor(stop, language).isNullOrBlank()) {
            advance(c)
            return
        }
        storyOffered = stop
        show(current)
        memory.focusOn(stop)
        val stay = plan?.let { p -> p.stays.getOrNull(p.stops.indexOfFirst { it.id == stop.id }) }
        voice.ask(Phrasebook.arrivedAtStop(c, stop, stay))
        scheduleMoveOn(current, stay)
    }

    /** Sí o no a lo que preguntó el recorrido. */
    private fun answerTour(answer: VoiceCommand, c: Phrasebook.Context): String {
        val yes = answer == VoiceCommand.Yes
        storyOffered?.let { stop ->
            storyOffered = null
            if (!yes) return advance(c)
            heard += stop.id
            remember()
            memory.focusOn(stop)
            val intro = Phrasebook.playing(c, stop)
            voice.say(intro) { voice.narrate(stop) }
            return intro
        }
        if (moveOnOffered) {
            moveOnOffered = false
            // No a seguir: sin prisa, se queda.
            return if (yes) advance(c) else voice.sayBack(Phrasebook.stayLonger(c))
        }
        lunchOffered = false
        if (!yes) return advance(c)
        plan?.meal?.place?.let { place ->
            eating = place
            tour?.let(::show)
            val reply = Phrasebook.routingTo(c, place)
            voice.say(reply) { voice.navigate(place) }
            return reply
        }
        tour?.let(::show)
        val query = language.say(en = "restaurant", es = "restaurante", it = "ristorante")
        voice.eat()
        return voice.sayBack(Phrasebook.searching(c, query))
    }

    /**
     * Cuando se cumple el tiempo previsto en la parada, se **propone** seguir y
     * se espera el sí. Si ya se pasó a la siguiente, no se dice nada.
     */
    private fun scheduleMoveOn(at: Tour, stayMinutes: Int?) {
        moveOnJob?.cancel()
        val minutes = stayMinutes ?: return
        moveOnJob = scope.launch {
            delay(minutes * 60_000L)
            val now = tour ?: return@launch
            if (now.index != at.index) return@launch
            storyOffered = null
            moveOnOffered = true
            voice.ask(Phrasebook.timeToMoveOn(context(), now.current, now.next))
        }
    }

    /** A la siguiente parada. Si tocaba comer tras esta, antes se ofrece. */
    private fun advance(c: Phrasebook.Context): String {
        val current = tour ?: return voice.sayBack(Phrasebook.noMoreStops(c))
        clearOffers()
        if (mealAfter == current.index) {
            mealAfter = null
            lunchOffered = true
            show(current)
            return voice.askBack(plan?.meal?.place?.let { Phrasebook.lunchTimeAt(c, it) } ?: Phrasebook.lunchTime(c))
        }
        eating = null
        val next = current.advanced() ?: return finish(c)
        tour = next
        arrivedAt = null
        show(next)
        // Como al empezar: primero qué viene y qué hay de camino, luego la ruta.
        val reply = Phrasebook.nextStop(c, next.current, next.isLast, onTheWay(next.current, next.stops))
        voice.say(reply) { voice.route(next.stops.drop(next.index)) }
        return reply
    }

    private fun moment(): Moment = when {
        lunchOffered -> Moment.LUNCH
        eating != null -> Moment.EATING
        arrivedAt != null && arrivedAt == tour?.current?.id -> Moment.ARRIVED
        else -> Moment.DRIVING
    }

    /** El recorrido, a la vista, por donde va. */
    private fun show(now: Tour) {
        plan?.let { _view.value = View(it, now, moment(), mealNext(now)) }
        remember()
    }

    /** Apunta por dónde va, por si la app se cierra: al volver se retoma ([restore]). */
    private fun remember() {
        val now = tour ?: return
        val proposal = plan ?: return
        store.save(
            TourStore.Progress(
                proposal = proposal,
                index = now.index,
                mealAfter = mealAfter,
                startedAt = tourStartedAt,
                visited = visited.toSet(),
                heard = heard.toSet(),
                arrivedAt = arrivedAtMs.takeIf { arrivedAt == now.current.id },
                lunchOffered = lunchOffered,
                eating = eating,
                savedId = editingId,
            ),
        )
    }

    /**
     * El recorrido que quedó a medias al cerrarse la app —se desconectó el
     * teléfono en una parada—, por donde iba. Sin decir nada ni abrirse encima:
     * la tarjeta de inicio ofrece volver a él.
     */
    fun restore() {
        if (tour != null) return
        val left = store.load() ?: return
        val now = Tour(left.proposal.stops, left.index)
        Log.i(TAG, "se retoma el recorrido: parada ${now.index + 1} de ${now.stops.size}, ${now.current.name}")
        plan = left.proposal
        tour = now
        tourStartedAt = left.startedAt
        visited += left.visited
        heard += left.heard
        mealAfter = left.mealAfter
        lunchOffered = left.lunchOffered
        eating = left.eating
        editingId = left.savedId
        left.arrivedAt?.let { at ->
            arrivedAt = now.current.id
            arrivedAtMs = at
            // Lo que quede de la visita. Si ya se pasó, no se dice nada: «Siguiente» está a mano.
            val stay = left.proposal.stays.getOrNull(now.index) ?: return@let
            val rest = stay - ((System.currentTimeMillis() - at) / 60_000).toInt()
            if (rest > 0 && !lunchOffered && eating == null) scheduleMoveOn(now, rest)
        }
        memory.listed(now.stops)
        _view.value = View(left.proposal, now, moment(), mealNext(now), resumed = true)
        onTour(now.stops.drop(now.index))
    }

    private fun mealNext(now: Tour): Boolean = mealAfter == now.index

    private fun finish(c: Phrasebook.Context): String {
        val minutes = ((System.currentTimeMillis() - tourStartedAt) / 60_000).toInt()
        val reply = Phrasebook.itineraryFinished(c, visited.size, heard.size, minutes)
        tour = null
        plan = null
        eating = null
        foodJob?.cancel()
        onTour(null)
        store.clear()
        editingId = null
        clearOffers()
        _view.value = null
        return voice.sayBack(reply)
    }

    private fun clearOffers() {
        moveOnJob?.cancel()
        storyOffered = null
        moveOnOffered = false
        lunchOffered = false
    }

    /** Lo que hay con historia entre aquí y la parada: se dice antes de salir. */
    private fun onTheWay(to: Place, stops: List<Place>): List<Place> {
        val candidates = around()
            .filterNot(PlaceKinds::isCityGuide)
            .filter { !catalogue.textFor(it, language).isNullOrBlank() }
        return OnTheWay.between(here(), to.position, candidates, exclude = stops.map { it.id }.toSet())
    }

    private fun context() = Phrasebook.Context(here(), around(), memory, language, driving)

    private fun nowMinute(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

    private fun Voice.sayBack(text: String): String = text.also { say(it) }
    private fun Voice.askBack(text: String): String = text.also { ask(it) }

    private companion object {
        /** Más lejos que esto, uno nuevo sale de su primer sitio y no de donde se está. */
        const val FAR_FROM_METERS = 50_000.0

        const val TAG = "SWItinerary"
        /** Un recorrido no sale de la ciudad. El mismo radio que en el teléfono: así lo guardado vale para los dos. */
        const val CITY_KM = 8
        /** Lo que se tarda en decir que se está pensando. */
        const val PLANNING_MS = 1_500L

        /** A esta distancia de la parada se da por llegado: el GPS de un coche no afina más. */
        const val ARRIVAL_METERS = 150.0
    }
}
