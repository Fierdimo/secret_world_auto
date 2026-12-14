package com.secretworld.auto.feature.car

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.NominatimAreas
import com.secretworld.auto.core.data.SavedItineraries
import com.secretworld.auto.core.data.TravellerProfiles
import com.secretworld.auto.domain.ConversationMemory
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
import com.secretworld.auto.domain.VoiceCommand
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
    context: Context,
    private val scope: CoroutineScope,
    private val catalogue: CatalogueRepository,
    private val language: VoiceLanguage,
    private val memory: ConversationMemory,
    private val here: () -> Coordinates,
    private val around: () -> List<Place>,
    private val voice: Voice,
) {

    /** Lo que hace falta del resto de la app: hablar, escuchar y el navegador. */
    interface Voice {
        /** Dice [text] y, al terminar, hace [then]. */
        fun say(text: String, then: (() -> Unit)? = null)

        /** Dice [text] y, al terminar, escucha la respuesta. */
        fun ask(text: String)

        fun navigate(place: Place)

        /** Todas las paradas que quedan, en orden, al navegador. */
        fun route(stops: List<Place>)
        fun search(query: String)
        fun narrate(place: Place)
    }

    /** Lo que enseña la pantalla: la propuesta o el recorrido, con la parada en curso. */
    data class View(val proposal: ItineraryProposal, val tour: Tour?)

    private val conversation = ItineraryConversation()
    private val profiles = TravellerProfiles(context)
    private val saved = SavedItineraries(context)
    private val areas = NominatimAreas()

    private val _view = MutableStateFlow<View?>(null)
    val view: StateFlow<View?> = _view.asStateFlow()

    private val _library = MutableStateFlow<List<SavedItinerary>?>(null)

    /** Los guardados, mientras se elige uno. */
    val library: StateFlow<List<SavedItinerary>?> = _library.asStateFlow()

    /** El guardado que se está cambiando o recorriendo: los cambios van encima de él. */
    private var editingId: String? = null
    private var planJob: Job? = null

    private var tour: Tour? = null
    private var plan: ItineraryProposal? = null
    private var tourStartedAt = 0L
    private val visited = mutableSetOf<String>()
    private val heard = mutableSetOf<String>()
    private var arrivedAt: String? = null
    private var mealAfter: Int? = null
    private var storyOffered: Place? = null
    private var moveOnOffered = false
    private var lunchOffered = false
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
        val shelf = _library.value.takeIf { _view.value == null }
        if (shelf != null || (grammarSays == VoiceCommand.StartItinerary && !conversation.busy)) {
            val list = shelf ?: savedList()
            // En el coche la pregunta es cuál empezar: nombrar uno es empezarlo,
            // no abrirlo para verlo, como en la pantalla de Pleos.
            val choice = ItineraryLibrary.choose(order, list)
                ?.let { if (it.action == ItineraryLibrary.Action.OPEN) it.copy(action = ItineraryLibrary.Action.START) else it }
                ?: ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START)
                    .takeIf { shelf != null && list.size == 1 && grammarSays == VoiceCommand.Yes }
            when {
                choice != null -> return choose(list, choice, c)
                shelf != null && (grammarSays == VoiceCommand.No || ItineraryRequests.refuses(order)) -> {
                    _library.value = null
                    return voice.sayBack(Phrasebook.stopped(c))
                }
            }
        }

        // Las preguntas del recorrido: la historia al llegar, seguir, comer.
        if (waiting && (grammarSays == VoiceCommand.Yes || grammarSays == VoiceCommand.No || grammarSays == VoiceCommand.Skip)) {
            return answerTour(grammarSays, c)
        }

        if (!conversation.busy) return null
        val step = conversation.hear(order, grammarSays ?: VoiceCommand.NotUnderstood(order), profiles.load())
        Log.d(TAG, "«$order» con el itinerario: gramática ${grammarSays?.let { it::class.simpleName }}, paso ${step?.let { it::class.simpleName }}")
        if (step == null) {
            // Pasó a otra cosa: la propuesta deja de enseñarse, salvo en marcha.
            if (!conversation.busy && tour == null) _view.value = null
            return null
        }
        return step(step, c)
    }

    /** Las órdenes de itinerario. `null` si no es una de ellas o no toca ahora. */
    fun obey(command: VoiceCommand, c: Phrasebook.Context): String? = when (command) {
        is VoiceCommand.PlanItinerary -> step(conversation.request(command.request, profiles.load()), c)
        // En el coche no se arma a mano tocando el mapa: se pide, y pregunta lo que falte.
        VoiceCommand.BuildItinerary -> step(conversation.request(ItineraryRequest(), profiles.load()), c)
        VoiceCommand.StartItinerary -> {
            val list = savedList()
            when (list.size) {
                0 -> voice.sayBack(Phrasebook.noSavedItinerary(c))
                1 -> choose(list, ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START), c)
                else -> openLibrary(list, c)
            }
        }
        VoiceCommand.ShowItineraries -> {
            val list = savedList()
            if (list.isEmpty()) voice.sayBack(Phrasebook.noSavedItinerary(c)) else openLibrary(list, c)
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
        if (tour != null) heard += place.id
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

    /**
     * «Itinerarios» tocado en el mapa: los guardados en pantalla, aunque no haya
     * ninguno, que desde ahí también se empieza uno nuevo.
     */
    fun showLibrary(): String {
        val list = savedList()
        if (list.isNotEmpty()) return openLibrary(list, context())
        planJob?.cancel()
        _library.value = list
        return voice.sayBack(Phrasebook.noSavedItinerary(context()))
    }

    /** Uno de los guardados, tocado: a la vista con su recorrido, pendiente de empezar. */
    fun openSaved(index: Int): String? {
        val list = _library.value ?: return null
        if (index !in list.indices) return null
        return choose(list, ItineraryLibrary.Choice(index, ItineraryLibrary.Action.OPEN), context())
    }

    /** «Nuevo sugerido»: pregunta lo que falte (tiempo, gustos) y lo propone. */
    fun suggest(): String? {
        _library.value = null
        return obey(VoiceCommand.BuildItinerary, context())
    }

    /** «Nuevo a mano»: se cierra la lista; las paradas se eligen de [candidates]. */
    fun startManual() {
        _library.value = null
    }

    /** Un sitio elegido a mano: empieza un itinerario con él, o lo añade al de la vista. */
    fun addStop(place: Place): String? = obey(VoiceCommand.AddToItinerary(place), context())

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
        _library.value = null
    }

    /**
     * Se cerró la propuesta con «atrás». Si se abrió desde los guardados, la
     * lista sigue ahí y se vuelve a ella.
     */
    fun dismissed() {
        if (tour == null) {
            conversation.reset()
            _view.value = null
        }
    }

    fun release() {
        planJob?.cancel()
        moveOnJob?.cancel()
    }

    // ------------------------------------------------------------------ la conversación

    private fun step(step: ItineraryConversation.Step, c: Phrasebook.Context): String = when (step) {
        is ItineraryConversation.Step.Ask -> voice.askBack(Phrasebook.askItinerary(c, step.missing))
        is ItineraryConversation.Step.Plan -> {
            val reply = voice.sayBack(Phrasebook.planningItinerary(c))
            plan(step.request, c)
            reply
        }
        is ItineraryConversation.Step.Repropose -> {
            // Un cambio a uno guardado se guarda al momento: es ese mismo.
            editingId?.let { saved.save(it, step.proposal) }
            _library.value = null
            _view.value = View(step.proposal, tour = null)
            memory.listed(step.proposal.stops)
            voice.askBack(Phrasebook.itineraryChanged(c, step.proposal, step.change))
        }
        is ItineraryConversation.Step.Save -> {
            // Confirmado no es arrancado: se guarda y se pregunta si empezar ya.
            keep(step.proposal)
            _view.value = View(step.proposal, tour = null)
            voice.askBack(Phrasebook.itinerarySaved(c))
        }
        is ItineraryConversation.Step.Start -> {
            _library.value = null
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
            keep(step.proposal)
            _view.value = null
            voice.sayBack(Phrasebook.itineraryShelved(c))
        }
        ItineraryConversation.Step.Discarded -> {
            _library.value = null
            _view.value = null
            voice.sayBack(Phrasebook.itineraryDiscarded(c))
        }
    }

    /** Busca candidatos —alrededor del coche o en la zona nombrada— y propone. */
    private fun plan(request: ItineraryRequest, c: Phrasebook.Context) {
        planJob?.cancel()
        // Uno nuevo: al confirmarlo se guarda aparte, no encima del que se viera antes.
        editingId = null
        planJob = scope.launch {
            val from = request.area?.let { name ->
                val area = runCatching { areas.locate(name, here(), language) }.getOrNull()
                if (area == null) {
                    conversation.reset()
                    voice.ask(Phrasebook.itineraryAreaNotFound(c, name.replaceFirstChar { it.uppercase() }))
                    return@launch
                }
                area.position
            } ?: here()
            val candidates = runCatching { catalogue.nearby(from, language = language).places }
                .onFailure { Log.w(TAG, "catálogo para el itinerario: $it") }
                .getOrDefault(emptyList())
                // Lo que se narra tiene que estar en el idioma del conductor: en el
                // coche no hay modelo que traduzca.
                .filter { it.contentLanguage == null || it.contentLanguage == language }
            val proposal = ItineraryDesigner.plan(from, candidates, request, profiles.load(), nowMinute())
            Log.i(TAG, "$request → ${proposal.stops.size} paradas, ${proposal.minutes} min, comida tras ${proposal.mealAfter}")
            if (proposal.stops.isEmpty()) {
                conversation.reset()
                voice.ask(Phrasebook.noItinerary(c))
                return@launch
            }
            conversation.proposed(proposal)
            _view.value = View(proposal, tour = null)
            memory.listed(proposal.stops)
            voice.ask(Phrasebook.proposeItinerary(c, proposal))
        }
    }

    /** Un sitio pedido: al itinerario a la vista, al final; sin ninguno, empieza uno con él. */
    private fun add(place: Place, c: Phrasebook.Context): String {
        conversation.edited(ItineraryEdit.Add(place, atEnd = true))?.let { return step(it, c) }
        editingId = null
        _library.value = null
        val proposal = ItineraryDesigner.startedWith(place, here(), nowMinute())
        conversation.proposed(proposal)
        _view.value = View(proposal, tour = null)
        memory.listed(proposal.stops)
        return voice.askBack(Phrasebook.itineraryStartedWith(c, place))
    }

    // ------------------------------------------------------------------ guardados

    private fun savedList(): List<SavedItinerary> = saved.all(here(), nowMinute())

    private fun keep(proposal: ItineraryProposal) {
        val id = editingId ?: saved.newId().also { editingId = it }
        saved.save(id, proposal)
    }

    /** Los guardados en pantalla y, sobre todo, dichos: cuál empezar. */
    private fun openLibrary(list: List<SavedItinerary>, c: Phrasebook.Context): String {
        planJob?.cancel()
        _library.value = list
        return voice.askBack(Phrasebook.savedItineraries(c, list))
    }

    /** Lo elegido de los guardados: empezarlo, verlo o borrarlo. */
    private fun choose(list: List<SavedItinerary>, choice: ItineraryLibrary.Choice, c: Phrasebook.Context): String {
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
        tourStartedAt = SystemClock.elapsedRealtime()
        visited.clear()
        heard.clear()
        mealAfter = proposal.mealAfter
        arrivedAt = null
        clearOffers()
        _view.value = View(proposal, tour)
        memory.listed(proposal.stops)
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
        Log.i(TAG, "llegada a ${stop.name} (parada ${current.index + 1} de ${current.stops.size})")
        visited += stop.id
        profiles.update { it.visited(listOf(stop)) }
        val c = context()
        if (catalogue.textFor(stop, language).isNullOrBlank()) {
            advance(c)
            return
        }
        storyOffered = stop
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
        // Buscar dónde comer es lo que mejor hace el navegador.
        val query = language.say(en = "restaurant", es = "restaurante", it = "ristorante")
        voice.search(query)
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
            return voice.askBack(Phrasebook.lunchTime(c))
        }
        val next = current.advanced() ?: return finish(c)
        tour = next
        arrivedAt = null
        plan?.let { _view.value = View(it, next) }
        // Como al empezar: primero qué viene y qué hay de camino, luego la ruta.
        val reply = Phrasebook.nextStop(c, next.current, next.isLast, onTheWay(next.current, next.stops))
        voice.say(reply) { voice.route(next.stops.drop(next.index)) }
        return reply
    }

    private fun finish(c: Phrasebook.Context): String {
        val minutes = ((SystemClock.elapsedRealtime() - tourStartedAt) / 60_000).toInt()
        val reply = Phrasebook.itineraryFinished(c, visited.size, heard.size, minutes)
        tour = null
        plan = null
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

    private fun context() = Phrasebook.Context(here(), around(), memory, language)

    private fun nowMinute(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

    private fun Voice.sayBack(text: String): String = text.also { say(it) }
    private fun Voice.askBack(text: String): String = text.also { ask(it) }

    private companion object {
        const val TAG = "SWItinerary"

        /** A esta distancia de la parada se da por llegado: el GPS de un coche no afina más. */
        const val ARRIVAL_METERS = 150.0
    }
}
