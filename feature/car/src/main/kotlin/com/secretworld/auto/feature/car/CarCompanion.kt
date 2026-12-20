package com.secretworld.auto.feature.car

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.CategoryScan
import com.secretworld.auto.core.data.CitySearch
import com.secretworld.auto.core.data.NominatimAreas
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.core.data.OsmPlaceSearch
import com.secretworld.auto.core.data.DeviceIdentity
import com.secretworld.auto.core.data.PlaceCache
import com.secretworld.auto.core.data.SecretWorldApi
import com.secretworld.auto.core.data.WikipediaPlaces
import com.secretworld.auto.core.platform.DeviceVehicleSource
import com.secretworld.auto.core.platform.NetworkWatcher
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.ItineraryRequests
import com.secretworld.auto.domain.Area
import com.secretworld.auto.domain.Ambiguity
import com.secretworld.auto.domain.ConversationMemory
import com.secretworld.auto.domain.GrammarIntentResolver
import com.secretworld.auto.domain.IntentPrompt
import com.secretworld.auto.domain.IntentResolver
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.LayeredIntentResolver
import com.secretworld.auto.domain.LlmIntentResolver
import com.secretworld.auto.domain.Resolution
import com.secretworld.auto.domain.VoiceCommand
import com.secretworld.auto.domain.VoiceGrammar
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.PassingBy
import com.secretworld.auto.domain.Phrasebook
import com.secretworld.auto.domain.PlaceFacts
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.VehicleState
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.voice.AndroidTtsSpeaker
import com.secretworld.auto.feature.voice.Gemma4Download
import com.secretworld.auto.feature.voice.RemoteLanguageModel
import com.secretworld.auto.feature.voice.SharedRemoteLanguageModel
import com.secretworld.auto.feature.voice.NarrationController
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Lo que hace Secret World en el coche, sin pantalla: dónde está el coche, qué
 * hay alrededor y qué se va a ver ahora.
 *
 * Es lo mismo que hace la app de Pleos —la lista que sigue al coche cada
 * [NEAR_REFRESH_METERS], los avisos al pasar con [PassingBy] y las frases de
 * [Phrasebook]—, separado de la pantalla: en Android Auto las pantallas son
 * plantillas que dibuja el coche, y lo que cuenta la app sigue sonando aunque el
 * conductor tenga el navegador delante.
 */
class CarCompanion(
    context: Context,
    private val scope: CoroutineScope,
    /** Desde el coche, o solo en el móvil ([PhoneVoice]): sin coche no se empiezan recorridos. */
    val driving: Boolean = true,
) {

    private val context = context.applicationContext

    val language: VoiceLanguage = VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH

    private val vehicle = DeviceVehicleSource(context, ROME)
    private val catalogue = CatalogueRepository(
        // Las cien primeras de una ciudad tardan más que lo de alrededor.
        SecretWorldApi.create(DeviceIdentity.of(context), readSeconds = 30),
        wikipedia = WikipediaPlaces(),
        cache = PlaceCache(context.filesDir),
        ownLanguageOnly = true,
        everything = true,
        moving = true,
    )
    /** La ciudad entera con lo más conocido, como en el teléfono y guardado en el mismo sitio. */
    private val city = CatalogueRepository(
        SecretWorldApi.create(DeviceIdentity.of(context), readSeconds = 30),
        wikipedia = WikipediaPlaces(famous = true),
        cache = PlaceCache(context.filesDir),
        ownLanguageOnly = true,
        everything = true,
    )
    val narration = NarrationController(context, catalogue, scope, language, speaker = AndroidTtsSpeaker(context))

    private val memory = ConversationMemory()
    private val passingBy = PassingBy()

    /**
     * Lo que la voz pide hacer en la pantalla del coche: enseñar un sitio, abrir
     * el navegador o volver a escuchar. Lo pone la sesión.
     */
    interface Actions {
        fun show(place: Place)
        fun navigate(place: Place)
        fun route(stops: List<Place>)
        fun search(query: String)

        /** Los sitios de alrededor, para elegir una parada. */
        fun pickStop()
        fun listenAgain()

        /** «¿Qué hay cerca?»: en el móvil, el mapa de lo de alrededor. En el coche ya se ve. */
        fun nearby() = Unit
    }

    var actions: Actions? = null

    private val grammar = GrammarIntentResolver(language)

    /**
     * La gramática y, para lo que ella no entiende o puede entender mal —una
     * negación, un cambio de idea—, Gemma 4 en el teléfono, si está instalado.
     * Como en Pleos: el modelo solo elige la orden; lo que se dice sale del
     * [Phrasebook]. Si tarda más de [MODEL_TIMEOUT_MS], vale la gramática.
     */
    private var resolver: IntentResolver = LayeredIntentResolver(grammar, fallback = null)

    private var model: RemoteLanguageModel? = null

    /** El sitio que se acaba de ofrecer —«¿te llevo o te la cuento?»—, esperando el sí. */
    private var offered: Place? = null

    val state: StateFlow<VehicleState> = vehicle.state

    private val _nearby = MutableStateFlow<List<Place>>(emptyList())

    /** Lo de alrededor, del más cercano al más lejano. */
    val nearby: StateFlow<List<Place>> = _nearby.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _offer = MutableStateFlow<Place?>(null)

    /** El sitio por el que se acaba de pasar, mientras se espera el sí o el no. */
    val offer: StateFlow<Place?> = _offer.asStateFlow()

    /**
     * Lo buscado —restaurantes, pizzerías—, mientras se ve: en el mapa, numerado, y
     * en la lista. [title], qué y, si se dijo, dónde: «Hoteles · Bocagrande».
     * [elsewhere], en una zona que no es la del coche. [searching] mientras el radar
     * sigue buscando.
     */
    data class Found(val title: String, val results: List<Place>, val searching: Boolean, val elsewhere: Boolean = false)

    private val _found = MutableStateFlow<Found?>(null)
    val found: StateFlow<Found?> = _found.asStateFlow()
    private val areas = NominatimAreas()
    private val cities = CitySearch(context, language, areas)
    private val scanner = CategoryScan(
        PlaceCache(context.filesDir).caching(OsmPlaceSearch(areas, language, OsmEndpoints()), language),
        areas,
        language,
    )
    private var findJob: Job? = null

    private val network = NetworkWatcher(context)

    /** Si hay internet ahora mismo. */
    val online: StateFlow<Boolean> get() = network.connected

    /** Sube cada vez que vuelve la red: lo que no llegó se puede volver a pedir. */
    val comebacks: StateFlow<Int> get() = network.comebacks

    /** Lo que se guarda por adelantado para cuando no haya red. */
    private val offline = CarOffline(context, scope, catalogue, scanner, network, language)
    private var zoneJob: Job? = null

    /** Todo lo de la zona; [nearby] es lo más cercano de esto. */
    private var around: List<Place> = emptyList()
    private var anchor: Coordinates? = null
    private var zoneKey: String? = null
    private val cued = mutableSetOf<String>()
    private var lastCueAt = 0L
    private var offerTimeout: Job? = null
    private var started = false

    private val itineraries = CarItineraries(
        context, scope, catalogue, city, language, memory,
        here = { state.value.position },
        around = { (_nearby.value + around).distinctBy { it.id } },
        voice = object : CarItineraries.Voice {
            override fun say(text: String, then: (() -> Unit)?) {
                narration.say(text) { then?.let { scope.launch { it() } } }
            }

            override fun ask(text: String) {
                this@CarCompanion.ask(text)
            }

            override fun navigate(place: Place) {
                actions?.navigate(place)
            }

            override fun route(stops: List<Place>) {
                actions?.route(stops)
            }

            override fun pickStop() {
                actions?.pickStop()
            }

            // Dónde comer: en la app, como al explorar, sin dejar el recorrido.
            override fun eat() = find(CarCategory.RESTAURANT)

            override fun narrate(place: Place) = listen(place)
        },
        online = { network.online },
        onTour = { stops ->
            when {
                stops == null -> offline.tourEnded()
                // Hasta la primera posición de verdad se está en Roma: desde la primera parada.
                vehicle.located -> offline.tour(state.value.position, stops)
                else -> offline.tour(stops.first().position, stops)
            }
        },
        driving = driving,
        locate = { area, here -> locate(area, here) },
    )

    /** El itinerario en pantalla: la propuesta o el recorrido en marcha. */
    val itinerary: StateFlow<CarItineraries.View?> get() = itineraries.view

    /** Los guardados, mientras se elige uno. */
    val savedItineraries get() = itineraries.library

    fun startItinerary() = itineraries.startShown()
    fun nextStop() = itineraries.nextStop()
    fun endItinerary() = itineraries.end()
    fun answerLunch(yes: Boolean) = itineraries.answerLunch(yes)
    fun eatAt(place: Place) = itineraries.eatAt(place)

    /** Lo que se pregunta para armar un itinerario, para contestarlo también tocando. */
    val question get() = itineraries.question

    /** Lo que se está armando, mientras se arma. */
    val planning get() = itineraries.planning
    fun fillItinerary(answer: ItineraryRequest) = itineraries.fill(answer)
    fun closeQuestion() = itineraries.questionClosed()
    fun startSaved(index: Int) = itineraries.startSaved(index)
    fun showItineraries() = itineraries.showLibrary()
    fun openSaved(index: Int) = itineraries.openSaved(index)
    fun suggestItinerary() = itineraries.suggest()
    fun startManualItinerary() {
        actions?.pickStop()
        itineraries.startManual()
    }
    fun addStop(place: Place) = itineraries.addStop(place)
    fun stopCandidates() = itineraries.candidates()
    fun closeItinerary() = itineraries.dismissed()
    fun closeLibrary() = itineraries.libraryClosed()

    /** Los recorridos propuestos, mientras se elige uno. */
    val routes get() = itineraries.routes
    fun pickRoute(index: Int) = itineraries.pickRoute(index)
    fun moreRoutes() = itineraries.moreRoutes()
    fun closeRoutes() = itineraries.routesClosed()

    fun start() {
        if (started) return
        started = true
        network.start()
        vehicle.start()
        // El recorrido en marcha es del coche: el móvil solo no lo retoma.
        if (driving) itineraries.restore()
        scope.launch { vehicle.state.collect(::onMove) }
        // Volvió la red: lo de esta zona, que sin ella pudo quedarse a medias.
        scope.launch { network.comebacks.drop(1).collect { loadZone(state.value.position) } }
        // El modelo, cuando esté en el teléfono —ya instalado, o al acabar de
        // bajarse— y el conductor quiera usarlo. Si lo apaga, se suelta.
        scope.launch {
            combine(Gemma4Download.state(context), CarSettings.understanding(context)) { download, on ->
                on && download == Gemma4Download.State.Installed
            }.distinctUntilChanged().collect { use -> if (use) attachModel() else detachModel() }
        }
    }

    fun release() {
        findJob?.cancel()
        itineraries.release()
        vehicle.stop()
        network.stop()
        narration.release()
        model?.release()
        model = null
    }

    /**
     * Carga Gemma 4 en su proceso y le deja procesadas las instrucciones, que es
     * lo caro. Hasta que esté, la gramática atiende sola.
     */
    private fun attachModel() {
        if (model != null) return
        val gemma = SharedRemoteLanguageModel.get(context)
        model = gemma
        resolver = LayeredIntentResolver(
            grammar = grammar,
            fallback = LlmIntentResolver(gemma, position = { state.value.position }, language = language, speaks = false) {
                Log.w(TAG, "el modelo no contestó: $it")
            },
            timeoutMs = MODEL_TIMEOUT_MS,
        )
        scope.launch {
            val started = SystemClock.elapsedRealtime()
            gemma.load()
                .onSuccess {
                    Log.i(TAG, "modelo ${gemma.name} cargado en ${SystemClock.elapsedRealtime() - started} ms")
                    gemma.warm(IntentPrompt.PREFIX)
                    Log.i(TAG, "modelo listo en ${SystemClock.elapsedRealtime() - started} ms")
                }
                .onFailure { Log.w(TAG, "modelo ${gemma.name} no disponible: $it") }
        }
    }

    /** Sin el modelo: la gramática sola, y el proceso de Gemma 4 libera su memoria. */
    private fun detachModel() {
        val gemma = model ?: return
        model = null
        resolver = LayeredIntentResolver(grammar, null)
        gemma.release()
        Log.i(TAG, "modelo apagado desde los ajustes")
    }

    fun textFor(place: Place): String? = catalogue.textFor(place, language)

    /**
     * Busca lo de [category] alrededor, como el radar de Pleos. [speak]: pedido
     * de viva voz, así que se dicen los primeros y se escucha cuál.
     */
    fun find(category: CarCategory, speak: Boolean = false) {
        find(category.words(language), category.id, area = null, speak)
    }

    /** Busca [words] alrededor o en [area] —un barrio, el centro, otra ciudad—, y lo enseña en el mapa y en la lista. */
    /** @param said lo que se dice al empezar, si [speak]; lo encontrado espera a que termine de decirse. */
    private fun find(words: String, category: String?, area: String?, speak: Boolean, said: String? = null) {
        findJob?.cancel()
        areaMissed = null
        val what = words.replaceFirstChar { it.uppercase() }
        val named = area?.let(::spokenArea)
        _found.value = Found(listOfNotNull(what, named?.replaceFirstChar { it.uppercase() }).joinToString(" · "), emptyList(), searching = true, elsewhere = area != null)
        findJob = scope.launch {
            val here = state.value.position
            // Se dice qué se busca mientras se busca; lo encontrado espera a que termine de decirlo.
            val announced = CompletableDeferred<Unit>()
            if (speak && said != null) narration.say(said) { announced.complete(Unit) } else announced.complete(Unit)
            val where = area?.let { locate(it, here) }
            if (area != null && where == null) withTimeoutOrNull(ANNOUNCE_WAIT_MS) { announced.await() }
            if (area != null && where == null) {
                _found.value = null
                val c = Phrasebook.Context(here, _nearby.value, memory, language, driving)
                if (!network.online) {
                    say(Phrasebook.offline(c))
                } else {
                    areaMissed = words to category
                    ask(Phrasebook.itineraryAreaNotFound(c, named.orEmpty()))
                }
                return@launch
            }
            val title = listOfNotNull(what, where?.name).joinToString(" · ")
            val results = try {
                scanner.scan(words, category, where?.position ?: here, within = where?.bounds)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "no se pudo buscar $words", e)
                emptyList()
            }
            // El radar es redondo y el barrio no: si dentro hay, solo lo de dentro. Si no hay, lo de al lado, sin decir que es de allí.
            val inside = where?.bounds?.let { bounds -> results.filter { it.position in bounds } }
            val shown = (inside?.ifEmpty { null } ?: results).let { if (where != null) PlaceFacts.ranked(it, where.position) else it }
            val missing = inside != null && inside.isEmpty()
            Log.i(TAG, "«$words»${where?.let { " en ${it.name}" }.orEmpty()}: ${shown.size} resultados")
            _found.value = Found(if (missing) what else title, shown, searching = false, elsewhere = where != null)
            memory.listed(shown)
            if (!speak) return@launch
            withTimeoutOrNull(ANNOUNCE_WAIT_MS) { announced.await() }
            val c = Phrasebook.Context(here, _nearby.value, memory, language, driving)
            if (shown.isEmpty()) say(if (network.online) Phrasebook.nothingFound(c, words, where?.name) else Phrasebook.offline(c)) else ask(Phrasebook.found(c, words, shown.take(SEARCH_SPOKEN), area = where?.name?.takeIf { !missing }, total = shown.size, beside = where?.name?.takeIf { missing }))
        }
    }

    /** Lo que se ve en la pantalla del móvil, y el que está delante: se puede nombrar o decir «este». */
    var screenPlaces: () -> List<Place> = { emptyList() }
    var focusedPlace: () -> Place? = { null }

    /** Lo que se mira en el mapa del móvil, para buscar ahí lo que se nombre. */
    fun lookingAt(where: () -> Coordinates?) {
        itineraries.lookingAt = where
    }

    /** Uno guardado abierto en el móvil: lo que se añada va a él. */
    fun editItinerary(item: SavedItinerary) = itineraries.edit(item)

    /** El guardado que se está cambiando, si alguno. */
    val editingItinerary: String? get() = itineraries.editingSaved

    /** Cuántos de alrededor se han dicho, si es lo último que se dijo: «dime más» sigue desde ahí. */
    private var nearbyTold = 0

    /** Lo que se buscaba en una zona que no se encontró: lo siguiente que se diga puede ser la zona, dicha de otra forma. */
    private var areaMissed: Pair<String, String?>? = null

    private fun spokenArea(area: String): String =
        if (area == VoiceGrammar.CITY_CENTRE) Phrasebook.cityCentre(Phrasebook.Context(state.value.position, emptyList(), memory, language, driving))
        else area.replaceFirstChar { it.uppercase() }

    /** Dónde está [area]: un barrio de por aquí o, si no hay ninguno que se llame así, una ciudad. */
    private suspend fun locate(area: String, here: Coordinates): Area? {
        val near = runCatching { areas.locate(area, here, language) }.getOrNull()
        if (area == VoiceGrammar.CITY_CENTRE || near != null && sameName(near.name, area)) return near
        // «Hoteles en Sevilla», lejos de ella: que no gane un bar de aquí que se llama parecido.
        val city = runCatching { cities.find(area) {} }.getOrNull().orEmpty().firstOrNull { sameName(it.name, area) }
        return city?.let { Area(it.name, it.position) } ?: near
    }

    private fun sameName(a: String, b: String): Boolean = plain(a) == plain(b)

    private fun plain(name: String): String =
        java.text.Normalizer.normalize(name.lowercase(), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

    /** Se cerró la lista de lo buscado. */
    fun closeFound() {
        findJob?.cancel()
        _found.value = null
    }

    fun listen(place: Place) {
        memory.focusOn(place)
        itineraries.heard(place)
        narration.listen(place)
    }

    /** Sí al aviso: la historia entera. */
    fun accept() {
        val place = _offer.value ?: return
        clearOffer()
        listen(place)
    }

    fun decline() = clearOffer()

    /** Se habla encima de lo que sonaba: lo que se pide ahora manda. */
    fun interrupt() {
        if (narration.state.value !is NarrationController.State.Idle) narration.stop()
    }

    /** «Sícret» a secas: contesta y escucha lo que viene. */
    fun wake() {
        ask(language.say(en = "Yes?", es = "¿Sí?", it = "Sì?"))
    }

    /**
     * Lo que dijo el conductor, en todas las lecturas del reconocedor. Lo
     * entiende la gramática —la misma de Pleos— y se hace lo que pide.
     */
    suspend fun hear(readings: List<String>) {
        val order = readings.firstOrNull() ?: return
        // En el móvil, también lo que se ve en su pantalla: «agrega la Tate Modern» mirando Londres.
        val candidates = (screenPlaces() + _nearby.value + around).distinctBy { it.id }
        val understood = readings.map { grammar.resolve(it, candidates, memory) }
            .filter { it.command !is VoiceCommand.NotUnderstood }
        fun picksListed(command: VoiceCommand) = when (command) {
            is VoiceCommand.TakeMeThere -> command.place in memory.listed
            is VoiceCommand.ChooseAction -> command.place in memory.listed
            is VoiceCommand.TellMeAbout -> command.place in memory.listed
            else -> false
        }
        // «No encuentro esa zona»: un nombre suelto es la zona, dicha otra vez.
        areaMissed?.let { (words, category) ->
            areaMissed = null
            val area = order.trim().trimEnd('.', '?', '!').replace(AREA_OPENING, "")
            val bare = understood.isEmpty() || understood.first().command is VoiceCommand.NavigateToNamed
            if (bare && area.isNotEmpty() && area.split(' ').size <= 5) {
                val reply = Phrasebook.searchingIn(Phrasebook.Context(state.value.position, _nearby.value, memory, language, driving), words, spokenArea(area))
                find(words, category, area.lowercase(), speak = true, said = reply)
                Log.i(TAG, "«$order» → zona · «$reply»")
                memory.remember(order, reply)
                return
            }
        }
        // «Dime más» justo tras lo de alrededor: los tres siguientes.
        val told = nearbyTold
        nearbyTold = 0
        if (told > 0 && MORE_PLACES.containsMatchIn(order) && !TELLING.containsMatchIn(order) && order.trim().split(Regex("\\s+")).size <= MORE_WORDS) {
            val next = _nearby.value.drop(told).take(LISTED)
            // Se recuerdan todos los dichos: «el cuarto» es el cuarto de la lista entera.
            memory.listed(_nearby.value.take(told + next.size))
            if (next.isNotEmpty()) nearbyTold = told + next.size
            val c = Phrasebook.Context(state.value.position, _nearby.value, memory, language, driving)
            val reply = Phrasebook.nearbyMore(c, next, left = _nearby.value.size - told - next.size)
            ask(reply)
            Log.i(TAG, "«$order» → más de alrededor · «$reply»")
            memory.remember(order, reply)
            return
        }
        // «Agrega este»: el sitio que se está mirando en la pantalla del móvil.
        if (ItineraryRequests.addsThis(order)) focusedPlace()?.let { place ->
            val reply = itineraries.addStop(place).orEmpty()
            Log.i(TAG, "«$order» → añadir el que se ve (${place.name}) · «$reply»")
            if (reply.isNotEmpty()) memory.remember(order, reply)
            return
        }
        val started = SystemClock.elapsedRealtime()
        // Antes que como una orden suelta, puede ser la respuesta a algo del
        // itinerario: "el segundo" con los guardados delante, "sí" a seguir.
        // Un sí o un no justo después de un aviso u ofrecimiento contesta a eso.
        val grammarSays = understood.firstOrNull()?.command
        val answersOffer = (offered != null || _offer.value != null) &&
            (grammarSays == VoiceCommand.Yes || grammarSays == VoiceCommand.No)
        if (!answersOffer) {
            val c = Phrasebook.Context(state.value.position, _nearby.value, memory, language, driving)
            itineraries.hear(order, grammarSays, c)?.let { reply ->
                Log.i(TAG, "«$order» → itinerario · «$reply»")
                if (reply.isNotEmpty()) memory.remember(order, reply)
                return
            }
        }
        // «Agrega el Museo Británico» y no es de lo que se ve ni de alrededor: se busca por su
        // nombre, sin esperar al modelo.
        val added = ItineraryRequests.addedName(order)
        if (added != null && understood.none { it.command is VoiceCommand.AddToItinerary }) {
            val reply = itineraries.addByName(added)
            Log.i(TAG, "«$order» → añadir por nombre «$added» · «$reply»")
            memory.remember(order, reply)
            return
        }
        val resolution = if (Ambiguity.of(order)) {
            resolver.resolve(order, candidates, memory)
        } else {
            understood.firstOrNull { picksListed(it.command) }
                ?: understood.firstOrNull { it.command is VoiceCommand.NavigateToNamed || it.command is VoiceCommand.TakeMeThere }
                ?: understood.firstOrNull()
                ?: resolver.resolve(order, candidates, memory)
        }
        val c = Phrasebook.Context(state.value.position, _nearby.value, memory, language, driving)
        val reply = obey(resolution, c)
        Log.i(TAG, "«$order» → ${resolution.command::class.simpleName} en ${SystemClock.elapsedRealtime() - started} ms (modelo ${model?.let { if (it.ready) "listo" else "cargando" } ?: "ausente"}) · «$reply»")
        if (reply.isNotEmpty()) memory.remember(order, reply)
    }

    /** Hace lo que se pidió y devuelve lo que se dice. Lo mismo que en Pleos, con las plantillas del coche. */
    private fun obey(resolution: Resolution, c: Phrasebook.Context): String {
        val said = resolution.reply
        val passing = _offer.value
        itineraries.obey(resolution.command, c)?.let { return it }
        return when (val command = resolution.command) {
            is VoiceCommand.TellMeAbout -> tell(command.place, c, said)

            is VoiceCommand.ChooseAction -> {
                memory.focusOn(command.place)
                offered = command.place
                val reply = if (textFor(command.place).isNullOrBlank()) {
                    Phrasebook.offerRoute(c, command.place)
                } else {
                    Phrasebook.chooseAction(c, command.place)
                }
                ask(reply)
            }

            is VoiceCommand.WhichOne -> {
                memory.listed(command.places, choosing = true)
                ask(Phrasebook.whichOne(c, command.places))
            }

            VoiceCommand.WhatIsNearby -> {
                val near = _nearby.value.take(LISTED)
                memory.listed(near)
                nearbyTold = near.size
                actions?.nearby()
                val reply = said ?: if (near.isEmpty()) Phrasebook.nothingNearby(c) else Phrasebook.nearby(c, near, total = _nearby.value.size)
                if (near.isEmpty()) say(reply) else ask(reply)
            }

            VoiceCommand.TellMeMore -> say(said ?: Phrasebook.noMore(c))

            is VoiceCommand.TakeMeThere -> {
                val target = command.place ?: memory.focus ?: memory.listed.firstOrNull()
                if (target == null) {
                    ask(Phrasebook.noDestination(c))
                } else {
                    // El navegador anuncia la ruta él mismo: aquí, en silencio.
                    actions?.navigate(target)
                    Phrasebook.routingTo(c, target)
                }
            }

            is VoiceCommand.NavigateToNamed -> {
                actions?.search(listOfNotNull(command.name, command.area).joinToString(", "))
                Phrasebook.lookingFor(c, command.name)
            }

            is VoiceCommand.FindPlaces -> {
                // Como en Pleos: se busca aquí, alrededor o en la zona que diga, y se
                // enseña en el mapa. El navegador, solo para ir.
                val id = VoiceGrammar.searchCategoryOf(command.query)
                val reply = command.area?.let { Phrasebook.searchingIn(c, command.query, spokenArea(it)) } ?: Phrasebook.searching(c, command.query)
                find(CarCategory.of(id)?.words?.invoke(language) ?: command.query, id, command.area, speak = true, said = reply)
                reply
            }

            VoiceCommand.Yes -> when {
                passing != null -> {
                    clearOffer()
                    tell(passing, c, null)
                }
                offered != null -> {
                    val place = offered!!
                    offered = null
                    actions?.navigate(place)
                    Phrasebook.routingTo(c, place)
                }
                else -> ask(language.say(en = "Go ahead.", es = "Dime.", it = "Dimmi."))
            }

            VoiceCommand.No -> {
                offered = null
                clearOffer()
                say(said ?: Phrasebook.stopped(c))
            }

            VoiceCommand.Skip -> {
                narration.stop()
                clearOffer()
                val current = memory.focus ?: _nearby.value.firstOrNull()
                if (current == null) {
                    say(said ?: Phrasebook.nothingToSkip(c))
                } else {
                    cued += current.id
                    say(said ?: Phrasebook.skipped(c, current, _nearby.value.firstOrNull { it.id != current.id }))
                }
            }

            VoiceCommand.Stop, VoiceCommand.EndRoute -> {
                narration.stop()
                clearOffer()
                say(said ?: Phrasebook.stopped(c))
            }

            is VoiceCommand.SwitchLanguage -> say(
                language.say(
                    en = "The language is chosen in the phone's settings.",
                    es = "El idioma se elige en los ajustes del teléfono.",
                    it = "La lingua si sceglie nelle impostazioni del telefono.",
                ),
            )

            // Los atiende [itineraries], arriba.
            is VoiceCommand.PlanItinerary,
            VoiceCommand.StartItinerary,
            VoiceCommand.ShowItineraries,
            is VoiceCommand.AddToItinerary,
            VoiceCommand.BuildItinerary,
            VoiceCommand.ForgetProfile,
            -> ""

            is VoiceCommand.Clarify -> ask(command.question)

            is VoiceCommand.NotUnderstood -> say(Phrasebook.notUnderstood(c))
        }
    }

    /** Contar un sitio: una entrada corta y la historia, con su ficha delante. */
    private fun tell(place: Place, c: Phrasebook.Context, said: String?): String {
        memory.focusOn(place)
        if (textFor(place).isNullOrBlank()) {
            offered = place
            return ask(Phrasebook.offerRoute(c, place))
        }
        actions?.show(place)
        val intro = said ?: Phrasebook.playing(c, place)
        narration.say(intro) { narration.listen(place) }
        return intro
    }

    private fun say(text: String): String {
        narration.say(text)
        return text
    }

    /** Se pregunta algo: al terminar de decirlo, se escucha la respuesta. */
    private fun ask(text: String): String {
        narration.say(text) { scope.launch { actions?.listenAgain() } }
        return text
    }

    private fun onMove(state: VehicleState) {
        // El catálogo se pide por zona; reordenar es cada pocos cientos de metros.
        val key = "%.2f,%.2f".format(Locale.ROOT, state.position.latitude, state.position.longitude)
        if (key != zoneKey) {
            zoneKey = key
            loadZone(state.position)
        }
        val last = anchor
        if (last == null || state.position.distanceTo(last) > NEAR_REFRESH_METERS) reorder(state)
        itineraries.onMove(state.position)
        checkPassingBy(state)
    }

    /**
     * Pide lo de la zona de [position]: de la red o, sin ella, lo guardado. Si no
     * hay ni una cosa ni la otra, se queda lo que hubiera y se insiste un rato;
     * al volver la red se vuelve a pedir.
     */
    private fun loadZone(position: Coordinates) {
        zoneJob?.cancel()
        zoneJob = scope.launch {
            for (wait in RETRY_MS) {
                // Lo que va llegando, ya se enseña: el catálogo entero tarda más.
                val result = catalogue.nearby(position, language = language) { early ->
                    val first = narratable(early, position)
                    if (first.isNotEmpty() && around.none { position.distanceTo(it.position) < NEAR_REFRESH_METERS * 10 }) {
                        around = first
                        _loading.value = false
                        reorder(state.value)
                    }
                }
                val found = narratable(result, position)
                val fallback = result.source == CatalogueRepository.Source.FALLBACK
                if (found.isNotEmpty() || !fallback) around = found
                _loading.value = false
                reorder(state.value)
                if (!fallback) {
                    // Hasta la primera posición de verdad se está en Roma: eso no se guarda.
                    if (vehicle.located) offline.passing(position, result.places)
                    return@launch
                }
                Log.w(TAG, "catálogo: ${result.failure} (${if (network.online) "con" else "sin"} red)")
                // Sin red no se insiste: ya avisará al volver.
                if (!network.online) return@launch
                delay(wait)
            }
        }
    }

    /**
     * Solo lo que tiene texto en el idioma del conductor: en Android Auto no hay
     * modelo que traduzca, y oír una historia en otro idioma con la voz del
     * teléfono no sirve.
     */
    private fun narratable(found: CatalogueRepository.Result, position: Coordinates): List<Place> =
        found.around(position)
            .filterNot(PlaceKinds::isCityGuide)
            .filter { it.contentLanguage == null || it.contentLanguage == language }

    private fun reorder(state: VehicleState) {
        if (around.isEmpty()) return
        anchor = state.position
        _nearby.value = around.sortedBy { state.position.distanceTo(it.position) }.take(MAX_NEARBY)
    }

    /**
     * Avisar de lo que se va a ver: lo mismo que en Pleos. Nunca encima de otra
     * cosa, ni más de uno cada [PASSING_GAP_MS].
     */
    private fun checkPassingBy(state: VehicleState) {
        val now = SystemClock.elapsedRealtime()
        if (!CarSettings.passingCues(context).value) return
        if (now - lastCueAt < PASSING_GAP_MS) return
        if (_offer.value != null || itineraries.waiting) return
        if (narration.silent.value || narration.state.value !is NarrationController.State.Idle) return
        // La parada del itinerario ya se ofrece al llegar.
        val stop = itineraries.currentStop?.id
        val cue = passingBy.next(state, around.filter { it.id != stop }, cued) ?: return
        cued += cue.place.id
        val text = catalogue.textFor(cue.place, language)
        if (text.isNullOrBlank()) return
        lastCueAt = now
        memory.focusOn(cue.place)
        val c = Phrasebook.Context(state.position, _nearby.value, memory, language, driving)
        val reply = Phrasebook.passingBy(c, cue.place, cue.side, PassingBy.teaser(text))
        Log.i(TAG, "${cue.side} ${cue.place.name}: $reply")
        _offer.value = cue.place
        offerTimeout?.cancel()
        offerTimeout = scope.launch {
            delay(OFFER_MS)
            clearOffer()
        }
        // Se le pregunta si quiere saber más: al terminar, se escucha el sí o el no.
        narration.say(reply) { if (_offer.value == cue.place) actions?.listenAgain() }
    }

    private fun clearOffer() {
        offerTimeout?.cancel()
        _offer.value = null
    }

    companion object {
        private const val TAG = "SWCar"

        /** Con red pero sin respuesta, cuánto se espera antes de volver a pedir la zona. */
        private val RETRY_MS = longArrayOf(10_000, 30_000, 60_000)
        /** «En Bocagrande», «el barrio Manga»: de la zona, el nombre. */
        private val AREA_OPENING = Regex("^(en |in |a |nel |nella )?((el|la|il|the) )?((barrio|zona|quartiere|neighbou?rhood|area) )?(de |di |of )?", RegexOption.IGNORE_CASE)
        val ROME = Coordinates(41.8859, 12.4850)

        /** Cada cuánto se reordena lo de alrededor mientras el coche avanza. */
        const val NEAR_REFRESH_METERS = 300.0

        /** Una lista en el coche es corta: el conductor no la recorre. */
        const val MAX_NEARBY = 6

        /** Entre un aviso al pasar y el siguiente, como poco. */
        const val PASSING_GAP_MS = 45_000L

        /** Lo que se espera al modelo: el mismo límite que el asistente de Pleos. */
        const val MODEL_TIMEOUT_MS = 7_000L

        /** Lo que se enumera de viva voz: más no se recuerda conduciendo. */
        const val LISTED = 3

        /** «Dime más», «los siguientes», «otros»: corto, para no tomar una orden por esto. */
        val MORE_PLACES = Regex("(?i)\\b(m[aá]s|siguientes|otros|sigue|more|next|others|altri|ancora|prossimi)\\b")
        const val MORE_WORDS = 5

        /** «Cuéntame más del convento» es la historia, no más sitios. */
        val TELLING = Regex("(?i)(cuent|cont[aá]|tell|raccont|habla|parla)")

        /** De lo buscado, cuántos se dicen en voz alta: la lista enseña más. */
        const val SEARCH_SPOKEN = 3

        /** Lo más que se espera a terminar «busco…» antes de decir lo encontrado. */
        const val ANNOUNCE_WAIT_MS = 6_000L

        /** Cuánto vale el sí después de un aviso. */
        const val OFFER_MS = 30_000L
    }
}
