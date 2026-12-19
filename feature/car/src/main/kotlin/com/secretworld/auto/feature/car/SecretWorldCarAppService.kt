package com.secretworld.auto.feature.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.CarText
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** La puerta de entrada de Android Auto. */
class SecretWorldCarAppService : CarAppService() {

    // En desarrollo, cualquier anfitrión (el simulador de pantalla de Google
    // incluido); publicada, solo los de confianza.
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(R.array.car_trusted_hosts)
                .build()
        }

    override fun onCreateSession(): Session = SecretWorldSession()
}

/** Una conexión con el coche: dura lo que dura el viaje. */
class SecretWorldSession : Session() {

    /** El viaje: sigue aunque esta pantalla se cierre al pasarle la ruta al navegador. */
    private lateinit var trip: CarTrip
    private val companion get() = trip.companion
    private val voice get() = trip.voice
    private lateinit var images: CarImages

    private var itineraryScreen: ItineraryScreen? = null

    /** El mapa propio, uno para toda la sesión, si el coche deja pintarlo. */
    private var map: CarMap? = null
    private var savedScreen: SavedItinerariesScreen? = null
    private var foundScreen: FoundScreen? = null
    private var routesScreen: RoutesScreen? = null
    private var pickerScreen: Screen? = null
    private var questionScreen: ItineraryQuestionScreen? = null

    private fun screens() = carContext.getCarService(ScreenManager::class.java)

    /** Si la app ya estuvo en pantalla y se fue: volver a ella es para hablarle. */
    private var left = false

    override fun onCreateScreen(intent: Intent): Screen {
        android.util.Log.i("SWCar", "API del coche ${carContext.carAppApiLevel}")
        CarLaunch.connected = true
        // Con el coche escucha el coche: el móvil suelta el micrófono.
        PhoneVoice.carConnected()
        trip = CarTrip.obtain(carContext).also { it.attach() }
        images = CarImages(carContext, lifecycleScope, companion.language)
        if (carContext.carAppApiLevel >= OWN_MAP_API) map = CarMap(carContext, images).also { it.attach() }
        // Solo la app en pantalla tiene el micrófono del coche: se vigila mientras se ve.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                voice.watch()
                // Se vuelve a la app con el viaje en marcha —«Hey Google, abre
                // Secret World», o tocando su icono—: se escucha ya, sin «Sícret».
                // Quien vuelve a ella es casi siempre para pedirle algo.
                if (left) listen()
            }

            override fun onStop(owner: LifecycleOwner) {
                left = true
                voice.unwatch()
            }
            override fun onDestroy(owner: LifecycleOwner) {
                map?.detach()
                trip.detach()
            }
        })
        lifecycleScope.launch { companion.offer.collect { it?.let(::offer) } }
        // Con red o sin ella: el mapa lo dice, y al volver se pide lo que no llegó.
        lifecycleScope.launch { companion.online.collect { map?.online(it) } }
        lifecycleScope.launch { companion.comebacks.drop(1).collect { images.retry() } }
        // El itinerario y los guardados aparecen y se van con la conversación.
        lifecycleScope.launch {
            // Por el valor entero, no solo si lo hay: si se cerró con «atrás» en
            // pleno recorrido, vuelve a la vista al pasar a la siguiente parada.
            // Uno retomado puede llegar antes que la pantalla de inicio, que va debajo.
            lifecycle.currentStateFlow.first { it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }
            companion.itinerary.collect { view ->
                if (view != null) {
                    // Elegida la primera parada, de palabra o tocando: la lista sobra.
                    pickerScreen?.finish()
                    pickerScreen = null
                    // Quedó a medias la última vez: lo ofrece la tarjeta de inicio.
                    if (!view.resumed) openItinerary()
                } else {
                    itineraryScreen?.let { it.closing = true; it.finish() }
                    itineraryScreen = null
                }
            }
        }
        lifecycleScope.launch {
            companion.savedItineraries.map { it != null }.distinctUntilChanged().collect { shown ->
                if (shown) {
                    if (savedScreen == null) {
                        savedScreen = SavedItinerariesScreen(carContext, companion, images, ::talk, map).also(screens()::push)
                    }
                } else {
                    savedScreen?.let { it.closing = true; it.finish() }
                    savedScreen = null
                }
            }
        }
        // Los recorridos que se proponen, mientras se elige uno.
        lifecycleScope.launch {
            companion.routes.map { it != null }.distinctUntilChanged().collect { shown ->
                if (shown) {
                    if (routesScreen == null) routesScreen = RoutesScreen(carContext, companion, images, map).also(screens()::push)
                } else {
                    routesScreen?.let { it.closing = true; it.finish() }
                    routesScreen = null
                }
            }
        }
        // Lo que se pregunta para armar uno se puede contestar tocando.
        lifecycleScope.launch {
            companion.question.map { it != null }.distinctUntilChanged().collect { shown ->
                if (shown) {
                    if (questionScreen == null) {
                        questionScreen = ItineraryQuestionScreen(carContext, companion, map).also(screens()::push)
                    }
                } else {
                    questionScreen?.let { it.closing = true; it.finish() }
                    questionScreen = null
                }
            }
        }
        // Lo buscado de un tipo (restaurantes, gasolina) aparece y se va con la búsqueda.
        lifecycleScope.launch {
            companion.found.map { it != null }.distinctUntilChanged().collect { shown ->
                if (shown) {
                    if (foundScreen == null) {
                        foundScreen = FoundScreen(carContext, companion, images, ::talk, map).also(screens()::push)
                    }
                } else {
                    foundScreen?.let { it.closing = true; it.finish() }
                    foundScreen = null
                }
            }
        }
        companion.actions = object : CarCompanion.Actions {
            override fun show(place: Place) {
                val screens = carContext.getCarService(ScreenManager::class.java)
                if ((screens.top as? PlaceScreen)?.place?.id == place.id) return
                screens.push(PlaceScreen(carContext, companion, images, place, ::talk, map))
            }

            override fun navigate(place: Place) {
                CarNavigation.to(carContext, place)
            }

            override fun route(stops: List<Place>) {
                CarNavigation.route(carContext, stops)
            }
            override fun pickStop() {
                pickerScreen?.finish()
                pickerScreen = stopPicker(carContext, companion, images, ::talk, map).also(screens()::push)
            }

            override fun search(query: String) = CarNavigation.search(carContext, query)
            override fun listenAgain() = listen()
        }

        val home = NearbyScreen(carContext, companion, images, ::talk, map, ::openItinerary)
        if (PermissionScreen.LOCATION.any { carContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            companion.start()
            return home
        }
        lateinit var asking: PermissionScreen
        asking = PermissionScreen(carContext) {
            companion.start()
            carContext.getCarService(androidx.car.app.ScreenManager::class.java).push(home)
            asking.finish()
        }
        return asking
    }

    /** El itinerario, a la vista: si se salió de él con «atrás», se vuelve a abrir. */
    private fun openItinerary() {
        val gone = itineraryScreen?.lifecycle?.currentState == androidx.lifecycle.Lifecycle.State.DESTROYED
        if (itineraryScreen == null || gone) {
            itineraryScreen = ItineraryScreen(carContext, companion, images, ::talk, map).also(screens()::push)
        }
    }

    /** Traída desde el teléfono («Hey Google, abre Secret World»): a escuchar. */
    // Día o noche: el mapa propio se pinta con los colores que tocan.
    override fun onCarConfigurationChanged(newConfiguration: android.content.res.Configuration) {
        android.util.Log.i("SWCar", "configuración del coche: modo oscuro ${carContext.isDarkMode}")
        map?.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        android.util.Log.i("SWCar", "abierta de nuevo: $intent")
        if (intent.getBooleanExtra(CarLaunch.EXTRA_LISTEN, false) && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) listen()
    }

    /** El conductor tocó el micrófono: se calla lo que sonaba y se escucha. */
    private fun talk() {
        android.util.Log.i("SWCar", "micrófono tocado")
        if (!voice.hasPermission) {
            CarToast.makeText(carContext, R.string.car_mic_needed, CarToast.LENGTH_LONG).show()
            return
        }
        companion.interrupt()
        listen()
    }

    private fun listen() {
        if (!voice.hasPermission) return
        CarToast.makeText(carContext, R.string.car_listening, CarToast.LENGTH_SHORT).show()
        voice.listenNow()
    }

    /**
     * Lo que se acaba de pasar: además de decirlo, un aviso con dos botones. Sin
     * micrófono todavía, es como se contesta sí o no.
     */
    private fun offer(place: Place) {
        if (carContext.carAppApiLevel < ALERT_API) {
            CarToast.makeText(carContext, place.name, CarToast.LENGTH_LONG).show()
            return
        }
        val more = Action.Builder()
            .setTitle(carContext.getString(R.string.car_tell_me_more))
            .setOnClickListener { companion.accept() }
            .build()
        val no = Action.Builder()
            .setTitle(carContext.getString(R.string.car_no_thanks))
            .setOnClickListener { companion.decline() }
            .build()
        val alert = Alert.Builder(ALERT_ID, CarText.create(place.name), CarCompanion.OFFER_MS)
            .setSubtitle(CarText.create(carContext.getString(R.string.car_passing)))
            .addAction(more)
            .addAction(no)
            .setCallback(object : AlertCallback {
                override fun onCancel(reason: Int) {
                    if (reason != AlertCallback.REASON_NOT_SUPPORTED) companion.decline()
                }

                override fun onDismiss() = Unit
            })
            .build()
        carContext.getCarService(AppManager::class.java).showAlert(alert)
    }

    private companion object {
        /** Los avisos emergentes, desde la API 5 del coche. */
        const val ALERT_API = 5
        const val ALERT_ID = 1
    }
}

