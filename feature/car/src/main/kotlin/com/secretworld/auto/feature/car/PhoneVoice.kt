package com.secretworld.auto.feature.car

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.RadiusRequests
import com.secretworld.auto.domain.ScreenRequests
import com.secretworld.auto.feature.voice.NarrationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Hablarle al móvil sin coche: «Sícret, ¿qué hay cerca?» con la app abierta.
 *
 * Es el mismo acompañante del coche ([CarCompanion]) y la misma escucha
 * ([CarVoice]), sin pantallas del coche: lo que se pide se contesta de viva voz
 * y, para ir a un sitio, se abre el navegador del móvil. Solo con la app delante
 * —sin notificación ni micrófono en segundo plano— y nunca con Android Auto
 * conectado, que entonces escucha el coche.
 */
class PhoneVoice private constructor(context: Context) {

    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val companion = CarCompanion(app, scope, driving = false)
    private val voice = CarVoice(app, companion.language, scope, background = false)

    private val front = MutableStateFlow(false)

    /** Si se está escuchando ahora mismo: la app delante, con permiso, sin coche y con la escucha cargada. */
    val listening: StateFlow<Boolean> = combine(front, voice.ready) { shown, ready -> shown && ready }
        .let { flow ->
            val state = MutableStateFlow(false)
            scope.launch { flow.collect { state.value = it } }
            state.asStateFlow()
        }

    /** Lo que la voz abre en las pantallas del móvil. */
    sealed interface Screen {
        /** «Muéstrame los itinerarios». */
        data object Trips : Screen

        /**
         * Uno elegido o propuesto de viva voz. Si está guardado se reconoce por
         * sus paradas; si no, se enseña [proposal] para verlo antes de guardarlo.
         */
        data class Trip(val stops: List<String>, val proposal: ItineraryProposal, val savedId: String?) : Screen

        /** Los recorridos que propone la voz, para elegir. Se leen de [routes]. */
        data object Routes : Screen

        /** «Ve al inicio», «atrás», «abre los ajustes». */
        data class Go(val target: ScreenRequests.Target) : Screen

        /** «Amplía el radio», «hasta 5 kilómetros»: el mapa de alrededor, con otro alcance. */
        data class Radius(val change: RadiusRequests.Change) : Screen

        /** «Entra en Londres»: esa ciudad, en el mapa. */
        data class City(val name: String) : Screen

        /** «Hoteles en Bocagrande»: lo buscado, en el mapa. Se lee de [found]. */
        data object Found : Screen
    }

    private val _screens = MutableSharedFlow<Screen>(extraBufferCapacity = 4)
    val screens: SharedFlow<Screen> = _screens.asSharedFlow()

    /** Lo buscado de viva voz, mientras se ve: qué, dónde y lo encontrado. */
    val found: StateFlow<CarCompanion.Found?> get() = companion.found

    /** Dónde se está, para medir lo buscado cerca. */
    val here get() = companion.state.value.position

    /** Lo dice con la voz de la app: lo que contesta la pantalla. */
    fun say(text: String) = companion.narration.say(text)

    val language get() = companion.language

    private var shownPlaces: List<Place> = emptyList()
    private var shownFocus: Place? = null
    private var shownCenter: Coordinates? = null

    init {
        companion.screenPlaces = { shownPlaces }
        companion.focusedPlace = { shownFocus }
        companion.lookingAt { shownCenter }
    }

    /**
     * Lo que se ve en la pantalla: los sitios del mapa, el de la ficha de delante
     * y dónde se mira. «Agrega la Tate Modern» o «agrega este» van con esto.
     */
    fun showing(places: List<Place>, focused: Place?, center: Coordinates?) {
        shownPlaces = places
        shownFocus = focused
        shownCenter = center
    }

    /** Uno guardado abierto tocando: lo que se diga después que se añada va a él. */
    fun editing(trip: SavedItinerary) = companion.editItinerary(trip)

    /** Un itinerario pedido de viva voz, mientras se arma: para enseñar que se está pensando. */
    val planning: StateFlow<CarItineraries.Planning?> get() = companion.planning

    /** Se dejó de esperar tocando atrás: no se sigue armando. */
    fun stopPlanning() = companion.closeQuestion()

    /** Los recorridos propuestos de viva voz, mientras se eligen. */
    val routes get() = companion.routes

    /** Elegido tocando, como si se hubiera dicho «el segundo». */
    fun pickRoute(index: Int) {
        companion.pickRoute(index)
    }

    fun moreRoutes() {
        companion.moreRoutes()
    }

    fun closeRoutes() = companion.closeRoutes()

    /** Se cerró el mapa de lo buscado tocando. */
    fun closeFound() = companion.closeFound()

    /** Se dejó la lista de guardados tocando: la voz ya no está eligiendo entre ellos. */
    fun tripsClosed() {
        if (companion.savedItineraries.value != null) companion.closeLibrary()
    }

    private var started = false
    private var debugReceiver: BroadcastReceiver? = null

    init {
        voice.onHeard = { readings ->
            companion.interrupt()
            when {
                readings.isEmpty() -> companion.wake()
                !go(readings.first()) -> scope.launch { companion.hear(readings) }
            }
        }
        scope.launch {
            companion.narration.state.collect { voice.speaking(it !is NarrationController.State.Idle) }
        }
        scope.launch {
            companion.savedItineraries.map { it != null }.distinctUntilChanged().collect { if (it) _screens.emit(Screen.Trips) }
        }
        scope.launch {
            companion.found.map { it?.title }.distinctUntilChanged().collect { if (it != null) _screens.emit(Screen.Found) }
        }
        scope.launch {
            companion.itinerary.map { view -> view?.proposal }.distinctUntilChanged { a, b -> a?.stops?.map { it.id } == b?.stops?.map { it.id } }
                .collect { proposal -> if (proposal != null) _screens.emit(Screen.Trip(proposal.stops.map { it.id }, proposal, companion.editingItinerary)) }
        }
        scope.launch {
            companion.routes.map { it != null }.distinctUntilChanged().collect { if (it) _screens.emit(Screen.Routes) }
        }
        companion.actions = object : CarCompanion.Actions {
            // En el móvil no hay pantallas del coche: lo que se ve lo cuenta la voz.
            override fun show(place: Place) = Unit
            override fun navigate(place: Place) {
                open("google.navigation:q=${place.position.latitude},${place.position.longitude}", "geo:${place.position.latitude},${place.position.longitude}")
            }

            override fun route(stops: List<Place>) {
                stops.firstOrNull()?.let(::navigate)
            }

            override fun search(query: String) {
                open("geo:0,0?q=${Uri.encode(query)}")
            }

            override fun pickStop() = Unit
            override fun listenAgain() = voice.listenNow()
            override fun nearby() {
                _screens.tryEmit(Screen.Go(ScreenRequests.Target.NEAR))
            }
        }
    }

    private val hasPermission: Boolean
        get() = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** La app está delante: a escuchar, si hay permiso y no hay coche. */
    fun resume() {
        if (CarLaunch.connected || !hasPermission) {
            pause()
            return
        }
        if (!started) {
            started = true
            companion.start()
            voice.prepare()
            listenToDebugPhrases()
        }
        front.value = true
        voice.watch()
        Log.i(TAG, "el móvil escucha")
    }

    /** La app deja de estar delante, o se conecta el coche: ni se escucha ni se habla. */
    fun pause() {
        if (!front.value) return
        front.value = false
        voice.unwatch()
        companion.interrupt()
        Log.i(TAG, "el móvil deja de escuchar")
    }

    /** Si lo oído es moverse de pantalla: se mueve y dice a dónde. */
    private fun go(heard: String): Boolean {
        RadiusRequests.parse(heard)?.let { change ->
            Log.i(TAG, "«$heard» → radio $change")
            _screens.tryEmit(Screen.Radius(change))
            return true
        }
        ScreenRequests.city(heard)?.let { name ->
            Log.i(TAG, "«$heard» → ciudad «$name»")
            _screens.tryEmit(Screen.City(name))
            return true
        }
        val target = ScreenRequests.parse(heard) ?: return false
        Log.i(TAG, "«$heard» → pantalla $target")
        if (target == ScreenRequests.Target.HOME || target == ScreenRequests.Target.BACK) tripsClosed()
        _screens.tryEmit(Screen.Go(target))
        companion.narration.say(ScreenRequests.arrived(target, companion.language))
        return true
    }

    /** Abre el navegador del móvil: Google Maps, o el que haya. */
    private fun open(vararg uris: String) {
        for (uri in uris) {
            val intent = Intent(Intent.ACTION_VIEW, uri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { app.startActivity(intent) }.isSuccess) return
        }
        Log.w(TAG, "no hay navegador para ${uris.first()}")
    }

    /** Como en el coche, solo en pruebas: `adb shell am broadcast -a com.secretworld.auto.DEBUG_HEAR_PHONE -p <paquete> --es text "…"`. */
    private fun listenToDebugPhrases() {
        if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 || debugReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val text = intent.getStringExtra("text")?.takeIf { it.isNotBlank() } ?: return
                if (!front.value) return
                Log.i(TAG, "frase de prueba: $text")
                companion.interrupt()
                if (!go(text)) scope.launch { companion.hear(listOf(text)) }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(DEBUG_HEAR), ContextCompat.RECEIVER_EXPORTED)
        debugReceiver = receiver
    }

    companion object {
        private const val TAG = "SWPhoneVoice"
        private const val DEBUG_HEAR = "com.secretworld.auto.DEBUG_HEAR_PHONE"

        @Volatile
        private var instance: PhoneVoice? = null

        /** Se conectó el coche con la app del móvil delante. */
        fun carConnected() {
            instance?.pause()
        }

        /** Uno por proceso: cargar la escucha y Gemma cada vez que se abre la app sería lento. */
        fun of(context: Context): PhoneVoice = instance ?: synchronized(this) {
            instance ?: PhoneVoice(context).also { instance = it }
        }
    }
}
