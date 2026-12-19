package com.secretworld.auto

import com.secretworld.auto.feature.discover.PromptOption
import com.secretworld.auto.feature.discover.PromptUi
import com.secretworld.auto.feature.discover.ItineraryPrompt
import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.secretworld.auto.core.designsystem.Motion
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.secretworld.auto.core.designsystem.panelInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.core.data.CatalogueRepository
import com.secretworld.auto.core.data.SavedItineraries
import com.secretworld.auto.core.data.TravellerProfiles
import com.secretworld.auto.core.data.DeviceIdentity
import com.secretworld.auto.core.data.PlaceImages
import com.secretworld.auto.core.data.SecretWorldApi
import com.secretworld.auto.core.designsystem.CarSecondaryButton
import com.secretworld.auto.core.designsystem.CarTheme
import com.secretworld.auto.core.designsystem.SecretWorldTheme
import com.secretworld.auto.core.platform.DrivingModeController
import com.secretworld.auto.core.data.NominatimAreas
import com.secretworld.auto.core.data.WikipediaPlaces
import com.secretworld.auto.core.data.PlaceCache
import com.secretworld.auto.core.data.OfflineZones
import com.secretworld.auto.core.data.OsmPlaceSearch
import com.secretworld.auto.core.data.OsmRouter
import com.secretworld.auto.core.platform.NetworkWatcher
import com.secretworld.auto.domain.PlaceSearch
import com.secretworld.auto.core.platform.CarVehicleSource
import com.secretworld.auto.core.platform.DeviceVehicleSource
import com.secretworld.auto.core.platform.SimulatedVehicleSource
import com.secretworld.auto.core.platform.VehicleSource
import com.secretworld.auto.domain.NavigationGuide
import com.secretworld.auto.domain.Route
import com.secretworld.auto.domain.Router
import com.secretworld.auto.feature.discover.NavigationUi
import com.secretworld.auto.feature.voice.NoVoiceInput
import com.secretworld.auto.feature.voice.VoiceTiming
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import com.secretworld.auto.domain.ConversationMemory
import com.secretworld.auto.domain.Bounds
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.DrivingMode
import com.secretworld.auto.domain.Ambiguity
import com.secretworld.auto.domain.GrammarIntentResolver
import com.secretworld.auto.domain.IntentPrompt
import com.secretworld.auto.domain.IntentResolver
import com.secretworld.auto.domain.ItineraryConversation
import com.secretworld.auto.domain.ItineraryReplies
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryEdit
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.ItineraryRequest
import com.secretworld.auto.domain.Tour
import com.secretworld.auto.domain.PlaceKinds
import com.secretworld.auto.domain.LayeredIntentResolver
import com.secretworld.auto.domain.ItineraryLibrary
import com.secretworld.auto.domain.ItineraryReply
import com.secretworld.auto.domain.ItineraryReplyPrompt
import com.secretworld.auto.domain.ItineraryRequests
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.domain.LlmIntentResolver
import com.secretworld.auto.domain.Resolution
import com.secretworld.auto.domain.Phrasebook
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.TourQueue
import com.secretworld.auto.domain.VoiceCommand
import com.secretworld.auto.domain.WakeWord
import com.secretworld.auto.domain.VoiceGrammar
import com.secretworld.auto.domain.NameMatcher
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.discover.NowPlaying
import com.secretworld.auto.feature.discover.PermissionNotice
import com.secretworld.auto.feature.discover.RoutePanel
import com.secretworld.auto.feature.discover.AssistantScreen
import com.secretworld.auto.feature.discover.AddToPicker
import com.secretworld.auto.feature.discover.HomeOverlay
import com.secretworld.auto.feature.discover.LoadingScreen
import com.secretworld.auto.feature.discover.LoadingStage
import com.secretworld.auto.feature.discover.ItineraryLibraryOverlay
import com.secretworld.auto.feature.discover.ItineraryOverlay
import com.secretworld.auto.feature.discover.SavedItineraryUi
import com.secretworld.auto.feature.discover.FlyoverState
import com.secretworld.auto.feature.discover.MenuEntry
import com.secretworld.auto.feature.discover.MenuIcon
import com.secretworld.auto.feature.discover.MenuRail
import com.secretworld.auto.feature.discover.collapseMenuOnOutsideTap
import com.secretworld.auto.feature.discover.rememberMenuRailState
import com.secretworld.auto.feature.parked.SettingAction
import com.secretworld.auto.map.TourFlyover
import com.secretworld.auto.map.OfflineMap
import com.secretworld.auto.feature.discover.TourStopUi
import com.secretworld.auto.feature.discover.TourUi
import com.secretworld.auto.feature.discover.SearchShortcut
import com.secretworld.auto.feature.discover.SearchUi
import com.secretworld.auto.feature.discover.VoiceStatus
import com.secretworld.auto.feature.discover.VoiceUi
import com.secretworld.auto.feature.parked.ItineraryPanel
import com.secretworld.auto.feature.parked.LanguageOption
import com.secretworld.auto.feature.parked.NavigatorOption
import com.secretworld.auto.feature.parked.PlaceDetailPanel
import com.secretworld.auto.feature.parked.SettingsPanel
import com.secretworld.auto.feature.parked.Understanding
import com.secretworld.auto.feature.voice.GemmaLanguageModel
import com.secretworld.auto.feature.voice.Gemma4Download
import com.secretworld.auto.feature.voice.OnDeviceLanguageModel
import com.secretworld.auto.feature.voice.RemoteLanguageModel
import com.secretworld.auto.feature.voice.SharedRemoteLanguageModel
import com.secretworld.auto.feature.voice.HandsFree
import com.secretworld.auto.feature.voice.ModelCatalog
import com.secretworld.auto.feature.voice.ModelStore
import com.secretworld.auto.feature.voice.VoiceCatalog
import com.secretworld.auto.feature.voice.SharedLanguageModel
import com.secretworld.auto.feature.voice.VoiceInstaller
import com.secretworld.auto.feature.voice.NarrationController
import com.secretworld.auto.feature.voice.OnDeviceVoiceInput
import com.secretworld.auto.feature.voice.PleosCaas
import com.secretworld.auto.feature.voice.PleosCredentials
import com.secretworld.auto.feature.voice.PleosSpeaker
import com.secretworld.auto.feature.voice.PleosVoiceInput
import com.secretworld.auto.feature.voice.SystemVoiceInput
import com.secretworld.auto.feature.voice.TranslatingNarrationTexts
import com.secretworld.auto.feature.voice.VoiceInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La app entera vive sobre un solo lienzo: **el mapa siempre está**.
 *
 * Es la diferencia de fondo con la app móvil, donde el mapa es una pantalla a la
 * que se entra y de la que se sale. Aquí nunca se sale: los paneles se acoplan a
 * su izquierda y el mapa sigue detrás, situando al usuario en todo momento.
 *
 * Ninguna pantalla decide si puede mostrarse: eso lo dice [DrivingModeController]
 * y todo lo demás obedece.
 */
class MainActivity : ComponentActivity() {

    /**
     * El vehículo: simulado o el dispositivo real, según haya permiso de
     * ubicación. Se conmuta en caliente, y todo lo demás lee [vehicle] sin saber
     * cuál de los dos hay detrás.
     */
    private val simulated = SimulatedVehicleSource(ROME, headingDegrees = 20.0)
    private var device: DeviceVehicleSource? = null

    /** En un coche: la posición del GPS con la velocidad, la marcha y las restricciones del propio coche. */
    private var car: CarVehicleSource? = null
    private val source = MutableStateFlow<VehicleSource>(simulated)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val vehicle: VehicleSource by lazy {
        object : VehicleSource {
            override val state: StateFlow<com.secretworld.auto.domain.VehicleState> =
                source.flatMapLatest { it.state }.stateIn(lifecycleScope, SharingStarted.Eagerly, simulated.state.value)
        }
    }

    private lateinit var router: Router
    private lateinit var search: PlaceSearch

    /** Lo último que se buscó, para enseñarlo en el mapa hasta que se pida otra cosa. */
    private val searchResults = MutableStateFlow<List<Place>>(emptyList())
    /** Lo que se buscó, dicho como se enseña: "Ristorante messicano". */
    private val searchQuery = MutableStateFlow<String?>(null)

    /** Un sitio que se ha ofrecido llevar; un "sí" lo confirma. */
    private var offered: Place? = null

    /** El sitio cuya historia hay que traducir y se ofreció traducir: un "sí" la traduce y la cuenta. */
    private var translationOffered: Place? = null

    /** Su historia está en otro idioma y aquí no hay modelo con que traducirla. */
    private fun untranslatable(place: Place): Boolean =
        translator == null && place.contentLanguage != null && place.contentLanguage != language

    /** La conversación para armar un itinerario: lo que se preguntó o propuso. */
    private val itinerary = ItineraryConversation()
    private val profiles by lazy { TravellerProfiles(this) }
    private val savedItineraries by lazy { SavedItineraries(this) }
    /** El itinerario en curso. `null` si no se está haciendo ninguno. */
    private val tour = MutableStateFlow<Tour?>(null)
    /** Tras qué parada del itinerario en curso toca comer; se olvida al ofrecerlo. */
    private var tourMealAfter: Int? = null
    /** La parada a la que ya se llegó: la llegada se anuncia una sola vez. */
    private var arrivedAt: String? = null
    /** Al llegar se ofrece la historia de la parada; un "sí" la narra (SPEC §2.4). */
    private var storyOffered: Place? = null
    /** Se ofreció buscar dónde comer; un "sí" busca. */
    private var lunchOffered = false
    /** Se cumplió el tiempo en la parada y se propuso seguir; un "sí" sigue. */
    private var moveOnOffered = false

    // Avisos al pasar por delante de algo: ver checkPassingBy. Se pueden apagar en Ajustes.
    private val passingCuesOn by lazy { MutableStateFlow(settingsPrefs.getBoolean(PASSING_CUES_KEY, true)) }

    // Gemma 4 para las frases complejas: se baja en Ajustes y se puede apagar sin borrarlo.
    private val understandingOn by lazy { MutableStateFlow(settingsPrefs.getBoolean(UNDERSTANDING_KEY, true)) }

    private fun setUnderstanding(on: Boolean) {
        settingsPrefs.edit().putBoolean(UNDERSTANDING_KEY, on).apply()
        understandingOn.value = on
        if (on) attachGemma4() else detachGemma4()
    }

    /** Lo que enseña Ajustes del modelo para frases complejas. */
    private fun understandingSetting(download: Gemma4Download.State, on: Boolean): Understanding {
        val size = Gemma4Download.sizeGb(resources.configuration.locales[0])
        return when (download) {
            Gemma4Download.State.Missing -> Understanding.Missing(size)
            is Gemma4Download.State.Failed -> Understanding.Missing(size, failed = true)
            is Gemma4Download.State.Downloading -> Understanding.Downloading(download.percent)
            Gemma4Download.State.Installed -> Understanding.Installed(on)
        }
    }

    private fun setPassingCues(on: Boolean) {
        settingsPrefs.edit().putBoolean(PASSING_CUES_KEY, on).apply()
        passingCuesOn.value = on
        if (!on) passingOffered = null
    }

    private val passingBy = com.secretworld.auto.domain.PassingBy()
    private var passingOffered: Place? = null
    private var lastPassingAt = 0L
    private val passingCued = mutableSetOf<String>()
    private var passingPlaces: List<Place> = emptyList()
    private var passingPlacesKey: String? = null
    private var passingFetch: kotlinx.coroutines.Job? = null

    // Lo que da de sí el viaje, para el cierre: ver itineraryFinished.
    private var tourStartedAt = 0L
    private val tourVisited = mutableSetOf<String>()
    private val tourHeard = mutableSetOf<String>()
    private var moveOnJob: kotlinx.coroutines.Job? = null
    private var planJob: kotlinx.coroutines.Job? = null
    /** El itinerario que se enseña: propuesto, o el que está en curso. */
    private val shownPlan = MutableStateFlow<ItineraryProposal?>(null)
    /** Lo que se dice fuera del turno de una orden —la propuesta, al terminar de planificar—, para los subtítulos. */
    private val lateReply = MutableStateFlow<String?>(null)
    /** La presentación cinemática del itinerario recién propuesto. */
    private val flyover = MutableStateFlow<FlyoverState?>(null)

    private val settingsPrefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    /**
     * El radio de acción del inicio, en km: lo de alrededor y las búsquedas,
     * dentro de él. Se elige en los ajustes.
     */
    private val homeRadiusKm by lazy { MutableStateFlow(settingsPrefs.getInt(RADIUS_KEY, DEFAULT_RADIUS_KM)) }

    /** La última búsqueda de una pestaña, para repetirla si cambia el radio. */
    private var lastSearch: Pair<String, String?>? = null

    // ------------------------------------------------------------------ imágenes

    private val imagePrefs by lazy { getSharedPreferences("place_images", MODE_PRIVATE) }
    private val placeImages by lazy {
        PlaceImages(object : PlaceImages.Memory {
            override fun get(id: String): String? = imagePrefs.getString(id, null)
            override fun put(id: String, url: String) = imagePrefs.edit().putString(id, url).apply()
        })
    }

    /** Las imágenes encontradas para sitios que no traían la suya, por id. */
    private val images = MutableStateFlow<Map<String, String>>(emptyMap())
    private val picturing = mutableSetOf<String>()

    /**
     * Los créditos de Ajustes: de quién es lo que la app usa y con qué licencia.
     * Solo lo que se usa: la voz y los modelos, si están en el dispositivo; el
     * mapa, si la build lo dibuja.
     */
    private fun credits(photos: String): List<String> {
        val models = ModelStore(this).credits()
        val voice = VoiceCatalog.packFor(language)?.credit
            ?.takeIf { it.isNotBlank() && narration.voiceInstalled && !narration.speaksLive }
        return listOfNotNull(
            "© OpenStreetMap contributors · ODbL",
            "OpenFreeMap · OpenMapTiles · MapLibre".takeIf { com.secretworld.auto.map.hasSpotMap },
            "Nominatim · Photon · OSRM",
            "Wikipedia · CC BY-SA 4.0",
            "Wikidata · CC0",
            photos,
            voice,
        ) + models + listOfNotNull("sherpa-onnx · Apache 2.0".takeIf { voice != null || models.isNotEmpty() })
    }

    /** El tema elegido en Ajustes; si no se ha elegido, el del sabor. */
    private fun darkTheme(): Boolean = settingsPrefs.getBoolean(DARK_THEME, resources.getBoolean(R.bool.dark_theme))

    /** Cambia el tema: se guarda y la app se vuelve a abrir en él, como con el idioma. */
    private fun setDarkTheme(dark: Boolean) {
        if (dark == darkTheme()) return
        settingsPrefs.edit().putBoolean(DARK_THEME, dark).apply()
        recreate()
    }

    /** La última vez que se habló con la app o habló ella. */
    @Volatile private var lastVoiceActivity = SystemClock.elapsedRealtime()

    /** Espera a un rato sin voz: ni el conductor hablando ni la app contestando. */
    private suspend fun awaitQuiet() {
        while (SystemClock.elapsedRealtime() - lastVoiceActivity < AI_QUIET_MS || appSpeaking.value) {
            kotlinx.coroutines.delay(AI_QUIET_POLL_MS)
        }
    }

    /**
     * Lo que se contesta a las búsquedas habituales dichas de viva voz, en todas
     * sus formas: se prepara en cuanto la voz está lista y desde entonces suena
     * al instante, toque la que toque.
     */
    private fun searchReplies(): List<String> {
        val c = Phrasebook.Context(vehicle.state.value.position, emptyList(), memory, language)
        return SHORTCUTS.mapNotNull { (_, label) ->
            (VoiceGrammar.parse(label(language), emptyList(), language = language) as? VoiceCommand.FindPlaces)?.query
        }.distinct().flatMap { Phrasebook.searchingVariants(c, it) }
    }

    /** Una ficha que abrir, pedida desde fuera de la interfaz. */
    private val detailRequest = MutableStateFlow<Place?>(null)

    private fun openDetail(place: Place) {
        detailRequest.value = place
    }

    /** Si ya se cerró el aviso de que el dispositivo no reconoce la voz. */
    private val voiceNoticeClosed by lazy { MutableStateFlow(settingsPrefs.getBoolean(VOICE_NOTICE_CLOSED, false)) }

    /** Si la app está hablando: la escucha del sistema espera a que acabe. */
    private val appSpeaking = MutableStateFlow(false)

    /** Cuándo vuelve la conexión: lo que falló sin red se vuelve a pedir. */
    private val network by lazy { NetworkWatcher(this) }
    private val pictureGate = kotlinx.coroutines.sync.Semaphore(PICTURE_PARALLEL)

    /**
     * Busca, en segundo plano y de pocas en pocas, la imagen de cada sitio: la
     * suya si responde, otra si no la tiene o no carga.
     */
    private fun picture(places: List<Place>) {
        places.filter { it.id !in images.value && picturing.add(it.id) }.forEach { place ->
            lifecycleScope.launch {
                val url = pictureGate.withPermit { placeImages.find(place, language) }
                if (url != null) images.value = images.value + (place.id to url)
            }
        }
    }

    // ------------------------------------------------------------- sin conexión

    private val offlineZones by lazy { OfflineZones(filesDir) }

    /**
     * Guarda la zona de [position] para cuando no haya red, la primera vez que se
     * pasa por ella con red (y otra vez a la semana). Los sitios y sus textos ya
     * los guarda la caché por zona al pedirlos; aquí, lo demás:
     *
     * - **las fotos** de esos sitios, en la caché de imágenes;
     * - **las búsquedas rápidas** (restaurantes, gasolina…), en la caché de sitios;
     * - **el mapa** del radio de acción.
     *
     * Las narraciones no hacen falta: la voz va en el coche y el texto, con el sitio.
     * En segundo plano y de poco en poco: no compite con lo que se está viendo.
     */
    private fun saveZone(position: Coordinates, places: List<Place>) {
        lifecycleScope.launch { storeZone(position, places) }
    }

    /** Las zonas se guardan de una en una: varias a la vez saturan la red y el buscador. */
    private val zoneGate = kotlinx.coroutines.sync.Mutex()

    /** Guarda la zona de [position] si toca (ver [saveZone]) y espera a que acabe. */
    private suspend fun storeZone(position: Coordinates, places: List<Place>) {
        if (!network.online || !offlineZones.claim(position, language)) return
        try {
            zoneGate.withLock { withContext(Dispatchers.IO) { downloadZone(position, places) } }
        } catch (e: Exception) {
            offlineZones.failed(position, language)
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(OFFLINE_TAG, "zona ${offlineZones.zoneOf(position)}: no se pudo guardar", e)
        }
    }

    private suspend fun downloadZone(position: Coordinates, places: List<Place>) = coroutineScope {
        val zone = offlineZones.zoneOf(position)
        val started = SystemClock.elapsedRealtime()
        val loader = coil3.SingletonImageLoader.get(this@MainActivity)
        val pictures = places.map { place ->
            async {
                val url = pictureGate.withPermit { placeImages.find(place, language) } ?: return@async false
                images.update { it + (place.id to url) }
                val request = coil3.request.ImageRequest.Builder(this@MainActivity)
                    .data(url)
                    .memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
                    .build()
                pictureGate.withPermit { loader.execute(request) is coil3.request.SuccessResult }
            }
        }.awaitAll().count { it }
        // Las mismas búsquedas que los botones, desde aquí: sin red, la caché las sirve.
        val searched = SHORTCUTS.count { (category, label) ->
            runCatching { scanOnce(label(language), category, position, naturalSearchOf(category).startM, naturalSearchOf(category).max) }
                .getOrDefault(emptyList()).isNotEmpty()
        }
        val radiusKm = homeRadiusKm.value.toDouble().coerceIn(OFFLINE_MIN_RADIUS_KM, OFFLINE_MAX_RADIUS_KM)
        val map = withContext(Dispatchers.Main) {
            OfflineMap.save(this@MainActivity, zone, position, radiusKm, darkTheme(), offlineZones.capacity)
        }
        val seconds = (SystemClock.elapsedRealtime() - started) / 1000
        Log.i(OFFLINE_TAG, "zona $zone: $pictures/${places.size} fotos, $searched/${SHORTCUTS.size} búsquedas, mapa ${if (map) "sí" else "no"} · ${seconds}s")
        if (map && searched > 0) offlineZones.done(position, language) else offlineZones.failed(position, language)
    }

    /**
     * Al empezar un itinerario, las zonas de sus paradas y del camino entre ellas
     * (RNF‑4): es donde más fácil es quedarse sin cobertura, y el conductor ya
     * ha dicho por dónde va a pasar. Los sitios de cada zona, del catálogo, que
     * los deja en su caché; lo demás, como al pasar ([storeZone]).
     */
    private fun saveTourZones(stops: List<Place>) {
        val path = listOf(vehicle.state.value.position) + stops.map { it.position }
        val points = offlineZones.along(path)
        lifecycleScope.launch {
            Log.i(OFFLINE_TAG, "itinerario: ${points.size} zonas que guardar")
            for (point in points) {
                if (!network.online) break
                val found = runCatching { catalogue.nearby(point, language = language) }.getOrNull() ?: continue
                if (found.source == CatalogueRepository.Source.FALLBACK) continue
                storeZone(point, found.places)
            }
        }
    }

    /** Con la imagen comprobada o encontrada; mientras tanto, la que traiga. */
    private fun Place.pictured(known: Map<String, String> = images.value): Place =
        known[id]?.takeIf { it != imageUrl }?.let { copy(imageUrl = it) } ?: this

    private fun List<Place>.pictured(known: Map<String, String> = images.value): List<Place> = map { it.pictured(known) }

    private fun FlyoverState.pictured(known: Map<String, String>): FlyoverState =
        copy(stops = stops.pictured(known), candidates = candidates.pictured(known), focus = focus?.pictured(known))

    /** El sitio elegido en la lista o el mapa del inicio: la cámara vuela a él. */
    private val homeSelected = MutableStateFlow<Place?>(null)

    /** Lo que se está contando con el inicio delante: la cámara se acerca mientras dura. */
    private val homeFocus = MutableStateFlow<Place?>(null)

    /** Lo que devuelve la cámara al itinerario cuando se acaba de contar un sitio. */
    private var focusJob: kotlinx.coroutines.Job? = null

    /** La ventana de los itinerarios guardados, abierta con estos; `null`, cerrada. */
    private val library = MutableStateFlow<List<SavedItinerary>?>(null)

    /** Armando uno a mano y aún sin paradas: el mapa de alrededor, para ir eligiendo. */
    private val drafting = MutableStateFlow(false)

    /** El que se ve en el mapa de "Mis itinerarios". */
    private val librarySelected = MutableStateFlow(0)

    /** Cuántos hay guardados. */
    private val savedCount = MutableStateFlow(0)

    /**
     * El guardado que se está viendo o cambiando: al confirmarlo se sustituye en
     * vez de guardarse otro. `null` con un itinerario recién armado.
     */
    private var editingId: String? = null

    /** Si comparte pantalla: entonces la app es compacta y el navegador está al lado. */
    private val multiWindow = MutableStateFlow(false)
    /** Si la app está en la ventana flotante: entonces solo atiende la voz. */
    private val pip = MutableStateFlow(false)
    /** Se le pasó una ruta al navegador del usuario, que nosotros no podemos cerrar. */
    private var externalRouteOpen = false
    /** El navegador de Pleos, si este coche lo tiene. */
    private val pleosNavigation by lazy { PleosNavigation(applicationContext) }
    /** Los navegadores instalados y el elegido en los ajustes. */
    private val navigators by lazy { Navigators(applicationContext) }
    /** El navegador elegido; `null`, el de siempre: el de Pleos si lo hay. */
    private val navigatorChoice by lazy { MutableStateFlow(navigators.chosen()) }
    /** Si la ruta se le pide al navegador de Pleos, por NaviHelper. */
    private val usesPleosNavigation: Boolean
        get() = pleosNavigation.available && navigatorChoice.value == null

    /** El último sitio pedido al navegador de Pleos, para decir cuál falló si no encuentra ruta. */
    private var pleosTarget: Place? = null

    /** La ruta en curso y su guía. `null` cuando no se navega. */
    private val activeRoute = MutableStateFlow<Route?>(null)
    private var guide: NavigationGuide? = null
    private var lastReroute = 0L

    /**
     * Ubicación y micrófono se piden **juntos, al arrancar**. La ubicación,
     * porque sin ella la app no sabe dónde está el coche. El micrófono se pedía
     * al pulsar el botón de hablar, pero ese botón ya no existe: se habla con la
     * palabra de activación, y sin permiso no habría forma de concederlo.
     * Juntos porque Android descarta la segunda petición si llega mientras la
     * primera está en pantalla.
     */
    private val askForPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refreshPermissions() }

    /**
     * Qué permisos hay. Sin ellos la app **no falla en silencio**: el panel
     * avisa de qué falta y ofrece activarlo (ver [requestPermission]).
     */
    private val micGranted = MutableStateFlow(false)
    private val locationGranted = MutableStateFlow(false)

    /**
     * Relee los permisos y enciende lo que dependía de ellos. Se llama al
     * arrancar, tras cada diálogo y al volver a primer plano —por ejemplo desde
     * los ajustes del sistema—, así que tiene que poder repetirse sin efecto.
     */
    private fun refreshPermissions() {
        // Precisa o aproximada: con cualquiera de las dos se sabe dónde se está.
        val location = LOCATION.any(::isGranted)
        // Solo al concederse: si no, volver a primer plano desharía el modo
        // simulado que se hubiera elegido en la barra.
        if (location && !locationGranted.value) useDeviceLocation()
        // Ya concedido: si iba con la posición real y no llegó a seguirla —la
        // ubicación del sistema estaba apagada—, se vuelve a intentar al volver.
        if (location && source.value === device) device?.start()
        // En el coche, también la velocidad, si su permiso acaba de concederse.
        if (location && source.value === car) car?.start()
        locationGranted.value = location
        micGranted.value = isGranted(Manifest.permission.RECORD_AUDIO)
        // La escucha también se apaga en onStop; al volver hay que encenderla.
        // Antes de que carguen los modelos lo hace el propio arranque.
        if (voiceReady.value && ::handsFree.isInitialized) handsFree.enable()
    }

    private fun isGranted(permission: String) =
        checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Pide un permiso que falta. Si Android ya no deja preguntar —se rechazó con
     * "no volver a preguntar"— no queda otra que los ajustes de la app: pedirlo
     * igual no mostraría nada y el botón parecería roto.
     */
    private fun requestPermission(vararg permissions: String) {
        if (permissions.any(::shouldShowRequestPermissionRationale)) {
            askForPermissions.launch(arrayOf(*permissions))
        } else {
            startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", packageName, null),
                ),
            )
        }
    }
    private val queue = TourQueue(maxDistanceMeters = 25_000.0)
    private lateinit var catalogue: CatalogueRepository
    private lateinit var narration: NarrationController
    private lateinit var voiceInput: VoiceInput
    private lateinit var handsFree: HandsFree
    private lateinit var resolver: IntentResolver
    private val voiceInstaller by lazy { VoiceInstaller(this) }

    /** Los que habla Pleos y los que traiga nuestra voz. */
    private fun availableLanguages(): List<VoiceLanguage> {
        val own = voiceInstaller.availableLanguages()
        return VoiceLanguage.entries.filter { speaksWithPleos(it) || it in own }
    }

    /** Si en [language] habla la voz de Pleos: en la versión para Pleos, en los idiomas que tiene. */
    private fun speaksWithPleos(language: VoiceLanguage): Boolean =
        (BuildConfig.PLEOS_VOICE || BuildConfig.PLEOS_SERVICES) && PleosCaas.speaks(language) && PleosCaas.installed(this)
    private val areas = NominatimAreas(osmServers)
    private val whereAmI by lazy { WhereAmI(this) { at -> areas.describe(at, language) } }
    private val grammar by lazy { GrammarIntentResolver(language) }

    /** Lo que el asistente recuerda de la conversación: foco, lo enumerado, las últimas frases. */
    private val memory = ConversationMemory()

    /**
     * El idioma de la app: el del dispositivo si tiene voz, inglés si no. Manda
     * sobre la voz, el reconocedor, la gramática, las frases y el catálogo. Un
     * sabor puede fijarlo (`R.string.forced_language`): la demo va en italiano
     * sea cual sea el idioma del teléfono.
     */
    private val language: VoiceLanguage by lazy {
        VoiceLanguage.fromTag(java.util.Locale.getDefault().language) ?: VoiceLanguage.ENGLISH
    }

    /**
     * El idioma elegido en los ajustes, si se eligió. Manda sobre el del sabor
     * y sobre el del teléfono: quien conduce habla como quiere, no como vino
     * configurado el aparato.
     */
    private fun chosenLanguage(context: Context): String? =
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getString(LANGUAGE_KEY, null)

    /** Cambia el idioma de toda la app y la vuelve a abrir en él. */
    private fun switchLanguage(to: VoiceLanguage, announce: Boolean = false) {
        if (to == language) {
            if (announce) narration.say(Phrasebook.nowSpeaking(to))
            return
        }
        getSharedPreferences(SETTINGS, MODE_PRIVATE).edit()
            .putString(LANGUAGE_KEY, to.code)
            .putBoolean(ANNOUNCE_KEY, announce)
            .apply()
        narration.stop()
        recreate()
    }

    /**
     * Un sabor con idioma fijo lo impone aquí, antes de que exista nada: así
     * los textos de pantalla, los formatos y [language] salen del mismo sitio.
     */
    override fun attachBaseContext(newBase: Context) {
        val forced = chosenLanguage(newBase) ?: newBase.getString(R.string.forced_language)
        if (forced.isEmpty()) return super.attachBaseContext(newBase)
        val locale = java.util.Locale.forLanguageTag(forced)
        java.util.Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration).apply { setLocale(locale) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    /**
     * Avance de la instalación de los modelos que trae el APK, de 0 a 100, o
     * `null` si no hay nada que instalar. Solo ocurre en el primer arranque.
     */
    private val modelsPercent = MutableStateFlow<Int?>(null)

    /** Qué modelo se está descomprimiendo, para la pantalla de carga. */
    private val modelsStage = MutableStateFlow(LoadingStage.LISTENING)
    private var onDevice: OnDeviceVoiceInput? = null

    /**
     * El modelo que entiende lo que la gramática no: Gemma 4 si se bajó y está
     * encendido en Ajustes, si no Gemma 3 si la versión lo trae. `null`, solo
     * la gramática.
     */
    private var llm: OnDeviceLanguageModel? = null

    /**
     * Quien traduce las historias que no están en el idioma elegido. Solo Gemma
     * 3: el prompt de traducción usa su plantilla de chat.
     */
    private val translator: GemmaLanguageModel? get() = llm as? GemmaLanguageModel

    /** Las credenciales de *My Project* en Pleos, si se compiló con ellas. */
    private val pleosCredentials: PleosCredentials? by lazy {
        PleosCredentials.of(BuildConfig.PLEOS_CLIENT_ID, BuildConfig.PLEOS_CLIENT_SECRET)
    }

    /**
     * Si el micrófono está listo para escuchar. Los modelos en el dispositivo
     * tardan segundos en cargar, y abrir la escucha antes solo produce un fallo.
     */
    private val voiceReady = MutableStateFlow(false)

    /**
     * Probar la conversación sin micrófono, solo en builds depurables:
     *
     *     adb shell am start -n <paquete>/com.secretworld.auto.MainActivity -f 0x20000000 --es say "ármame un itinerario"
     *
     * En la de entrega no: otra app podría dictarle órdenes.
     */
    /**
     * Para probar en un build de depuración sin mover la ventana: `am start` saca
     * la app de la ventana flotante, y un broadcast no.
     * `adb shell am broadcast -a com.secretworld.auto.SAY --es say "frase"`
     */
    private val sayReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            // Conducir en el emulador, que no deja simular la marcha (ver
            // docs/PLEOS-EMULATOR-V210.md): el coche simulado, donde se diga.
            // `--es drive "lat,lon,rumbo,m/s"`
            intent.getStringExtra("drive")?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() }
                ?.takeIf { it.size == 4 }
                ?.let { (lat, lon, heading, speed) ->
                    simulated.moveTo(Coordinates(lat, lon), heading, speed)
                    source.value = simulated
                }
            val text = intent.getStringExtra("say") ?: return
            if (::voiceInput.isInitialized) voiceInput.inject(text)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val text = intent.getStringExtra("say")
        if (debuggable && text != null && ::voiceInput.isInitialized) voiceInput.inject(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VoiceTiming.ready("actividad")
        network.start()
        // Las fotos que no se encontraron sin red, otra vez a la cola.
        lifecycleScope.launch { network.comebacks.collect { picturing.retainAll(images.value.keys) } }
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            androidx.core.content.ContextCompat.registerReceiver(
                this, sayReceiver, android.content.IntentFilter(SAY_ACTION), androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
            )
        }
        // Las imágenes, identificándose: Wikimedia devuelve 403 a quien no lo hace,
        // y las fotos de Wikipedia se quedaban en la inicial.
        coil3.SingletonImageLoader.setSafe { context ->
            coil3.ImageLoader.Builder(context)
                // En disco y con sitio: es lo que enseña las fotos sin red (ver saveZone).
                .diskCache {
                    coil3.disk.DiskCache.Builder()
                        .directory(okio.Path.Companion.run { context.cacheDir.resolve("image_cache").toOkioPath() })
                        .maxSizeBytes(IMAGE_CACHE_BYTES)
                        .build()
                }
                .components {
                    add(
                        coil3.network.okhttp.OkHttpNetworkFetcherFactory(
                            callFactory = {
                                okhttp3.OkHttpClient.Builder()
                                    .addInterceptor { chain ->
                                        chain.proceed(chain.request().newBuilder().header("User-Agent", IMAGE_USER_AGENT).build())
                                    }
                                    .build()
                            },
                        ),
                    )
                }
                .build()
        }
        // De borde a borde: el mapa llega hasta el filo de la pantalla. Cualquier
        // franja del sistema que quede encima la dibuja el vehículo, no nosotros.
        // El tono lo elige quien usa la app en Ajustes —de partida, el del sabor—,
        // no el sistema: los iconos de las barras tienen que seguirlo o quedan
        // claros sobre fondo claro.
        val dark = darkTheme()
        val bars = if (dark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        val api = SecretWorldApi.create(DeviceIdentity.of(this))
        // Todo lo que se consulta se guarda por zona: media Colombia no tiene
        // cobertura, y los sitios no se mueven.
        val cache = PlaceCache(filesDir)
        catalogue = CatalogueRepository(api, wikipedia = WikipediaPlaces(), cache = cache)
        // Rutas y búsqueda de OpenStreetMap: sin Mapbox, que no tenemos licenciado.
        router = OsmRouter(osmServers)
        search = cache.caching(OsmPlaceSearch(areas, language, osmServers), language)
        // Los públicos no admiten el uso de un producto: que no se olvide cambiarlos.
        osmServers.stillPublic.takeIf { it.isNotEmpty() }?.let { Log.w("SWOsm", "servidores públicos de OpenStreetMap: ${it.joinToString()} (ver docs/OSM-SERVERS.md)") }
        refreshPermissions()
        // Las dos ubicaciones juntas: Android 12+ solo ofrece elegir entre
        // precisa y aproximada si se piden ambas.
        val missing = buildList {
            if (LOCATION.none(::isGranted)) addAll(LOCATION)
            if (!isGranted(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (CarVehicleSource.available(this@MainActivity) && !isGranted(CarVehicleSource.SPEED_PERMISSION)) add(CarVehicleSource.SPEED_PERMISSION)
        }
        if (missing.isNotEmpty()) askForPermissions.launch(missing.toTypedArray())
        // La voz se monta antes que la narración: si hay modelo de lenguaje, la
        // narración traduce con él lo que el catálogo no tenga en el idioma.
        setUpVoice()
        val texts = translator?.let { TranslatingNarrationTexts(this, catalogue, it) } ?: catalogue
        narration = NarrationController(
            this,
            texts,
            lifecycleScope,
            language,
            speaker = if (speaksWithPleos(language)) PleosSpeaker(this, pleosCredentials) else null,
        )
        // Llegar a una parada del itinerario, se navegue con quien se navegue. No
        // en la pantalla: con Organic Maps o Google Maps delante, a pantalla
        // completa, la app no se dibuja y un efecto de Compose no corría; la
        // posición sí sigue llegando, y con ella la llegada.
        lifecycleScope.launch {
            combine(vehicle.state, tour) { _, _ -> }.collect { checkTourArrival(memory.listed) }
        }
        // Lo que se ve al pasar, también con el navegador delante.
        lifecycleScope.launch { vehicle.state.collect(::checkPassingBy) }
        // Lo que cuenta el navegador de Pleos de la ruta que le pedimos.
        if (pleosNavigation.available) {
            lifecycleScope.launch {
                pleosNavigation.updates.collect { event ->
                    when (event) {
                        // Llegar a una parada del itinerario, aunque el GPS aún no lo vea.
                        PleosNavigation.Event.Arrived -> if (tour.value != null) arriveAtStop(memory.listed)
                        is PleosNavigation.Event.Failed -> {
                            val place = pleosTarget ?: return@collect
                            if (!externalRouteOpen) return@collect
                            externalRouteOpen = false
                            pleosTarget = null
                            val c = Phrasebook.Context(vehicle.state.value.position, memory.listed, memory, language)
                            val reply = Phrasebook.navigatorCannotRoute(c, place)
                            lateReply.value = reply
                            narration.say(reply)
                        }
                    }
                }
            }
        }
        if (narration.speaksLive) {
            // Sin voz no hay conversación: la escucha se apaga y la app se usa tocando.
            narration.probe(getString(com.secretworld.auto.feature.discover.R.string.brand))
            lifecycleScope.launch {
                narration.silent.first { it }
                when (val input = voiceInput) {
                    is PleosVoiceInput -> input.turnOff()
                    is SystemVoiceInput -> input.turnOff()
                }
                handsFree.disable()
            }
        }
        lifecycleScope.launch {
            narration.state.collect { state ->
                appSpeaking.value = state is NarrationController.State.Playing ||
                    (state is NarrationController.State.Speaking && !state.preparing)
                if (state !is NarrationController.State.Idle) lastVoiceActivity = SystemClock.elapsedRealtime()
            }
        }
        val modeController = DrivingModeController(vehicle, lifecycleScope)

        setContent {
            // Oscuro y a tamaño de coche en el vehículo; claro y a tamaño de móvil
            // en la demo: ver `R.bool.dark_theme` y `R.bool.handheld`.
            val mode by modeController.mode.collectAsState()
            SecretWorldTheme(darkTheme = dark, handheld = resources.getBoolean(R.bool.handheld), still = mode == DrivingMode.DRIVING) {
                val vehicleState by vehicle.state.collectAsState()
                val narrationState by narration.state.collectAsState()
                val modelsPercentNow by modelsPercent.collectAsState()
                val micOn by micGranted.collectAsState()
                val locationOn by locationGranted.collectAsState()
                val noticeClosed by voiceNoticeClosed.collectAsState()
                // Al quedarse sin voz se apaga la escucha: la pantalla tiene que enterarse.
                val voiceGone by narration.silent.collectAsState()
                val notices = listOfNotNull(
                    PermissionNotice(
                        message = stringResource(R.string.permission_mic_off),
                        action = stringResource(R.string.permission_enable),
                        onClick = { requestPermission(Manifest.permission.RECORD_AUDIO) },
                    ).takeIf { !micOn },
                    PermissionNotice(
                        message = stringResource(R.string.permission_location_off, ROME_NAME),
                        action = stringResource(R.string.permission_enable),
                        onClick = { requestPermission(*LOCATION.toTypedArray()) },
                    ).takeIf { !locationOn },
                    // Se avisa una vez: al cerrarlo no vuelve; queda el micrófono tachado.
                    PermissionNotice(
                        message = stringResource(if (voiceGone) R.string.voice_silent else R.string.voice_unavailable),
                        action = stringResource(com.secretworld.auto.feature.discover.R.string.close_view),
                        onClick = {
                            voiceNoticeClosed.value = true
                            settingsPrefs.edit().putBoolean(VOICE_NOTICE_CLOSED, true).apply()
                        },
                    ).takeIf { micOn && (voiceGone || !voiceInput.available) && !noticeClosed },
                )
                val voiceState by voiceInput.state.collectAsState()
                val hearingNow by voiceInput.hearing.collectAsState()
                // Desde que se acepta una orden hasta que la app empieza a
                // contestar. Sin esto, entre la frase y la respuesta —en un
                // móvil lento, segundos— no se veía nada.
                var thinking by remember { mutableStateOf(false) }

                var catalogueResult by remember { mutableStateOf<CatalogueRepository.Result?>(null) }
                var panel by remember { mutableStateOf<Panel>(Panel.Home) }
                // Lo que pide abrir una ficha desde fuera de la pantalla: "escuchar" sin voz.
                val askedDetail by detailRequest.collectAsState()
                LaunchedEffect(askedDetail) {
                    askedDetail?.let { place ->
                        panel = Panel.Detail(place)
                        detailRequest.value = null
                    }
                }
                var tick by remember { mutableStateOf(0) }
                // Lo descartado de viva voz. La cola ya sabe respetarlo.
                var skipped by remember { mutableStateOf(emptySet<String>()) }
                var answer by remember { mutableStateOf<String?>(null) }
                var heard by remember { mutableStateOf<String?>(null) }
                val listening by handsFree.enabled.collectAsState()
                val route by activeRoute.collectAsState()
                var navigationUi by remember { mutableStateOf<NavigationUi?>(null) }

                // Cada vez que vuelve la conexión, otra vez lo que se pidió sin ella.
                val comeback by network.comebacks.collectAsState()

                // La clave del mapa se pide al backend, no viaja en el APK.

                // Se pide catálogo cuando el coche se ha movido lo suficiente como
                // para que valga la pena, no en cada fotograma.
                val positionKey = "%.2f,%.2f".format(
                    vehicleState.position.latitude,
                    vehicleState.position.longitude,
                )
                LaunchedEffect(positionKey, comeback) {
                    catalogueResult = catalogue.nearby(vehicleState.position, language = language)
                    VoiceTiming.ready("sitios")
                    // El respaldo es Roma: guardarlo como si fuera de aquí no sirve.
                    catalogueResult?.takeIf { it.source != CatalogueRepository.Source.FALLBACK }
                        ?.let { saveZone(vehicleState.position, it.places) }
                }
                // Lo de alrededor se reordena cada [NEAR_REFRESH_METERS], no por
                // casillas: con la rejilla, el coche podía recorrer casi un kilómetro
                // con la lista de donde salió. El catálogo ya se pide por zona, así
                // que esto no gasta red.
                var nearAnchor by remember { mutableStateOf(vehicleState.position) }
                LaunchedEffect(vehicleState.position) {
                    if (vehicleState.position.distanceTo(nearAnchor) > NEAR_REFRESH_METERS) nearAnchor = vehicleState.position
                }
                val nearKey = "$positionKey|${nearAnchor.latitude},${nearAnchor.longitude}"
                LaunchedEffect(Unit) { VoiceTiming.ready("interfaz") }
                // Dónde está el usuario de verdad, no la "ciudad" del lugar más cercano.
                var where by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(positionKey, comeback) {
                    // Al arrancar la red tarda: si no contesta, se insiste un rato.
                    repeat(WHERE_TRIES) { attempt ->
                        where = whereAmI.describe(vehicleState.position, java.util.Locale.forLanguageTag(language.code))
                        if (where != null) return@LaunchedEffect
                        delay(WHERE_RETRY_MS * (attempt + 1))
                    }
                }

                // Una guía de la ciudad entera no es un sitio al que ir ni que enumerar.
                val places = catalogueResult?.places.orEmpty().filterNot(PlaceKinds::isCityGuide)
                val upcoming = remember(places, nearKey, mode, skipped) {
                    // Con el modelo, lo que solo tiene texto en otro idioma se traduce
                    // al narrarlo: la voz ve los mismos sitios que la pantalla.
                    queue.next(vehicleState, places, skipped, language, limit = 12, translates = translator != null)
                        .ifEmpty {
                            places.filter { it.id !in skipped }
                                .sortedBy { vehicleState.position.distanceTo(it.position) }
                        }
                }

                // Seguir la ruta con cada posición: cuánto queda, qué maniobra
                // toca, si se ha llegado o si hay que recalcular.
                LaunchedEffect(vehicleState, route) {
                    val current = route ?: run { navigationUi = null; return@LaunchedEffect }
                    val progress = guide?.progress(vehicleState) ?: return@LaunchedEffect
                    navigationUi = NavigationUi(
                        destination = Phrasebook.shortName(current.destination),
                        remaining = Phrasebook.spokenDistance(progress.remainingMeters, language).replace("right here", "here").replace("aquí mismo", "aquí").replace("proprio qui", "qui"),
                        eta = Phrasebook.spokenDuration(progress.remainingSeconds, language).replace(Regex(" minut(es|os|e|o|i)"), " min"),
                        arrived = progress.arrived,
                    )
                    // En silencio: la guía hablada es del navegador del sistema. Aquí
                    // solo se sigue la ruta en pantalla, y la llegada a una parada
                    // del itinerario la ofrece el itinerario, con su historia.
                    when {
                        progress.arrived -> endNavigation()
                        progress.offRoute && vehicleState.speedMetersPerSecond > 1.0 -> reroute(current, vehicleState.position)
                    }
                }

                val currentTour by tour.collectAsState()
                val late by lateReply.collectAsState()
                LaunchedEffect(late) {
                    if (late != null) {
                        answer = late
                        lateReply.value = null
                    }
                }

                LaunchedEffect(Unit) { narration.ensureVoice() }
                // Las frases fijas del asistente se sintetizan antes de que hagan
                // falta: la primera respuesta también tiene que ser inmediata.
                LaunchedEffect(narration.voiceInstalled) {
                    if (!narration.voiceInstalled) return@LaunchedEffect
                    narration.prewarm(fixedReplies(language), later = searchReplies())
                    val prefs = getSharedPreferences(SETTINGS, MODE_PRIVATE)
                    if (prefs.getBoolean(ANNOUNCE_KEY, false)) {
                        prefs.edit().putBoolean(ANNOUNCE_KEY, false).apply()
                        narration.say(Phrasebook.nowSpeaking(language))
                    }
                }
                // El micrófono se abre con la pantalla y se cierra con ella: una app
                // que escucha cuando no está delante no se lo merece.
                val ready by voiceReady.collectAsState()
                LaunchedEffect(ready) { if (ready && handsFree.possible) handsFree.enable() }

                // Con palabra de activación, "escuchando" significa que acaba de
                // sonar la palabra: la app se calla para no dictarse a sí misma. Con
                // el reconocedor del sistema ese estado es permanente y no dice nada.
                LaunchedEffect(voiceState) {
                    if (voiceInput.continuous && voiceState is VoiceInput.State.Listening) narration.stop()
                }
                // Y al revés: mientras habla, no escucha —salvo que se pueda
                // interrumpir, ver OnDeviceVoiceInput.bargeIn—. Sin cancelación
                // de eco lo único que oiría es a sí misma.
                LaunchedEffect(narrationState) {
                    onDevice?.speaking = narrationState !is NarrationController.State.Idle &&
                        narrationState !is NarrationController.State.Failed
                }
                // Se deja de "pensar" en cuanto la app empieza a contestar; si por
                // lo que sea no contesta, a los pocos segundos, para no quedarse
                // girando.
                LaunchedEffect(narrationState) { if (narrationState !is NarrationController.State.Idle) thinking = false }
                LaunchedEffect(thinking) {
                    if (!thinking) return@LaunchedEffect
                    delay(THINKING_MAX_MS)
                    thinking = false
                }
                LaunchedEffect(upcoming.joinToString { it.id }) { narration.prefetch(upcoming) }

                // Lo que se oye se atiende una sola vez: el estado se reconoce en
                // cuanto se actúa, para que una recomposición no repita la orden.
                // Cada frase oída es un turno, y solo otra frase lo interrumpe:
                // si el turno dependiera del estado del micrófono, que pasa a
                // "en reposo" cuando nadie contesta a una pregunta, la orden que
                // esperaba al modelo —segundos— se perdía sin respuesta.
                var turn by remember { mutableStateOf<HeardTurn?>(null) }
                LaunchedEffect(voiceState) {
                    (voiceState as? VoiceInput.State.Heard)?.let { turn = HeardTurn(it) }
                }
                LaunchedEffect(turn) {
                    val said = turn?.said ?: return@LaunchedEffect

                    // Con el micrófono siempre abierto, lo que se oye no es
                    // necesariamente para nosotros. La palabra de activación es lo
                    // que separa una orden de una conversación entre ocupantes, y
                    // lo que no la lleva se descarta **en silencio**: contestar a
                    // todo sería peor que no oír.
                    // Una respuesta a "¿Sí?" que vuelve a empezar por la palabra
                    // de activación es otra llamada: se le quita. Sin esto, quien
                    // repetía "Sícret" veía contestada solo una vez de cada dos,
                    // porque la segunda se tomaba como la orden.
                    val order = if (said.direct) {
                        WakeWord.commandIn(said.text, language) ?: said.text
                    } else {
                        WakeWord.commandIn(said.text, language)
                    }
                    if (order == null) {
                        voiceInput.acknowledge()
                        return@LaunchedEffect
                    }
                    thinking = true
                    // Interrumpir: si la app estaba hablando, se calla ya. Lo
                    // que se le pide ahora manda sobre lo que estaba diciendo.
                    if (narrationState !is NarrationController.State.Idle) narration.stop()

                    if (order.isBlank()) {
                        // La despertaron sin pedirle nada: contesta y, **cuando
                        // termine de hablar**, abre el turno. Antes no: abriría el
                        // micrófono sobre su propia voz y se transcribiría a sí misma.
                        answer = yes(language)
                        voiceInput.acknowledge()
                        narration.say(yes(language)) { voiceInput.listenForAnswer() }
                        return@LaunchedEffect
                    }

                    heard = order
                    lastVoiceActivity = SystemClock.elapsedRealtime()
                    val resolvedAt = System.nanoTime()
                    // Primero la gramática con cada lectura de la frase —la
                    // limpia y la original—, que es instantánea; el modelo, que
                    // tarda segundos, solo si ninguna se entiende.
                    val readings = listOf(order) + said.alternatives
                    // Con un itinerario a la vista, sus paradas también se pueden
                    // nombrar, aunque no estén cerca: "cuéntame del Teatro Heredia".
                    val nameable = (upcoming + shownPlan.value?.stops.orEmpty()).distinctBy { it.id }
                    val understood = readings.map { grammar.resolve(it, nameable, memory) }
                        .filter { it.command !is VoiceCommand.NotUnderstood }

                    // Con una pregunta o una propuesta de itinerario pendiente, lo que
                    // se dice se lee primero como respuesta: "tres horas, museos" no
                    // es buscar museos, y no hace falta el modelo para entenderlo.
                    // Con la ventana de los guardados abierta —o "empieza mi itinerario"
                    // sin nada pendiente—, "el segundo" o "empieza el del castillo"
                    // eligen uno de ellos.
                    val shelf = library.value
                    val grammarFirst = understood.firstOrNull()?.command
                    if (shelf != null || (grammarFirst == VoiceCommand.StartItinerary && !itinerary.busy)) {
                        val saved = shelf ?: savedList()
                        val choice = ItineraryLibrary.choose(order, saved)
                            ?: ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START)
                                .takeIf { shelf != null && saved.size == 1 && grammarFirst == VoiceCommand.Yes }
                        val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                        val reply = when {
                            choice != null -> libraryChoice(saved, choice, c)
                            shelf != null && (grammarFirst == VoiceCommand.No || ItineraryRequests.refuses(order)) -> {
                                closeLibrary()
                                ""
                            }
                            else -> null
                        }
                        if (reply != null) {
                            Log.i("SWItinerary", "«$order» → guardados: $choice · dice: «$reply»")
                            if (reply.isNotEmpty()) memory.remember(order, reply)
                            answer = reply.ifEmpty { null }
                            voiceInput.acknowledge()
                            return@LaunchedEffect
                        }
                    }

                    // Eligiendo a qué itinerario va un sitio: "al primero", "al del
                    // castillo" o "a uno nuevo".
                    val pendingPlace = adding.value
                    if (pendingPlace != null) {
                        val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                        val choice = ItineraryLibrary.choose(order, addingSaved)
                        val wantsNew = ItineraryRequests.wantsNew(order)
                        val reply = when {
                            choice != null -> addToSaved(choice.index, c)
                            wantsNew -> startNewWith(pendingPlace, c)
                            grammarFirst == VoiceCommand.No || ItineraryRequests.refuses(order) -> {
                                adding.value = null
                                ""
                            }
                            else -> null
                        }
                        if (reply != null) {
                            answer = reply.ifEmpty { null }
                            voiceInput.acknowledge()
                            return@LaunchedEffect
                        }
                    }

                    // Un "sí" o un "no" justo después de «¿te llevo o te la cuento?»
                    // contestan a eso, no al itinerario: con uno guardado, el "sí"
                    // lo arrancaba.
                    val answersOffer = offered != null && (grammarFirst == VoiceCommand.Yes || grammarFirst == VoiceCommand.No)
                    if (itinerary.busy && !answersOffer) {
                        val grammarSays = understood.firstOrNull()?.command ?: VoiceCommand.NotUnderstood(order)
                        val pending = itinerary.state
                        val step = itinerary.hear(order, grammarSays, profiles.load())
                        Log.d("SWItinerary", "«$order» con ${pending::class.simpleName}: gramática ${grammarSays::class.simpleName}, paso ${step?.let { it::class.simpleName }}")
                        if (step == null && understood.isEmpty() && askModel(order, pending)) {
                            voiceInput.acknowledge()
                            return@LaunchedEffect
                        }
                        // Pasó a otra cosa: la propuesta deja de enseñarse.
                        // El mapa se va con él: si no, quedaba el mapa sin el panel.
                        if (step == null && !itinerary.busy && tour.value == null) {
                            shownPlan.value = null
                            flyover.value = null
                        }
                        if (step != null) {
                            val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                            val reply = itineraryStep(step, c)
                            Log.i("SWVoice", "«$order» → itinerario ${step::class.simpleName} · dice: «$reply»")
                            memory.remember(order, reply)
                            answer = reply
                            voiceInput.acknowledge()
                            return@LaunchedEffect
                        }
                    }
                    // Qué lectura manda: primero la que elige un sitio de la lista
                    // recién leída —contestar "Sung Waa" no es buscar otra vez—;
                    // luego la que da una categoría concreta —«ficcería» no es
                    // nada, «pizería» es pizzería—; luego la primera.
                    fun picksListed(command: VoiceCommand) = when (command) {
                        is VoiceCommand.TakeMeThere -> command.place in memory.listed
                        is VoiceCommand.ChooseAction -> command.place in memory.listed
                        is VoiceCommand.TellMeAbout -> command.place in memory.listed
                        else -> false
                    }
                    // Pedir ir a un sitio concreto es más preciso que buscar un tipo:
                    // «llevábame» no se entendía y la otra lectura, «llévame», sí.
                    // Con una negación o un cambio de idea, lo que lea la gramática
                    // en la frase entera puede ser lo contrario de lo pedido:
                    // decide LayeredIntentResolver —la última parte si es clara;
                    // si no, el modelo; si no contesta a tiempo, la gramática—.
                    val grammarReading = if (Ambiguity.of(order)) null else {
                        understood.firstOrNull { picksListed(it.command) }
                            ?: understood.firstOrNull { it.command is VoiceCommand.NavigateToNamed || it.command is VoiceCommand.TakeMeThere }
                            ?: understood.firstOrNull { (it.command as? VoiceCommand.FindPlaces)?.let { find -> VoiceGrammar.searchCategoryOf(find.query) != null } ?: false }
                            ?: understood.firstOrNull()
                    }
                    val resolution = grammarReading ?: resolver.resolve(order, nameable, memory)
                    VoiceTiming.understood(resolution.command::class.simpleName.orEmpty(), (System.nanoTime() - resolvedAt) / 1_000_000)
                    Log.i("SWVoice", "«$order» → ${resolution.command::class.simpleName} en ${(System.nanoTime() - resolvedAt) / 1_000_000} ms" +
                        " (LLM ${llm?.let { "${it.name} " + when { it.ready -> "listo"; it.failed -> "no disponible"; else -> "cargando" } } ?: "ausente"})" +
                        (resolution.reply?.let { " · dice: «$it»" } ?: ""))
                    val context = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                    val reply = if (said.direct && resolution.command is VoiceCommand.NotUnderstood) {
                        // Contestaba a una pregunta nuestra y no se entendió:
                        // una frase corta y de vuelta a esperar la palabra. La
                        // larga de "no te entendí" dejaba el micrófono mudo diez
                        // segundos, y lo oído puede ni ir dirigido a la app.
                        notCaught(language).also { narration.say(it) }
                    } else {
                        obey(resolution, context) { place -> skipped = skipped + place.id }
                    }
                    Log.i("SWVoice", "dice: «$reply»")
                    memory.remember(order, reply)
                    // Una orden que se atiende en silencio —abrir "Mis itinerarios"— no
                    // deja subtítulo ni se queda "pensando": ya está hecha.
                    answer = reply.ifEmpty { null }
                    if (reply.isEmpty()) {
                        thinking = false
                        heard = null
                    }
                    voiceInput.acknowledge()
                }

                // Ni la respuesta ni el fallo se quedan fijos en pantalla: pasado
                // un rato, la banda vuelve a ser lo que era. Un aviso que no se va
                // acaba siendo parte del decorado y deja de leerse.
                LaunchedEffect(answer) {
                    if (answer == null) return@LaunchedEffect
                    delay(ANSWER_LINGER_MS)
                    answer = null
                    heard = null
                }
                LaunchedEffect(voiceState) {
                    if (voiceState !is VoiceInput.State.Failed) return@LaunchedEffect
                    delay(ANSWER_LINGER_MS)
                    voiceInput.acknowledge()
                }

                // Refresco del progreso de reproducción. Sin esto la barra miente.
                LaunchedEffect(narrationState) {
                    while (narration.isPlaying) {
                        tick++
                        delay(500)
                    }
                }

                // En marcha no se puede tener abierto un panel de lectura larga, ni
                // seguir una animación: el vuelo del itinerario se queda en su vista final.
                LaunchedEffect(mode) {
                    if (mode == DrivingMode.DRIVING) {
                        panel = Panel.Home
                        flyover.value?.takeIf { it.intro }?.let { flyover.value = it.copy(intro = false) }
                    }
                }

                // La voz es la protagonista y el mapa ya no guía: lo hace el
                // navegador del usuario, al lado. El mapa, si sale, enseña el
                // itinerario (SPEC §4.4). Compacta cuando comparte pantalla.
                val metrics = CarTheme.metrics
                val split by multiWindow.collectAsState()
                // Pleos abre todas las apps en multiventana, aunque la ventana
                // mida 1600 dp: compartir pantalla solo compacta si de verdad estrecha.
                // Estrecha pero alta —el hueco pequeño de Pleos—: el mapa arriba y el
                // panel abajo. Solo la estrecha y apaisada se queda sin mapa.
                val compact = (metrics.widthDp < COMPACT_WIDTH || (split && metrics.widthDp < SPLIT_COMPACT_WIDTH)) && !metrics.stacked
                val plan by shownPlan.collectAsState()
                val shownPlanUi = plan?.takeIf {
                    currentTour != null || itinerary.state is ItineraryConversation.State.Proposed || itinerary.state is ItineraryConversation.State.Saved
                }
                val tourUi = shownPlanUi?.let { tourUiOf(it, currentTour) }
                val searchShown = searchQuery.collectAsState().value
                val results = searchResults.collectAsState().value

                val inPip by pip.collectAsState()
                val imgs by images.collectAsState()
                LaunchedEffect(Unit) { refreshSaved() }
                // Las imágenes de lo que se enseña, en cuanto se enseña.
                LaunchedEffect(upcoming.map { it.id }, comeback) { picture(upcoming) }
                LaunchedEffect(results.map { it.id }, comeback) { picture(results) }
                val searchUi = searchShown?.let { query ->
                    SearchUi(
                        title = if (query.endsWith(SIMILAR_MARK)) {
                            query.removeSuffix(SIMILAR_MARK)
                        } else if (" · " in query) {
                            query.replaceFirstChar { it.uppercase() }
                        } else {
                            stringResource(com.secretworld.auto.feature.discover.R.string.search_nearby, query.replaceFirstChar { it.uppercase() })
                        },
                        places = results.pictured(imgs),
                    )
                }
                // Tocar una sugerencia es decirla: pasa por el mismo camino que la voz.
                // "Mis itinerarios" siempre: también es donde se empieza uno nuevo.
                val suggestionsUi = (listOf(myItineraries(language)) + suggestionsFor(language)).map { text ->
                                SearchShortcut(label = text) { voiceInput.inject(text) }
                            }
                val shortcutsUi = SHORTCUTS.map { (category, label) ->
                                val text = label(language)
                                SearchShortcut(label = text.replaceFirstChar { it.uppercase() }, category = category) { findPlaces(text, category, announce = true) }
                            }
                // Itinerarios y ajustes: a la derecha sobre el mapa, o en la cabecera.
                val menuCtx = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                // Al conducir, lo que el coche restringe: sin ajustes, la lista corta, sin filtros.
                val limits = vehicleState.activeLimits
                // Lo que no se puede tener abierto al conducir se cierra, venga de
                // donde venga: un toque, la voz o "escuchar" desde fuera. La ficha
                // de un sitio deja paso al sitio elegido en la lista, con sus botones.
                LaunchedEffect(panel, limits) {
                    val blocked = when (val open = panel) {
                        is Panel.Detail -> limits.limitContent.also { if (it) homeSelected.value = open.place }
                        Panel.Settings, Panel.Itinerary -> limits.noSetup
                        Panel.Home -> false
                    }
                    if (blocked) panel = Panel.Home
                }
                val menuEntries = if (limits.noSetup) emptyList() else listOf(
                    MenuEntry(MenuIcon.ITINERARIES, myItineraries(language)) {
                        answer = openLibrary(menuCtx).ifEmpty { null }
                    },
                    MenuEntry(MenuIcon.SETTINGS, settingsLabel(language)) { panel = Panel.Settings },
                )
                val homeAt by homeSelected.collectAsState()
                val toldAt by homeFocus.collectAsState()
                val menu = rememberMenuRailState()
                val radiusKm by homeRadiusKm.collectAsState()
                // Lo de alrededor, dentro del radio y del más cercano al más lejano:
                // no la ciudad entera. Si dentro hay muy poco, el radio se amplía solo
                // —un rastreo, como en las búsquedas— hasta que haya algo que ver.
                val sights = remember(places, nearKey, radiusKm) {
                    val sorted = places.sortedBy { vehicleState.position.distanceTo(it.position) }
                    var reach = radiusKm * 1000.0
                    var inside = sorted.filter { vehicleState.position.distanceTo(it.position) <= reach }
                    while (inside.size < FEW_SIGHTS && reach < SCAN_MAX_M && inside.size < sorted.size) {
                        reach *= 2
                        inside = sorted.filter { vehicleState.position.distanceTo(it.position) <= reach }
                    }
                    inside to reach
                }
                val around = sights.first
                Box(Modifier.fillMaxSize().collapseMenuOnOutsideTap(menu)) {
                    val shelf by library.collectAsState()
                    val shelfAt by librarySelected.collectAsState()
                    val fly by flyover.collectAsState()
                    val draftNow by drafting.collectAsState()
                    val draftUi = TourUi(
                        stops = emptyList(),
                        proposed = true,
                        current = -1,
                        summary = "",
                        title = stringResource(R.string.itinerary_draft),
                    )
                    // Si al abrir la app no hubo red, la clave del mapa no llegó: se
                    // vuelve a pedir al enseñar un itinerario, o el mapa sale negro.
                    val flying = fly != null

                    // Un solo mapa para el inicio, "Mis itinerarios" y el itinerario: es
                    // el mundo, y no se va; lo que cambia es el panel de encima. Con "Mis
                    // itinerarios" abierta, también en compacto: es su fondo.
                    val itineraryMap = fly?.takeIf { (!compact || shelf != null) && !inPip }
                    val homeMap = itineraryMap == null && panel is Panel.Home && !inPip && !compact
                    if (itineraryMap != null || homeMap) {
                        LaunchedEffect(around.map { it.id }, comeback) { picture(around) }
                        LaunchedEffect(itineraryMap?.stops?.map { it.id }, itineraryMap?.candidates?.map { it.id }, comeback) {
                            itineraryMap?.let { picture(it.stops + it.candidates) }
                        }
                        val places = searchUi?.places ?: around.pictured(imgs)
                        val searchingNow by searching.collectAsState()
                        // El anillo del rastreo desde que empieza: en la primera búsqueda
                        // aún no hay resultados, y el de "Qué ver" se quedaba puesto.
                        val scan = searchScan.collectAsState().value?.takeIf { searchUi != null || searchingNow }
                        val selectedPlace = homeAt?.takeIf { chosen -> places.any { it.id == chosen.id } }
                        val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                        val screen = when {
                            itineraryMap == null -> HudScreen.HOME
                            shelf != null -> HudScreen.LIBRARY
                            else -> HudScreen.ITINERARY
                        }
                        // Lo último de cada pantalla: la que se va se sigue viendo mientras sale.
                        var lastShelf by remember { mutableStateOf<List<SavedItinerary>>(emptyList()) }
                        shelf?.let { lastShelf = it }
                        var lastTour by remember { mutableStateOf<TourUi?>(null) }
                        (tourUi ?: draftUi.takeIf { draftNow })?.let { lastTour = it }
                        TourFlyover(
                            // Conduciendo no se arma el itinerario: sin los "+" de alrededor,
                            // que además tapaban el mapa.
                            state = itineraryMap?.pictured(imgs)?.copy(city = where)
                                ?.let { if (limits.noSetup) it.copy(candidates = emptyList()) else it } ?: FlyoverState(
                                start = vehicleState.position,
                                stops = emptyList(),
                                times = emptyList(),
                                path = emptyList(),
                                legEnds = emptyList(),
                                summary = "",
                                intro = false,
                                focus = toldAt ?: selectedPlace,
                                candidates = spreadOut(places, MAP_MARKERS_MAX),
                                pickable = true,
                                me = vehicleState.position,
                                // Buscando, el anillo es el del rastreo y el mapa se
                                // centra en él —en la zona pedida, aunque esté lejos—;
                                // si no, el radio de "Qué ver" alrededor del coche.
                                radiusMeters = scan?.radiusM ?: sights.second,
                                ringCenter = scan?.center,
                                scanning = searchingNow,
                            ),
                            onIntroDone = { flyover.value = flyover.value?.copy(intro = false) },
                            onAddPlace = { place ->
                                if (itineraryMap == null) homeSelected.value = place else answer = addToItinerary(place, c)
                            },
                            overlay = {
                                // Cambiar de pantalla es cambiar de escena, como en el menú de un
                                // juego: el panel de ahora sale por la izquierda y el nuevo entra
                                // desde fuera de la pantalla, un instante después, y ocupa su sitio.
                                val reduced = Motion.reduced
                                AnimatedContent(
                                    targetState = screen,
                                    transitionSpec = {
                                        val offstage = { width: Int -> -(width * HUD_OFFSTAGE).toInt() }
                                        val enter = if (reduced) {
                                            fadeIn(snap())
                                        } else {
                                            slideInHorizontally(tween(HUD_ENTER_MS, delayMillis = HUD_ENTER_DELAY_MS, easing = EaseOutCubic), offstage) +
                                                fadeIn(tween(HUD_ENTER_MS / 2, delayMillis = HUD_ENTER_DELAY_MS))
                                        }
                                        val exit = if (reduced) {
                                            fadeOut(snap())
                                        } else {
                                            slideOutHorizontally(tween(HUD_EXIT_MS, easing = EaseInCubic), offstage) + fadeOut(tween(HUD_EXIT_MS))
                                        }
                                        // El que entra, por encima del que se va.
                                        (enter togetherWith exit).apply { targetContentZIndex = 1f }
                                    },
                                    label = "hud",
                                ) { shown ->
                                    Box(Modifier.fillMaxSize()) {
                                        when (shown) {
                                            HudScreen.HOME -> HomeOverlay(
                                                city = where ?: upcoming.firstOrNull()?.city,
                                                offline = catalogueResult?.source == CatalogueRepository.Source.FALLBACK,
                                                voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                                                nowPlaying = (nowPlayingOf(narrationState, tick) ?: installingOf(modelsPercentNow))
                                                    ?.takeUnless { narrationState is NarrationController.State.Speaking },
                                                notices = notices,
                                                tour = tourUi,
                                                search = searchUi,
                                                searching = searchingNow,
                                                nearby = around.pictured(imgs),
                                                origin = vehicleState.position,
                                                navigation = navigationUi,
                                                shortcuts = shortcutsUi,
                                                activeSearch = searchShown,
                                                radiusKm = radiusKm,
                                                selected = selectedPlace,
                                                onSelect = { homeSelected.value = it },
                                                onDetails = { panel = Panel.Detail(it) },
                                                onListen = { play(it) },
                                                onNavigate = { navigateTo(it) },
                                                onAdd = { place -> answer = addToItinerary(place, c) },
                                                onStopNarration = { narration.stop() },
                                                onStopNavigation = { endNavigation() },
                                                onClearSearch = ::clearSearch,
                                                limits = limits,
                                                            )
                                            HudScreen.LIBRARY -> {
                                                val saved = lastShelf
                                                fun act(index: Int, action: ItineraryLibrary.Action) {
                                                    if (index in saved.indices) answer = libraryChoice(saved, ItineraryLibrary.Choice(index, action), c).ifEmpty { null }
                                                }
                                                ItineraryLibraryOverlay(
                                                    items = saved.map(::savedUiOf),
                                                    selected = shelfAt,
                                                    voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                                                    onSelect = { previewSaved(it) },
                                                    onOpen = { act(it, ItineraryLibrary.Action.OPEN) },
                                                    onStart = { act(it, ItineraryLibrary.Action.START) },
                                                    onDelete = { act(it, ItineraryLibrary.Action.DELETE) },
                                                    onSuggest = {
                                                        closeLibrary()
                                                        answer = itineraryStep(itinerary.request(ItineraryRequest(), profiles.load()), c)
                                                    },
                                                    onBuild = { answer = buildItinerary(c) },
                                                    onClose = ::closeLibrary,
                                                    limits = limits,
                                                )
                                            }
                                            HudScreen.ITINERARY -> lastTour?.let { ui ->
                                                ItineraryOverlay(
                                                    tour = ui,
                                                    voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                                                    speaking = narrationState is NarrationController.State.Speaking && !(narrationState as NarrationController.State.Speaking).preparing ||
                                                        narrationState is NarrationController.State.Playing,
                                                    onClose = ::closeItineraryView,
                                                    limits = limits,
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    } else if (panel is Panel.Home && compact && !inPip) {
                        // En una ventana estrecha —el hueco pequeño de Pleos, media
                        // pantalla— no cabe el mapa al lado: el mismo panel, a todo el
                        // ancho. Las secciones y la lista entera se ven y se tocan; la
                        // voz queda en su punto y en lo que dijo, arriba.
                        LaunchedEffect(around.map { it.id }, comeback) { picture(around) }
                        val places = searchUi?.places ?: around.pictured(imgs)
                        val searchingNow by searching.collectAsState()
                        val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            HomeOverlay(
                                city = where ?: upcoming.firstOrNull()?.city,
                                offline = catalogueResult?.source == CatalogueRepository.Source.FALLBACK,
                                voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                                nowPlaying = (nowPlayingOf(narrationState, tick) ?: installingOf(modelsPercentNow))
                                    ?.takeUnless { narrationState is NarrationController.State.Speaking },
                                notices = notices,
                                tour = tourUi,
                                search = searchUi,
                                searching = searchingNow,
                                nearby = around.pictured(imgs),
                                origin = vehicleState.position,
                                navigation = navigationUi,
                                shortcuts = shortcutsUi,
                                activeSearch = searchShown,
                                radiusKm = radiusKm,
                                // Sin mapa en el que señalarlo, tocar un sitio abre su ficha.
                                // Conduciendo, no hay ficha: se elige, con sus botones.
                                selected = if (limits.limitContent) homeAt?.takeIf { chosen -> places.any { it.id == chosen.id } } else null,
                                onSelect = { if (limits.limitContent) homeSelected.value = it else panel = Panel.Detail(it) },
                                onDetails = { panel = Panel.Detail(it) },
                                onListen = { play(it) },
                                onNavigate = { navigateTo(it) },
                                onAdd = { place -> answer = addToItinerary(place, c) },
                                onStopNarration = { narration.stop() },
                                onStopNavigation = { endNavigation() },
                                onClearSearch = ::clearSearch,
                                fullWidth = true,
                                menu = { MenuRail(entries = menuEntries, state = menu, inline = true) },
                                limits = limits,
                            )
                        }
                    } else if (panel is Panel.Home || inPip) {
                        AssistantScreen(
                            mini = inPip,
                            compact = compact,
                            city = where ?: upcoming.firstOrNull()?.city,
                            offline = catalogueResult?.source == CatalogueRepository.Source.FALLBACK,
                            mode = mode,
                            voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                            speaking = narrationState is NarrationController.State.Speaking && !(narrationState as NarrationController.State.Speaking).preparing ||
                                narrationState is NarrationController.State.Playing,
                            nowPlaying = (nowPlayingOf(narrationState, tick) ?: installingOf(modelsPercentNow))
                                // Una respuesta del asistente ya está en los subtítulos.
                                ?.takeUnless { narrationState is NarrationController.State.Speaking },
                            notices = notices,
                            tour = tourUi,
                            search = searchUi,
                            nearby = upcoming.pictured(imgs),
                            origin = vehicleState.position,
                            navigation = navigationUi,
                            // Tocar una sugerencia es decirla: pasa por el mismo camino que la voz.
                            // "Mis itinerarios" siempre: también es donde se empieza uno nuevo.
                            suggestions = suggestionsUi,
                            shortcuts = shortcutsUi,
                            onSelect = { panel = Panel.Detail(it) },
                            onListen = { play(it) },
                            onNavigate = { navigateTo(it) },
                            onStopNarration = { narration.stop() },
                            onStopNavigation = { endNavigation() },
                            onClearSearch = ::clearSearch,
                            onAdd = { place -> answer = addToItinerary(place, Phrasebook.Context(vehicleState.position, upcoming, memory, language)) },
                        )
                    } else {
                        PanelContent(
                            panel = panel,
                            upcoming = upcoming,
                            vehiclePosition = vehicleState.position,
                            mode = mode,
                            result = catalogueResult,
                            nowPlaying = nowPlayingOf(narrationState, tick) ?: installingOf(modelsPercentNow),
                            voice = voiceUiOf(voiceState, heard, answer, listening, hearingNow, thinking),
                            navigation = navigationUi,
                            notices = notices,
                            onPanel = { panel = it },
                        )
                    }

                    val addingNow by adding.collectAsState()
                    if (!inPip) {
                        val c = Phrasebook.Context(vehicleState.position, upcoming, memory, language)
                        // Lo que pregunta o propone el itinerario, sobre el mapa y con las
                        // respuestas a la vista: sin voz, la única forma de seguir. No
                        // tapa la presentación mientras vuela.
                        val presenting = flyover.collectAsState().value?.intro == true
                        ItineraryPrompt(
                            prompt = itineraryPrompt(c).takeUnless { presenting },
                            panelShare = if (compact) 0f else CarTheme.metrics.overlayShare,
                        )
                        AddToPicker(
                            place = addingNow,
                            saved = addingSaved.map(::savedUiOf),
                            onPick = { answer = addToSaved(it, c).ifEmpty { null } },
                            onNew = { addingNow?.let { place -> answer = startNewWith(place, c) } },
                            onDismiss = { adding.value = null },
                        )
                    }

                    // Un solo botón discreto para los ajustes —simulador y silencio
                    // incluidos—, en vez de una barra fija que estorbaba.
                    // Arriba a la derecha, la barra de iconos: un toque enseña qué es,
                    // otro lo abre. Con la vista de un itinerario delante, solo los ajustes.
                    // En ventana estrecha van en la cabecera del panel, no aparte.
                    if (panel is Panel.Home && !inPip && itineraryMap == null && !compact) {
                        MenuRail(
                            entries = menuEntries,
                            state = menu,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .panelInsetsPadding()
                                // Arriba a la altura del panel de la izquierda.
                                .padding(end = CarTheme.dimens.spaceS),
                        )
                    }


                    // El primer arranque, a pantalla completa como la carga de un juego:
                    // mientras se descomprimen la voz y los modelos. Se va con un
                    // fundido que se aleja, y debajo ya está la app.
                    val stageNow by modelsStage.collectAsState()
                    val voicePercent = (narrationState as? NarrationController.State.InstallingVoice)?.percent
                    val loadingPercent = modelsPercentNow ?: voicePercent
                    val loadingStage = if (modelsPercentNow == null) LoadingStage.VOICE else stageNow
                    androidx.compose.animation.AnimatedVisibility(
                        visible = loadingPercent != null && !inPip,
                        enter = androidx.compose.animation.fadeIn(snap()),
                        exit = androidx.compose.animation.fadeOut(tween(LOADING_EXIT_MS)) +
                            androidx.compose.animation.scaleOut(tween(LOADING_EXIT_MS), targetScale = 1.08f),
                    ) {
                        var lastPercent by remember { mutableStateOf(0) }
                        loadingPercent?.let { lastPercent = it }
                        LoadingScreen(stage = loadingStage, percent = lastPercent)
                    }
                }
            }
        }
    }

    /** Qué panel hay sobre el mapa. */
    private enum class HudScreen { HOME, LIBRARY, ITINERARY }

    @Composable
    private fun PanelContent(
        panel: Panel,
        upcoming: List<Place>,
        vehiclePosition: Coordinates,
        mode: DrivingMode,
        result: CatalogueRepository.Result?,
        nowPlaying: NowPlaying?,
        voice: VoiceUi,
        navigation: NavigationUi?,
        notices: List<PermissionNotice>,
        onPanel: (Panel) -> Unit,
    ) {
        when (panel) {
            Panel.Home -> RoutePanel(
                places = upcoming,
                origin = vehiclePosition,
                mode = mode,
                city = upcoming.firstOrNull()?.city,
                nowPlaying = nowPlaying,
                voice = voice,
                offline = result?.source == CatalogueRepository.Source.FALLBACK,
                onSelect = { onPanel(Panel.Detail(it)) },
                onListen = { play(it) },
                onNavigate = { navigateTo(it) },
                navigation = navigation,
                onStopNavigation = { endNavigation() },
                notices = notices,
                onStopNarration = { narration.stop() },
                search = searchQuery.collectAsState().value?.let { query ->
                    SearchUi(
                        // Con zona, o si son parecidos, el título ya lo dice; si no, "cerca".
                        title = if (query.endsWith(SIMILAR_MARK)) {
                            query.removeSuffix(SIMILAR_MARK)
                        } else if (" · " in query) {
                            query.replaceFirstChar { it.uppercase() }
                        } else {
                            stringResource(com.secretworld.auto.feature.discover.R.string.search_nearby, query.replaceFirstChar { it.uppercase() })
                        },
                        places = searchResults.collectAsState().value,
                    )
                },
                onClearSearch = ::clearSearch,
                shortcuts = SHORTCUTS.map { (category, label) ->
                    val text = label(language)
                    SearchShortcut(label = text.replaceFirstChar { it.uppercase() }) { findPlaces(text, category, announce = true) }
                },
            )

            is Panel.Detail -> {
                // Con la foto que se encontró, y su autor sobre esa misma foto.
                val shown = panel.place.pictured(images.collectAsState().value)
                PlaceDetailPanel(
                    place = shown,
                    onListen = { play(panel.place) }.takeUnless { narration.silent.collectAsState().value },
                    onNavigate = {
                        navigateTo(panel.place)
                        onPanel(Panel.Home)
                    },
                    onClose = { onPanel(Panel.Home) },
                    // El sitio en el mapa, si la build lo tiene: no en el vehículo, donde
                    // el mapa es del navegador.
                    map = if (com.secretworld.auto.map.hasSpotMap) {
                        { modifier -> com.secretworld.auto.map.SpotMap(panel.place.position, modifier) }
                    } else {
                        null
                    },
                    // Quién hizo la foto: se averigua al abrir la ficha, no al buscarla.
                    photoCredit = androidx.compose.runtime.produceState<String?>(null, shown.imageUrl) {
                        value = shown.imageUrl?.let { placeImages.credit(it) }
                    }.value,
                )
            }

            Panel.Itinerary -> ItineraryPanel(
                title = upcoming.firstOrNull()?.city.let { city ->
                    language.say(
                        en = "A morning in ${city ?: "town"}",
                        es = "Una mañana en ${city ?: "la ciudad"}",
                        it = city?.let { "Una mattina a $it" } ?: "Una mattina in città",
                    )
                },
                stops = upcoming.take(5),
                onSelect = { onPanel(Panel.Detail(it)) },
                onStart = { upcoming.firstOrNull()?.let { play(it) } },
                onClose = { onPanel(Panel.Home) },
            )

            Panel.Settings -> SettingsPanel(
                // Cada idioma con su propio nombre: quien no entiende el actual
                // tiene que poder encontrar el suyo.
                languages = availableLanguages().map { available ->
                    LanguageOption(
                        code = available.code,
                        label = available.say(en = "English", es = "Español", it = "Italiano"),
                        selected = available == language,
                    )
                },
                onLanguage = { code -> VoiceLanguage.fromTag(code)?.let(::switchLanguage) },
                // Con la voz de la plataforma no hay nada nuestro que enseñar ni borrar.
                voiceInstalled = narration.voiceInstalled.takeUnless { narration.speaksLive },
                voiceSizeMb = 21,
                catalogueSource = when (result?.source) {
                    CatalogueRepository.Source.LIVE -> stringResource(com.secretworld.auto.feature.parked.R.string.catalogue_live, result.places.size)
                    CatalogueRepository.Source.FALLBACK -> stringResource(com.secretworld.auto.feature.parked.R.string.catalogue_fallback)
                    CatalogueRepository.Source.POI -> stringResource(com.secretworld.auto.feature.parked.R.string.catalogue_poi, result.places.size)
                    null -> stringResource(com.secretworld.auto.feature.parked.R.string.catalogue_loading)
                },
                radii = RADII_KM,
                radiusKm = homeRadiusKm.collectAsState().value,
                onRadius = ::setRadius,
                darkTheme = darkTheme(),
                onDarkTheme = ::setDarkTheme,
                navigators = navigatorOptions(navigatorChoice.collectAsState().value),
                onNavigator = ::setNavigator,
                passingCues = passingCuesOn.collectAsState().value,
                onPassingCues = ::setPassingCues,
                // Mira qué hay en disco: una vez al abrir Ajustes, no en cada recomposición.
                credits = stringResource(com.secretworld.auto.feature.parked.R.string.credits_photos).let { photos ->
                    androidx.compose.runtime.remember(photos) { credits(photos) }
                },
                understanding = understandingSetting(
                    Gemma4Download.state(this).collectAsState().value,
                    understandingOn.collectAsState().value,
                ),
                onDownloadUnderstanding = { Gemma4Download.start(this) },
                onUnderstanding = ::setUnderstanding,
                onRemoveVoice = { },
                onClose = { onPanel(Panel.Home) },
                testingStatus = "${stringResource(if (mode == DrivingMode.PARKED) R.string.mode_parked else R.string.mode_driving)} · %.0f km/h"
                    .format(vehicle.state.collectAsState().value.speedMetersPerSecond * 3.6)
                    .takeIf { BuildConfig.DEBUG },
                // El simulador, solo en las builds de pruebas: no forma parte del producto.
                testing = if (BuildConfig.DEBUG) testingActions() else emptyList(),
            )
        }
    }

    /**
     * Lo que se enseña del asistente.
     *
     * Con escucha permanente, `Listening` es el estado normal y **no se anuncia**:
     * un cartel fijo de "escuchando" deja de leerse en dos minutos. Lo que sí se
     * enseña siempre es que el micrófono está vivo, en el botón de la cabecera.
     */
    private fun voiceUiOf(
        state: VoiceInput.State,
        heard: String?,
        answer: String?,
        handsFreeOn: Boolean,
        hearingNow: Boolean,
        thinkingNow: Boolean,
    ) = VoiceUi(
        status = when {
            !voiceInput.available -> VoiceStatus.UNAVAILABLE
            thinkingNow -> VoiceStatus.THINKING
            hearingNow -> VoiceStatus.HEARING
            state is VoiceInput.State.Listening -> VoiceStatus.YOUR_TURN
            handsFreeOn -> VoiceStatus.WAITING
            else -> VoiceStatus.OFF
        },
        wakeWord = WakeWord.spoken(language),
        listening = state is VoiceInput.State.Listening && !handsFreeOn,
        handsFree = handsFreeOn,
        heard = heard,
        answer = answer ?: (state as? VoiceInput.State.Failed)?.takeUnless { it.quiet }?.reason,
    )

    private fun nowPlayingOf(state: NarrationController.State, @Suppress("UNUSED_PARAMETER") tick: Int) =
        when (state) {
            is NarrationController.State.Speaking -> NowPlaying(
                placeName = state.text,
                positionMs = 0,
                durationMs = 0,
                preparing = state.preparing,
            )
            is NarrationController.State.Playing -> NowPlaying(
                placeName = state.placeName,
                positionMs = narration.positionMs(),
                durationMs = state.durationMs,
            )
            is NarrationController.State.Synthesizing ->
                NowPlaying(state.placeName, 0, 0, preparing = true)
            is NarrationController.State.InstallingVoice ->
                NowPlaying(getString(R.string.installing_voice, state.percent), 0, 0, preparing = true, stoppable = false)
            is NarrationController.State.Failed ->
                NowPlaying(state.reason, 0, 0, preparing = true, stoppable = false)
            NarrationController.State.Idle -> null
        }

    /** El primer arranque, mientras se instalan los modelos que trae el APK. */
    private fun installingOf(percent: Int?) =
        percent?.let { NowPlaying(getString(R.string.installing_models, it), 0, 0, preparing = true, stoppable = false) }

    /**
     * Ejecuta la orden y devuelve **lo que se le contesta al conductor**.
     *
     * Tres reglas de fondo:
     *
     * - Lo que no se sabe hacer **se dice en voz alta**, no se ignora. "Llévame
     *   ahí" no funciona porque la librería de navegación de Pleos no es pública
     *   (ver docs/OPEN-QUESTIONS.md), y callarse eso deja al conductor esperando
     *   una maniobra que nunca llega.
     * - La frase la pone quien mejor la sepa poner: si el modelo redactó una con
     *   el contexto que se le dio, esa; si fue la gramática, el [Phrasebook] con
     *   el mismo contexto. Nunca una frase fija sin más.
     * - Cuando se pregunta algo, el turno se abre **al terminar de hablar**.
     */
    private fun obey(
        resolution: Resolution,
        c: Phrasebook.Context,
        onSkip: (Place) -> Unit,
    ): String {
        val said = resolution.reply
        return when (val command = resolution.command) {
            is VoiceCommand.TellMeAbout -> {
                memory.focusOn(command.place)
                if (catalogue.textFor(command.place, language).isNullOrBlank()) {
                    // Un sitio de búsqueda: no hay historia, hay dirección. Se
                    // ofrece llevar y se espera el "sí".
                    offered = command.place
                    val reply = Phrasebook.offerRoute(c, command.place)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                    return reply
                }
                if (untranslatable(command.place)) {
                    offered = command.place
                    val reply = Phrasebook.noStoryInLanguage(c, command.place)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                    return reply
                }
                // Traducir tarda: se dice y se pregunta, y el conductor sabe a qué espera.
                if (narration.needsTranslation(command.place)) {
                    translationOffered = command.place
                    val reply = Phrasebook.offerTranslation(c, command.place)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                    focusMapOn(command.place)
                    return reply
                }
                // Una breve introducción y, cuando termine, la narración. Sin
                // introducción, narrar sin más es la respuesta, como antes.
                val intro = said ?: if (narration.isPrepared(command.place)) Phrasebook.playing(c, command.place) else Phrasebook.preparing(c, command.place)
                narration.say(intro) { hear(command.place) }
                focusMapOn(command.place)
                intro
            }

            is VoiceCommand.NavigateToNamed -> {
                // Un sitio concreto: se busca por su nombre y, si el primero es
                // el pedido, se va. Si hay dudas, se enumeran para elegir.
                val reply = said ?: Phrasebook.lookingFor(c, command.name)
                narration.say(reply)
                navigateToNamed(command.name, command.area)
                reply
            }

            is VoiceCommand.FindPlaces -> {
                val reply = said ?: command.area?.let { area ->
                    Phrasebook.searchingIn(c, command.query, if (area == VoiceGrammar.CITY_CENTRE) Phrasebook.cityCentre(c) else area.replaceFirstChar { it.uppercase() })
                } ?: Phrasebook.searching(c, command.query)
                narration.say(reply)
                findPlaces(command.query, VoiceGrammar.searchCategoryOf(command.query), area = command.area)
                reply
            }

            VoiceCommand.Yes -> {
                // Lo último ofrecido manda: traducir una historia, la de la parada
                // a la que se acaba de llegar, buscar dónde comer, o llevar a un sitio.
                translationOffered?.let { place ->
                    translationOffered = null
                    val intro = Phrasebook.translating(c, place)
                    narration.say(intro) { hear(place) }
                    memory.focusOn(place)
                    return intro
                }
                // Un aviso al pasar se contesta en seguida: más tarde, el sí es otra cosa.
                passingOffered?.takeIf { android.os.SystemClock.elapsedRealtime() - lastPassingAt < PASSING_ANSWER_MS }?.let { place ->
                    passingOffered = null
                    val intro = if (narration.needsTranslation(place)) Phrasebook.translating(c, place) else Phrasebook.playing(c, place)
                    narration.say(intro) { hear(place) }
                    memory.focusOn(place)
                    return intro
                }
                passingOffered = null
                storyOffered?.let { stop ->
                    storyOffered = null
                    val intro = if (narration.needsTranslation(stop)) Phrasebook.translating(c, stop) else Phrasebook.playing(c, stop)
                    narration.say(intro) { hear(stop) }
                    memory.focusOn(stop)
                    return intro
                }
                if (moveOnOffered) {
                    moveOnOffered = false
                    return advanceTour(c)
                }
                if (lunchOffered) {
                    lunchOffered = false
                    val query = language.say(en = "restaurant", es = "restaurante", it = "ristorante")
                    val reply = Phrasebook.searching(c, query)
                    narration.say(reply)
                    findPlaces(query, VoiceGrammar.searchCategoryOf(query))
                    return reply
                }
                val place = offered
                offered = null
                if (place == null) {
                    // Un "sí" sin nada ofrecido es contestar al "¿Sí?": quiere
                    // hablar. Se le da paso con algo corto y se escucha otra vez.
                    // Antes caía en "no te entendí", una frase de veinte palabras
                    // que en un móvil lento dejaba el micrófono mudo varios
                    // segundos: parecía que la app se había bloqueado.
                    val reply = goAhead(language)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                    reply
                } else {
                    // Con navegador, en silencio: el suyo ya anuncia la ruta.
                    val reply = Phrasebook.routingTo(c, place)
                    if (!hasExternalNavigation()) narration.say(reply)
                    navigateTo(place, announce = false)
                    reply
                }
            }

            VoiceCommand.No -> {
                offered = null
                translationOffered = null
                passingOffered = null
                // No a seguir: sin prisa, se queda.
                if (moveOnOffered) {
                    moveOnOffered = false
                    val reply = Phrasebook.stayLonger(c)
                    narration.say(reply)
                    return reply
                }
                // En un itinerario, decir que no a la historia o a comer es seguir.
                if (tour.value != null && (storyOffered != null || lunchOffered)) {
                    storyOffered = null
                    lunchOffered = false
                    return advanceTour(c)
                }
                val reply = said ?: Phrasebook.stopped(c)
                narration.say(reply)
                reply
            }

            VoiceCommand.WhatIsNearby -> {
                clearSearch()
                // Enumerar, no narrar: "¿qué hay cerca?" pide una lista. Con
                // distancia, y con pregunta al final para que "el segundo"
                // signifique algo después.
                val nearby = c.around.take(3)
                memory.listed(nearby)
                val reply = said ?: if (nearby.isEmpty()) Phrasebook.nothingNearby(c) else Phrasebook.nearby(c, nearby)
                narration.say(reply) { if (nearby.isNotEmpty()) voiceInput.listenForAnswer() }
                reply
            }

            VoiceCommand.TellMeMore -> {
                val reply = said ?: Phrasebook.noMore(c)
                narration.say(reply)
                reply
            }

            is VoiceCommand.TakeMeThere -> {
                val target = command.place ?: memory.focus ?: memory.listed.firstOrNull()
                if (target == null) {
                    val reply = Phrasebook.noDestination(c)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                    reply
                } else {
                    val reply = said ?: Phrasebook.routingTo(c, target)
                    if (!hasExternalNavigation()) narration.say(reply)
                    navigateTo(target, announce = false)
                    reply
                }
            }

            VoiceCommand.Skip -> {
                // En un itinerario, "siguiente parada" o "salta esta" es pasar a la siguiente.
                if (tour.value != null) {
                    narration.stop()
                    return advanceTour(c)
                }
                val current = memory.focus ?: c.around.firstOrNull()
                if (current == null) {
                    val reply = said ?: Phrasebook.nothingToSkip(c)
                    narration.say(reply)
                    reply
                } else {
                    narration.stop()
                    onSkip(current)
                    val next = c.around.firstOrNull { it.id != current.id }
                    val reply = said ?: Phrasebook.skipped(c, current, next)
                    narration.say(reply)
                    reply
                }
            }

            is VoiceCommand.SwitchLanguage -> {
                if (command.language !in availableLanguages()) {
                    // Sin voz en ese idioma no se puede hablar en él: se dice, no se finge.
                    val reply = language.say(
                        en = "I don't have that language on this device.",
                        es = "No tengo ese idioma en este dispositivo.",
                        it = "Non ho quella lingua su questo dispositivo.",
                    )
                    narration.say(reply)
                    reply
                } else {
                    // La confirmación se dice ya en el idioma nuevo, al reabrir.
                    switchLanguage(command.language, announce = true)
                    Phrasebook.nowSpeaking(command.language)
                }
            }

            VoiceCommand.EndRoute -> {
                narration.stop()
                if (tour.value != null) {
                    val floating = isInPictureInPictureMode
                    if (externalRouteOpen && usesPleosNavigation) lifecycleScope.launch { pleosNavigation.cancel() }
                    endTour()
                    endNavigation()
                    val reply = withNavigatorHint(Phrasebook.itineraryEnded(c), c, floating)
                    narration.say(reply)
                    return reply
                }
                // La ruta va en el navegador: terminarla es volver a la app a
                // pantalla completa. El navegador no se puede cerrar desde aquí; se
                // dice cómo.
                if (externalRouteOpen) {
                    val floating = isInPictureInPictureMode
                    if (usesPleosNavigation) lifecycleScope.launch { pleosNavigation.cancel() }
                    endNavigation()
                    leavePip()
                    val reply = withNavigatorHint(Phrasebook.routeEnded(c), c, floating)
                    narration.say(reply)
                    return reply
                }
                if (activeRoute.value == null) {
                    val reply = Phrasebook.stopped(c)
                    narration.say(reply)
                    reply
                } else {
                    endNavigation()
                    val reply = Phrasebook.routeEnded(c)
                    narration.say(reply)
                    reply
                }
            }

            VoiceCommand.Stop -> {
                narration.stop()
                val reply = said ?: Phrasebook.stopped(c)
                narration.say(reply)
                reply
            }

            is VoiceCommand.PlanItinerary -> itineraryStep(itinerary.request(command.request, profiles.load()), c)

            VoiceCommand.StartItinerary -> {
                // Con uno solo, ese; con varios, se pregunta cuál con la ventana delante.
                val saved = savedList()
                when (saved.size) {
                    0 -> Phrasebook.noSavedItinerary(c).also { narration.say(it) }
                    1 -> libraryChoice(saved, ItineraryLibrary.Choice(0, ItineraryLibrary.Action.START), c)
                    else -> openLibrary(c)
                }
            }

            VoiceCommand.ShowItineraries -> openLibrary(c)

            // Sin itinerario a la vista: empieza uno con ese sitio. Con uno, lo
            // atiende antes la conversación como un cambio.
            is VoiceCommand.AddToItinerary -> addToItinerary(command.place, c)

            VoiceCommand.BuildItinerary -> buildItinerary(c)

            VoiceCommand.ForgetProfile -> {
                profiles.clear()
                val reply = Phrasebook.profileForgotten(c)
                narration.say(reply)
                reply
            }

            is VoiceCommand.ChooseAction -> {
                // Se nombró un lugar sin decir qué hacer: se pregunta. Un "sí" o
                // "llévame" llevan (queda ofrecido y en foco); "la historia" lo
                // cuenta. Sin historia no hay nada que elegir: se ofrece llevar.
                memory.focusOn(command.place)
                offered = command.place
                val reply = if (catalogue.textFor(command.place, language).isNullOrBlank()) {
                    Phrasebook.offerRoute(c, command.place)
                } else {
                    Phrasebook.chooseAction(c, command.place)
                }
                narration.say(reply) { voiceInput.listenForAnswer() }
                reply
            }

            is VoiceCommand.WhichOne -> {
                memory.listed(command.places, choosing = true)
                val reply = Phrasebook.whichOne(c, command.places)
                narration.say(reply) { voiceInput.listenForAnswer() }
                reply
            }

            is VoiceCommand.Clarify -> {
                // Entendió a medias: pregunta y, cuando termine, abre el turno.
                narration.say(command.question) { voiceInput.listenForAnswer() }
                command.question
            }

            is VoiceCommand.NotUnderstood -> {
                val reply = Phrasebook.notUnderstood(c)
                narration.say(reply)
                reply
            }
        }
    }

    // ------------------------------------------------------------------ itinerarios

    /** Hace lo que pide la conversación del itinerario y devuelve lo que se dice. */
    /**
     * La tarjeta de lo que el itinerario tiene pendiente, o `null` si nada. Las
     * respuestas van por la misma conversación que la voz: las del tiempo y los
     * gustos, diciendo su frase; empezar, guardar o descartar, contestando
     * directamente.
     */
    private fun itineraryPrompt(c: Phrasebook.Context): PromptUi? {
        fun step(make: () -> ItineraryConversation.Step?): () -> Unit = {
            voiceInput.acknowledge()
            make()?.let { itineraryStep(it, c) }
        }
        // En "Mis itinerarios" el que se ve ya tiene sus botones: empezar, editar,
        // borrar. Y con un recorrido en marcha no queda nada que preguntar.
        if (library.value != null || tour.value != null) return null
        val labels = ItineraryReplies.Labels
        val eyebrow = labels.newItinerary(language)
        val start = PromptOption(labels.start(language), onClick = step { itinerary.answer(ItineraryReply.START) })
        return when (val state = itinerary.state) {
            is ItineraryConversation.State.Asking -> {
                val missing = state.request.missing(profiles.load())
                PromptUi(
                    eyebrow = eyebrow,
                    question = ItineraryReplies.question(missing, language),
                    choices = ItineraryReplies.forMissing(missing, language).map { reply ->
                        PromptOption(reply.label) { voiceInput.inject(reply.says) }
                    },
                    dismiss = PromptOption(labels.cancel(language), onClick = step { itinerary.decline() }),
                )
            }
            is ItineraryConversation.State.Proposed -> PromptUi(
                eyebrow = eyebrow,
                question = labels.ready(language),
                primary = start,
                secondary = PromptOption(labels.save(language), onClick = step { itinerary.answer(ItineraryReply.SAVE) }),
                dismiss = PromptOption(labels.discard(language), onClick = step { itinerary.decline() }),
                atBottom = true,
            )
            is ItineraryConversation.State.Saved -> PromptUi(
                eyebrow = eyebrow,
                question = labels.saved(language),
                primary = start,
                dismiss = PromptOption(labels.later(language), onClick = step { itinerary.decline() }),
                atBottom = true,
            )
            ItineraryConversation.State.Idle -> null
        }
    }

    private fun itineraryStep(step: ItineraryConversation.Step, c: Phrasebook.Context): String {
        // Lo que se ofreció antes ya no está en el aire: el "sí" siguiente es para esto.
        offered = null
        return itineraryStepNow(step, c)
    }

    private fun itineraryStepNow(step: ItineraryConversation.Step, c: Phrasebook.Context): String = when (step) {
        is ItineraryConversation.Step.Ask -> {
            val reply = Phrasebook.askItinerary(c, step.missing)
            narration.say(reply) { voiceInput.listenForAnswer() }
            reply
        }
        is ItineraryConversation.Step.Plan -> {
            val reply = Phrasebook.planningItinerary(c)
            narration.say(reply)
            planItinerary(step.request)
            reply
        }
        is ItineraryConversation.Step.Repropose -> {
            // Un cambio a uno ya guardado se guarda al momento: es ese mismo, y
            // añadir un sitio sin que quedara guardado parecía no haber hecho nada.
            editingId?.let { savedItineraries.save(it, step.proposal.copy(stops = step.proposal.stops.pictured())) }
            // Un cambio a uno de la lista: pasa a su vista para seguir con él.
            library.value = null
            showItinerary(step.proposal)
            // El cambio se ve en el mismo mapa con los marcadores renumerados, sin
            // recorrido: ese se traza cuando se acepta. Se dice solo lo que cambió.
            refreshItineraryMap(step.proposal, route = false)
            val reply = Phrasebook.itineraryChanged(c, step.proposal, step.change)
            narration.say(reply) { voiceInput.listenForAnswer() }
            reply
        }
        is ItineraryConversation.Step.Save -> {
            // Confirmado no es arrancado: se guarda y se pregunta si empezar ya.
            saveCurrent(step.proposal)
            shownPlan.value = step.proposal
            // Aceptado: ahora sí, el recorrido por calles.
            refreshItineraryMap(step.proposal, route = true)
            val reply = Phrasebook.itinerarySaved(c)
            narration.say(reply) { voiceInput.listenForAnswer() }
            reply
        }
        is ItineraryConversation.Step.Start -> {
            library.value = null
            // "Inicia el itinerario" a la propuesta: se guarda también.
            saveCurrent(step.proposal)
            flyover.value = null
            startTour(step.proposal)
            val first = step.proposal.stops.first()
            // El viaje en una frase, y después el navegador: dos voces a la vez
            // no se entienden, así que la ruta se le pasa al terminar de hablar.
            val way = onTheWay(c.here, first, step.proposal.stops)
            val reply = Phrasebook.itineraryStarted(c, step.proposal.stops, step.proposal.minutes, way)
            narration.say(reply)
            navigateTo(first, announce = false, afterSpeech = true)
            reply
        }
        is ItineraryConversation.Step.Shelved -> {
            library.value = null
            saveCurrent(step.proposal)
            flyover.value = null
            shownPlan.value = null
            val reply = Phrasebook.itineraryShelved(c)
            narration.say(reply)
            reply
        }
        ItineraryConversation.Step.Discarded -> {
            library.value = null
            flyover.value = null
            shownPlan.value = null
            val reply = Phrasebook.itineraryDiscarded(c)
            narration.say(reply)
            reply
        }
    }

    /**
     * Con la vista del itinerario delante, la cámara se acerca a lo que se
     * cuenta; cuando la narración acaba —o se corta—, vuelve al itinerario. La
     * introducción y la narración van seguidas con un instante en silencio
     * entre ellas: solo cuenta como final un silencio que dura.
     */
    private fun focusMapOn(place: Place) {
        val onHome = flyover.value == null
        if (!onHome && flyover.value?.intro != false) return
        if (onHome) homeFocus.value = place else flyover.value = flyover.value?.copy(focus = place)
        focusJob?.cancel()
        focusJob = lifecycleScope.launch {
            withTimeoutOrNull(SPEECH_START_MS) { narration.state.first { it !is NarrationController.State.Idle } }
            while (true) {
                narration.state.first { it is NarrationController.State.Idle || it is NarrationController.State.Failed }
                delay(FOCUS_SETTLE_MS)
                val now = narration.state.value
                if (now is NarrationController.State.Idle || now is NarrationController.State.Failed) break
            }
            if (onHome) homeFocus.value = null else flyover.value = flyover.value?.copy(focus = null)
        }
    }

    /**
     * Cerrar la vista del itinerario es dejarlo y volver a "Mis itinerarios",
     * en silencio, para elegir otro; sin ninguno guardado, al inicio. Lo
     * propuesto y sin guardar se descarta. Un recorrido en marcha no se toca.
     */
    private fun closeItineraryView() {
        flyover.value = null
        drafting.value = false
        focusJob?.cancel()
        if (tour.value != null) return
        // De vuelta a la lista, con el que se veía elegido si estaba guardado.
        showLibrary(selectId = editingId)
    }

    // ------------------------------------------------------------------ a mano

    /** Lo que se puede añadir tocándolo en el mapa: lo que hay alrededor de [center]. */
    private suspend fun candidatesAround(center: Coordinates): List<Place> =
        runCatching { catalogue.nearby(center, language = language).places.take(MAX_CANDIDATES) }.getOrDefault(emptyList())

    /** "Quiero armar mi propio itinerario": el mapa de alrededor, vacío, para ir eligiendo. */
    private fun buildItinerary(c: Phrasebook.Context): String {
        planJob?.cancel()
        itinerary.reset()
        editingId = null
        library.value = null
        shownPlan.value = null
        drafting.value = true
        val here = vehicle.state.value.position
        lifecycleScope.launch {
            flyover.value = FlyoverState(
                start = here,
                stops = emptyList(),
                times = emptyList(),
                path = emptyList(),
                legEnds = emptyList(),
                summary = "",
                intro = false,
                candidates = candidatesAround(here),
            )
        }
        val reply = Phrasebook.draftItinerary(c)
        narration.say(reply) { voiceInput.listenForAnswer() }
        return reply
    }

    /**
     * Un sitio elegido —tocado en el mapa o en la lista, o "añade…"—: al
     * itinerario a la vista, al final; sin ninguno, empieza uno con él.
     */
    private fun addToItinerary(place: Place, c: Phrasebook.Context): String {
        itinerary.edited(ItineraryEdit.Add(place, atEnd = true))?.let { step ->
            if (flyover.value == null) {
                (step as? ItineraryConversation.Step.Repropose)?.let { change ->
                    lifecycleScope.launch { flyover.value = flyoverOf(change.proposal, intro = false, route = false) }
                }
            }
            return itineraryStep(step, c)
        }
        // Sin ninguno abierto pero con guardados: se pregunta a cuál. Antes siempre
        // empezaba uno nuevo, y no había forma de añadir a uno que ya existía.
        val saved = savedList()
        if (saved.isNotEmpty()) {
            savedCount.value = saved.size
            addingSaved = saved
            adding.value = place
            val reply = Phrasebook.whichItineraryFor(c, place)
            narration.say(reply) { voiceInput.listenForAnswer() }
            return reply
        }
        return startNewWith(place, c)
    }

    /** El sitio que espera a que se elija a qué itinerario va. */
    private val adding = MutableStateFlow<Place?>(null)
    private var addingSaved: List<SavedItinerary> = emptyList()

    /** A uno de los guardados, al final, y se abre para seguir con él. */
    private fun addToSaved(index: Int, c: Phrasebook.Context): String {
        val place = adding.value ?: return ""
        val item = addingSaved.getOrNull(index) ?: return ""
        adding.value = null
        library.value = null
        drafting.value = false
        editingId = item.id
        offered = null
        itinerary.resumed(item.proposal)
        val step = itinerary.edited(ItineraryEdit.Add(place, atEnd = true)) ?: return ""
        (step as? ItineraryConversation.Step.Repropose)?.let { change ->
            showItinerary(change.proposal)
            lifecycleScope.launch { flyover.value = flyoverOf(change.proposal, intro = false, route = false) }
        }
        return itineraryStep(step, c)
    }

    private fun startNewWith(place: Place, c: Phrasebook.Context): String {
        adding.value = null
        planJob?.cancel()
        editingId = null
        drafting.value = false
        library.value = null
        val proposal = ItineraryDesigner.startedWith(place, vehicle.state.value.position, nowMinute())
        itinerary.proposed(proposal)
        showItinerary(proposal)
        lifecycleScope.launch { flyover.value = flyoverOf(proposal, intro = false, route = false) }
        val reply = Phrasebook.itineraryStartedWith(c, place)
        narration.say(reply) { voiceInput.listenForAnswer() }
        return reply
    }

    // ------------------------------------------------------------------ guardados

    private fun nowMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

    private fun savedList(): List<SavedItinerary> = savedItineraries.all(vehicle.state.value.position, nowMinute())

    private fun refreshSaved() {
        val all = savedList()
        savedCount.value = all.size
        if (library.value != null) library.value = all
    }

    /** Guarda lo confirmado: encima del que se estaba cambiando, o como uno nuevo. */
    private fun saveCurrent(proposal: ItineraryProposal) {
        val id = editingId ?: savedItineraries.newId().also { editingId = it }
        // Con las imágenes encontradas: así el guardado las trae al abrirlo.
        savedItineraries.save(id, proposal.copy(stops = proposal.stops.pictured()))
        refreshSaved()
    }

    /**
     * La ventana de los guardados, en silencio: se ven, y no hace falta leerlos
     * ni quedarse esperando. Se elige tocando o con la palabra de activación.
     */
    private fun openLibrary(c: Phrasebook.Context): String {
        showLibrary(selectId = null)
        return ""
    }

    /**
     * La lista sobre el mapa, con [selectId] —o el primero— elegido y a la vista.
     * También sin ninguno guardado: desde aquí se empieza uno nuevo.
     */
    private fun showLibrary(selectId: String?) {
        val all = savedList()
        all.forEach { picture(it.proposal.stops) }
        savedCount.value = all.size
        planJob?.cancel()
        drafting.value = false
        library.value = all
        val at = all.indexOfFirst { it.id == selectId }.coerceAtLeast(0)
        if (all.isEmpty()) {
            // Sin ninguno: el mapa de alrededor, de fondo.
            itinerary.reset()
            shownPlan.value = null
            editingId = null
            val here = vehicle.state.value.position
            flyover.value = FlyoverState(here, emptyList(), emptyList(), emptyList(), emptyList(), "", intro = false)
        } else {
            previewSaved(at)
        }
    }

    /**
     * Elegir uno de la lista: el mapa vuela a él y queda como el itinerario a la
     * vista, así que "empecemos" o "empieza por el castillo" van con él.
     */
    private fun previewSaved(index: Int) {
        val item = library.value?.getOrNull(index) ?: return
        librarySelected.value = index
        editingId = item.id
        offered = null
        itinerary.resumed(item.proposal)
        shownPlan.value = item.proposal
        memory.listed(item.proposal.stops)
        // Primero en línea recta, al momento; después, con las calles.
        lifecycleScope.launch {
            flyover.value = flyoverOf(item.proposal, intro = false, route = false, around = false)
            val routed = flyoverOf(item.proposal, intro = false, around = false)
            if (library.value != null && librarySelected.value == index) flyover.value = routed
        }
    }

    /** Salir de "Mis itinerarios": al inicio, sin nada a medias. */
    /**
     * Como mucho [max] de [places], repartidos por todo el radio y no los más
     * cercanos: en una ciudad, los cercanos caían todos a dos kilómetros y
     * ampliar el radio parecía no cambiar nada.
     */
    private fun spreadOut(places: List<Place>, max: Int): List<Place> {
        if (places.size <= max) return places
        val step = places.size.toDouble() / max
        return (0 until max).map { places[(it * step).toInt()] }
    }

    private fun boundsAround(center: Coordinates, meters: Double): Bounds {
        val dLat = meters / 111_320.0
        val dLon = meters / (111_320.0 * kotlin.math.cos(Math.toRadians(center.latitude)))
        return Bounds(center.latitude - dLat, center.longitude - dLon, center.latitude + dLat, center.longitude + dLon)
    }

    /** Otro radio de acción: se guarda, y la búsqueda a la vista se rehace con él. */
    /**
     * Las opciones de navegador de los ajustes: el de siempre —Pleos, si lo
     * hay— y los instalados. Sin otro instalado, no hay nada que elegir.
     */
    @Composable
    private fun navigatorOptions(chosen: String?): List<NavigatorOption> {
        val apps = remember { navigators.installed() }
        if (apps.isEmpty()) return emptyList()
        val default = if (pleosNavigation.available) "Pleos" else stringResource(com.secretworld.auto.feature.parked.R.string.navigator_default)
        return listOf(NavigatorOption(null, default, chosen == null)) +
            apps.map { NavigatorOption(it.packageName, it.label, it.packageName == chosen) }
    }

    private fun setNavigator(packageName: String?) {
        navigators.choose(packageName)
        navigatorChoice.value = packageName
        // Con otro navegador delante, la siguiente parada se ofrece en un aviso
        // (ver openExternalNavigation). Se pide aquí, con calma: al empezar el
        // itinerario el navegador se abría encima del diálogo y lo tapaba.
        if (packageName != null && android.os.Build.VERSION.SDK_INT >= 33 &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            askForPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun setRadius(km: Int) {
        settingsPrefs.edit().putInt(RADIUS_KEY, km).apply()
        homeRadiusKm.value = km
        val again = lastSearch
        if (searchQuery.value != null && again != null) findPlaces(again.first, again.second)
    }

    private fun closeLibrary() {
        library.value = null
        flyover.value = null
        if (tour.value != null) return
        itinerary.reset()
        shownPlan.value = null
        editingId = null
    }

    /** Lo elegido de los guardados: empezarlo, verlo en el mapa o borrarlo. */
    private fun libraryChoice(saved: List<SavedItinerary>, choice: ItineraryLibrary.Choice, c: Phrasebook.Context): String {
        val item = saved[choice.index]
        return when (choice.action) {
            ItineraryLibrary.Action.START -> {
                library.value = null
                editingId = item.id
                itineraryStep(ItineraryConversation.Step.Start(item.proposal), c)
            }
            ItineraryLibrary.Action.OPEN -> {
                // Su vista, para cambiarlo: la del itinerario, sin presentación,
                // con los sitios de alrededor para añadir.
                if (librarySelected.value != choice.index || library.value == null) previewSaved(choice.index)
                library.value = null
                showItinerary(item.proposal)
                lifecycleScope.launch { flyover.value = flyoverOf(item.proposal, intro = false) }
                ""
            }
            ItineraryLibrary.Action.DELETE -> {
                savedItineraries.delete(item.id)
                if (editingId == item.id) editingId = null
                showLibrary(selectId = saved.getOrNull(choice.index + 1)?.id ?: saved.getOrNull(choice.index - 1)?.id)
                Phrasebook.itineraryDeleted(c).also { narration.say(it) }
            }
        }
    }

    /** Lo que enseña la ventana de cada guardado. */
    private fun savedUiOf(item: SavedItinerary): SavedItineraryUi {
        val stops = item.proposal.stops.pictured()
        val date = java.time.Instant.ofEpochMilli(item.savedAt).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag(language.code)))
        return SavedItineraryUi(
            id = item.id,
            title = stops.first().name,
            destination = stops.last().name.takeIf { stops.size > 1 },
            count = resources.getQuantityString(R.plurals.itinerary_stops, stops.size, stops.size),
            duration = Phrasebook.spokenDuration(item.proposal.minutes * 60.0, language),
            date = date,
            stops = stops,
        )
    }

    /**
     * Lo que la gramática no entendió con una propuesta delante, se le pregunta
     * al modelo: "venga, en marcha" o "lo hacemos otro rato". Fuera del efecto
     * de la voz, que se cancela en cuanto el micrófono vuelve a escuchar, y el
     * modelo tarda segundos. Si no lo ve claro, la propuesta sigue pendiente y
     * se pide que lo repita. `false` si no hay a quién preguntar.
     */
    private fun askModel(heard: String, pending: ItineraryConversation.State): Boolean {
        // Solo con una propuesta: lo único que puede decidir es guardarla.
        if (pending !is ItineraryConversation.State.Proposed) return false
        // Una palabra suelta no se le pregunta: "para" llegó a leerse como
        // "guárdalo" y, ya guardado, arrancó la ruta.
        if (heard.trim().split(Regex("\\s+")).size < MODEL_MIN_WORDS) return false
        val model: com.secretworld.auto.domain.LanguageModel = llm?.takeIf { it.ready } ?: return false
        itinerary.restore(pending)
        lifecycleScope.launch {
            val heardAs = try {
                // Sin esperar más de la cuenta: ocupado o lento, la propuesta sigue a la vista.
                kotlinx.coroutines.withTimeoutOrNull(MODEL_REPLY_TIMEOUT_MS) {
                    model.complete(ItineraryReplyPrompt.PREFIX, ItineraryReplyPrompt.request(heard))
                }?.let(ItineraryReplyPrompt::parse)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SWItinerary", "el LLM no contestó", e)
                null
            }
            Log.i("SWItinerary", "«$heard» → modelo: $heardAs")
            // El modelo solo puede guardar una propuesta: la vista sigue abierta y
            // no se pierde nada. Empezar —abre el navegador— o dejarlo para luego
            // —cierra la vista— no se deciden con él: a "y entonces le dije que
            // tal" contestó "later" y el itinerario se fue de la pantalla.
            val reply = heardAs.takeIf { it == ItineraryReply.SAVE && pending is ItineraryConversation.State.Proposed }
            // Mientras pensaba pudo pasar a otra cosa.
            if (itinerary.state != pending) return@launch
            val c = Phrasebook.Context(vehicle.state.value.position, memory.listed, memory, language)
            val said = reply?.let { itinerary.answer(it) }?.let { itineraryStep(it, c) }
                // Sin abrir otra vez el micrófono: si era ruido, volvería a oírlo.
                ?: notCaught(language).also { narration.say(it) }
            memory.remember(heard, said)
        }
        return true
    }

    /**
     * Busca candidatos —alrededor del coche o en la zona pedida— y propone. La
     * propuesta se dice con pregunta al final, y se queda esperando el sí.
     */
    private fun planItinerary(request: ItineraryRequest) {
        planJob?.cancel()
        // Uno nuevo: al confirmarlo se guarda aparte, no encima del que se viera antes.
        editingId = null
        planJob = lifecycleScope.launch {
            val here = vehicle.state.value.position
            val c = Phrasebook.Context(here, memory.listed, memory, language)
            val area = request.area?.let { name ->
                areas.locate(name, here, language) ?: run {
                    itinerary.reset()
                    narration.say(Phrasebook.itineraryAreaNotFound(c, name.replaceFirstChar { it.uppercase() })) { voiceInput.listenForAnswer() }
                    return@launch
                }
            }
            val from = area?.position ?: here
            val candidates = catalogue.nearby(from, language = language).places
            val now = java.time.LocalTime.now()
            val proposal = ItineraryDesigner.plan(from, candidates, request, profiles.load(), now.hour * 60 + now.minute)
            Log.i("SWItinerary", "${request} → ${proposal.stops.size} paradas, ${proposal.minutes} min, comida tras ${proposal.mealAfter}")
            if (proposal.stops.isEmpty()) {
                itinerary.reset()
                narration.say(Phrasebook.noItinerary(c)) { voiceInput.listenForAnswer() }
                return@launch
            }
            itinerary.proposed(proposal)
            // La presentación primero —con la ruta por calles, tramo a tramo— y la
            // propuesta hablada a la vez: se oye mientras la cámara vuela.
            // Al conducir, sin el vuelo: la ruta directamente (normas de distracción).
            flyover.value = flyoverOf(proposal, intro = vehicle.state.value.parked)
            showItinerary(proposal)
            val reply = Phrasebook.proposeItinerary(c, proposal)
            Log.i("SWItinerary", "propone: «$reply»")
            lateReply.value = reply
            narration.say(reply) { voiceInput.listenForAnswer() }
        }
    }

    /**
     * Lo que necesita la presentación: la ruta por calles de parada en parada. Si
     * un tramo no se puede calcular —sin red—, ese tramo va en línea recta.
     */
    private suspend fun flyoverOf(proposal: ItineraryProposal, intro: Boolean = true, route: Boolean = true, around: Boolean = true): FlyoverState {
        // Desde la primera parada, no desde donde esté el coche: el itinerario es
        // el recorrido entre las paradas; llegar a la primera es cosa del navegador.
        val legs = if (!route) emptyList() else coroutineScope {
            proposal.stops.mapIndexed { index, stop ->
                if (index == 0) {
                    async { listOf(stop.position) }
                } else {
                    val origin = proposal.stops[index - 1].position
                    async { router.route(origin, stop)?.points?.takeIf { it.size >= 2 } ?: listOf(origin, stop.position) }
                }
            }.awaitAll()
        }
        val path = ArrayList<Coordinates>()
        val ends = ArrayList<Int>()
        legs.forEach { leg ->
            path += if (path.isEmpty()) leg else leg.drop(1)
            ends += path.size
        }
        val ui = tourUiOf(proposal, null)
        return FlyoverState(
            start = proposal.stops.first().position,
            stops = proposal.stops,
            times = ui.stops.map { stop -> listOf("${stop.time} – ${stop.until}", stop.stay).filter { it.isNotBlank() && it != " – " }.joinToString(" · ") },
            path = path,
            legEnds = ends,
            summary = ui.summary,
            intro = intro,
            candidates = if (intro || !around) emptyList() else candidatesAround(proposal.stops.first().position),
        )
    }

    /**
     * Tras un cambio, la misma vista sin repetir la presentación: con [route],
     * el recorrido rehecho; sin él, solo las paradas, a falta de aceptarlo.
     */
    private fun refreshItineraryMap(proposal: ItineraryProposal, route: Boolean) {
        if (flyover.value == null) return
        lifecycleScope.launch { flyover.value = flyoverOf(proposal, intro = false, route = route) }
    }

    /** La propuesta en la lista del panel y en el mapa, para verla con el coche detenido. */
    private fun showItinerary(proposal: ItineraryProposal) {
        clearSearch()
        shownPlan.value = proposal
        memory.listed(proposal.stops)
    }

    private fun clock(minute: Int) = "%d:%02d".format((minute / 60) % 24, minute % 60)

    private fun settingsLabel(language: VoiceLanguage): String =
        language.say(en = "Settings", es = "Ajustes", it = "Impostazioni")

    private fun myItineraries(language: VoiceLanguage): String =
        language.say(en = "My itineraries", es = "Mis itinerarios", it = "I miei itinerari")

    /** Lo que se le puede pedir, para tocarlo en la pantalla. */
    private fun suggestionsFor(language: VoiceLanguage): List<String> = language.say(
        en = listOf("Plan me an itinerary", "What's nearby?", "Where can I eat?"),
        es = listOf("Ármame un itinerario", "¿Qué hay cerca?", "¿Dónde puedo comer?"),
        it = listOf("Organizzami un itinerario", "Cosa c'è qui vicino?", "Dove posso mangiare?"),
    )

    /** El itinerario como lo enseña la pantalla: cada parada con su hora. */
    private fun tourUiOf(plan: ItineraryProposal, current: Tour?) = TourUi(
        stops = plan.stops.mapIndexed { index, place ->
            val arrival = plan.arrivals.getOrNull(index)
            val stay = plan.stays.getOrNull(index)
            TourStopUi(
                place = place.pictured(),
                time = arrival?.let(::clock).orEmpty(),
                lunchAfter = plan.mealAfter == index && index < plan.stops.lastIndex,
                until = if (arrival != null && stay != null) clock(arrival + stay) else "",
                stay = stay?.let { Phrasebook.spokenDuration(it * 60.0, language) }.orEmpty(),
            )
        },
        proposed = current == null,
        saved = current == null && itinerary.state is ItineraryConversation.State.Saved,
        current = current?.index ?: -1,
        summary = getString(R.string.itinerary_summary, plan.stops.size, Phrasebook.spokenDuration(plan.minutes * 60.0, language)),
        title = resources.getQuantityString(R.plurals.itinerary_stops, plan.stops.size, plan.stops.size),
        duration = Phrasebook.spokenDuration(plan.minutes * 60.0, language),
    )

    private fun startTour(proposal: ItineraryProposal) {
        // Lo dicho al pedir se aprende: la próxima vez no hace falta repetirlo.
        profiles.update { it.learn(proposal.request) }
        tour.value = Tour(proposal.stops)
        tourStartedAt = android.os.SystemClock.elapsedRealtime()
        tourVisited.clear()
        tourHeard.clear()
        // Con el navegador delante, la posición sigue llegando: si no, la llegada no se veía.
        TripService.start(this)
        shownPlan.value = proposal
        saveTourZones(proposal.stops)
        tourMealAfter = proposal.mealAfter
        arrivedAt = null
        storyOffered = null
        lunchOffered = false
    }

    private fun endTour() {
        moveOnJob?.cancel()
        moveOnOffered = false
        tour.value = null
        TripService.stop(this)
        shownPlan.value = null
        leavePip()
        tourMealAfter = null
        arrivedAt = null
        storyOffered = null
        lunchOffered = false
        clearSearch()
    }

    /**
     * A la siguiente parada. Si tocaba comer tras esta, antes se ofrece buscar
     * dónde, y se sigue con el sí o el no.
     */
    private fun advanceTour(c: Phrasebook.Context): String {
        val current = tour.value ?: return Phrasebook.noMoreStops(c).also { narration.say(it) }
        storyOffered = null
        moveOnOffered = false
        moveOnJob?.cancel()
        if (tourMealAfter == current.index) {
            tourMealAfter = null
            lunchOffered = true
            val reply = Phrasebook.lunchTime(c)
            narration.say(reply) { voiceInput.listenForAnswer() }
            return reply
        }
        val next = current.advanced()
        if (next == null) {
            val floating = isInPictureInPictureMode
            val minutes = ((android.os.SystemClock.elapsedRealtime() - tourStartedAt) / 60_000).toInt()
            val summary = Phrasebook.itineraryFinished(c, tourVisited.size, tourHeard.size, minutes)
            endTour()
            endNavigation()
            val reply = withNavigatorHint(summary, c, floating)
            narration.say(reply)
            return reply
        }
        tour.value = next
        arrivedAt = null
        // Como al empezar: primero qué viene y qué hay de camino, luego la ruta.
        val way = onTheWay(vehicle.state.value.position, next.current, next.stops)
        val reply = Phrasebook.nextStop(c, next.current, next.isLast, way)
        narration.say(reply)
        navigateTo(next.current, announce = false, afterSpeech = true)
        return reply
    }

    /**
     * Llegar a la parada en curso: se apunta como visitada y se **ofrece** su
     * historia (SPEC §2.4). Sin historia que contar, se sigue.
     */
    private fun checkTourArrival(around: List<Place>) {
        val stop = tour.value?.current ?: return
        if (vehicle.state.value.position.distanceTo(stop.position) > ARRIVAL_METERS) return
        arriveAtStop(around)
    }

    /**
     * Se ha llegado a la parada en curso: lo dice el GPS (a [ARRIVAL_METERS]) o
     * el navegador del coche. Lo que llegue primero; el otro ya no repite.
     */
    private fun arriveAtStop(around: List<Place>) {
        val current = tour.value ?: return
        val stop = current.current
        if (arrivedAt == stop.id) return
        val here = vehicle.state.value.position
        arrivedAt = stop.id
        Log.i("SWItinerary", "llegada a ${stop.name} (parada ${current.index + 1} de ${current.stops.size})")
        tourVisited += stop.id
        profiles.update { it.visited(listOf(stop)) }
        val c = Phrasebook.Context(here, around, memory, language)
        if (catalogue.textFor(stop, language).isNullOrBlank()) {
            advanceTour(c)
            return
        }
        storyOffered = stop
        memory.focusOn(stop)
        val stay = shownPlan.value?.let { plan -> plan.stays.getOrNull(plan.stops.indexOfFirst { it.id == stop.id }) }
        narration.say(Phrasebook.arrivedAtStop(c, stop, stay)) { voiceInput.listenForAnswer() }
        scheduleMoveOn(current, stay)
    }

    /**
     * Al pasar por delante de algo con historia, un aviso corto —de qué lado,
     * qué es y una frase— y la pregunta. La historia entera solo con un sí.
     *
     * Nunca encima de otra cosa: ni hablando, ni con una pregunta pendiente, ni
     * más de uno cada [PASSING_GAP_MS]. Los sitios se piden aquí y no a la
     * pantalla: con el navegador delante la app no se dibuja.
     */
    private fun checkPassingBy(state: com.secretworld.auto.domain.VehicleState) {
        if (!::catalogue.isInitialized || !::narration.isInitialized) return
        val key = "%.2f,%.2f".format(java.util.Locale.ROOT, state.position.latitude, state.position.longitude)
        if (key != passingPlacesKey && passingFetch?.isActive != true) {
            passingPlacesKey = key
            passingFetch = lifecycleScope.launch {
                passingPlaces = catalogue.nearby(state.position, language = language).places.filterNot(PlaceKinds::isCityGuide)
            }
        }
        if (!passingCuesOn.value) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPassingAt < PASSING_GAP_MS) return
        if (narration.silent.value || narration.state.value !is NarrationController.State.Idle) return
        if (storyOffered != null || moveOnOffered || lunchOffered || offered != null || translationOffered != null) return
        // La parada del itinerario ya se ofrece al llegar.
        val stop = tour.value?.current?.id
        val cue = passingBy.next(state, passingPlaces.filter { it.id != stop }, passingCued) ?: return
        passingCued += cue.place.id
        val text = catalogue.textFor(cue.place, language)
        if (text.isNullOrBlank()) return
        lastPassingAt = now
        passingOffered = cue.place
        memory.focusOn(cue.place)
        val c = Phrasebook.Context(state.position, memory.listed, memory, language)
        // La frase del aviso, solo en el idioma de la conversación: un texto que
        // solo existe en otra Wikipedia se quedaría a medias entre dos idiomas.
        // Si el conductor pide más, la historia sí se traduce.
        val sameLanguage = cue.place.contentLanguage == null || cue.place.contentLanguage == language
        val teaser = if (sameLanguage) com.secretworld.auto.domain.PassingBy.teaser(text) else null
        val reply = Phrasebook.passingBy(c, cue.place, cue.side, teaser)
        Log.i("SWPassing", "${cue.side} ${cue.place.name}, a ${cue.secondsToPass.toInt()} s: $reply")
        narration.say(reply) { voiceInput.listenForAnswer() }
    }

    /**
     * Cuando se cumple el tiempo previsto en la parada, se **propone** seguir y
     * se espera el sí. Si el conductor ya pasó a la siguiente, no se dice nada.
     */
    private fun scheduleMoveOn(at: Tour, stayMinutes: Int?) {
        moveOnJob?.cancel()
        val minutes = stayMinutes ?: return
        moveOnJob = lifecycleScope.launch {
            delay(minutes * 60_000L)
            val now = tour.value ?: return@launch
            if (now.index != at.index) return@launch
            moveOnOffered = true
            storyOffered = null
            val c = Phrasebook.Context(vehicle.state.value.position, memory.listed, memory, language)
            val reply = Phrasebook.timeToMoveOn(c, now.current, now.next)
            lateReply.value = reply
            narration.say(reply) { voiceInput.listenForAnswer() }
        }
    }

    /**
     * Entrega el destino al navegador que tenga el usuario: Google Maps o Waze
     * (SPEC §2.4, RF-8.11). En pantalla dividida se abre en la otra mitad; a
     * pantalla completa queda delante, y Secret World sigue al volver.
     */
    private fun hasExternalNavigation(): Boolean =
        usesPleosNavigation || navigatorChoice.value != null ||
            listOf(GOOGLE_MAPS, WAZE).any { packageManager.getLaunchIntentForPackage(it) != null }

    private fun openExternalNavigation(place: Place): Boolean {
        val (lat, lon) = place.position.latitude to place.position.longitude
        // El elegido en los ajustes, y si no, Google Maps o Waze.
        val chosen = navigatorChoice.value?.let { navigators.intentFor(it, place, vehicle.state.value.position) }
        val candidates = listOfNotNull(
            chosen,
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=$lat,$lon&mode=d"))
                .setPackage(GOOGLE_MAPS),
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://waze.com/ul?ll=$lat,$lon&navigate=yes"))
                .setPackage(WAZE),
        )
        val intent = candidates.firstOrNull { it.resolveActivity(packageManager) != null } ?: return false
        Log.i("SWNav", "al navegador ${intent.`package`}: ${intent.data}")
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        // Detrás del navegador —se pasó a la siguiente parada al llegar—, Android
        // no deja abrir otra app: lo bloquea sin error. Se avisa, y al tocar el
        // aviso se abre el navegador con la ruta nueva.
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            TripService.offerRoute(this, place.name, intent)
            externalRouteOpen = true
            return true
        }
        // En la otra mitad de la pantalla, no encima de nosotros.
        if (isInMultiWindowMode) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return runCatching { startActivity(intent) }.isSuccess.also { if (it) externalRouteOpen = true }
    }

    /** Narra un lugar y lo deja en foco: a partir de aquí, "eso" es esto. */
    private fun play(place: Place) {
        memory.focusOn(place)
        // Sin voz, "escuchar" es leer: se abre su ficha, con el texto.
        if (narration.silent.value) {
            openDetail(place)
            return
        }
        if (catalogue.textFor(place, language).isNullOrBlank()) {
            // Un lugar real sin ficha: se sabe dónde está, no su historia. Decirlo
            // es mejor que un "no hay texto" en la pantalla.
            val c = Phrasebook.Context(vehicle.state.value.position, memory.listed, memory, language)
            narration.say(Phrasebook.noStory(c, place))
            return
        }
        val c = Phrasebook.Context(vehicle.state.value.position, memory.listed, memory, language)
        if (untranslatable(place)) {
            narration.say(Phrasebook.noStoryInLanguage(c, place))
            return
        }
        // Si al intentarlo resulta que no hay voz, su ficha, con el texto.
        if (narration.speaksLive) {
            lifecycleScope.launch {
                kotlinx.coroutines.withTimeoutOrNull(SILENCE_CHECK_MS) { narration.silent.first { it } }?.let { openDetail(place) }
            }
        }
        // Tocar "Escuchar" ya es pedirlo: no se pregunta, pero se avisa de la espera.
        if (narration.needsTranslation(place)) {
            narration.say(Phrasebook.translating(c, place)) { hear(place) }
            return
        }
        hear(place)
    }

    /**
     * Busca sitios alrededor, los enumera con minutos en coche y los deja en la
     * memoria y en el mapa: "el segundo" o "llévame al primero" funcionan después.
     */
    /**
     * Busca sitios de un tipo y los deja **en la lista del panel**, no solo en
     * el mapa: si se pidieron restaurantes, lo que se ve son restaurantes. La
     * voz dice los tres primeros; la lista enseña hasta ocho.
     */
    private fun findPlaces(query: String, category: String?, announce: Boolean = false, area: String? = null) {
        // Una búsqueda nueva manda sobre la anterior: si aquella tardaba —la
        // lista de barrios, la red—, su respuesta llegaría después y se
        // mezclaría con lo que se está pidiendo ahora.
        searchJob?.cancel()
        searching.value = true
        searchJob = lifecycleScope.launch {
            val here = vehicle.state.value.position
            val c = Phrasebook.Context(here, memory.listed, memory, language)
            if (announce) narration.say(Phrasebook.searching(c, query))
            // En otra zona —"en el barrio Las Gaviotas", "en el centro"—: primero
            // dónde está, y se busca alrededor de ella en vez del coche.
            val where = area?.let { areas.locate(it, here, language) }
            if (area != null && where == null) {
                val name = if (area == VoiceGrammar.CITY_CENTRE) Phrasebook.cityCentre(c) else area.replaceFirstChar { it.uppercase() }
                searching.value = false
                narration.say(Phrasebook.areaNotFound(c, name))
                return@launch
            }
            // Un rastreo, como un radar: empieza cerca —lo que cada cosa suele tener
            // a mano: un restaurante, a un kilómetro; una gasolinera, a dos— y
            // duplica el radio hasta encontrar bastante. No depende del radio de
            // Ajustes, que es para "Qué ver". En una zona dicha, el rastreo sale de
            // ella y no del coche: si en ese barrio no hay, se busca a su alrededor.
            val center = where?.position ?: here
            val natural = naturalSearchOf(category)
            lastSearch = (query to category).takeIf { where == null }
            var radiusM = where?.bounds?.let { maxOf(it.sizeMeters / 2, natural.startM) } ?: natural.startM
            var results: List<Place>
            while (true) {
                searchScan.value = SearchScan(center, radiusM)
                results = scanOnce(query, category, center, radiusM, natural.max)
                if (results.size >= natural.enough || radiusM >= SCAN_MAX_M) break
                radiusM = (radiusM * 2).coerceAtMost(SCAN_MAX_M)
            }
            // En la lista, por cercanía a donde se busca; la distancia que se enseña es al coche.
            results = results.sortedBy { center.distanceTo(it.position) }.take(natural.max)
            Log.i("SWSearch", "«$query» [$category]${where?.let { " en ${it.name}" }.orEmpty()}: ${results.size} resultados · ${results.take(LOGGED_NAMES).joinToString { it.name }}")
            // El rastreo acaba con los resultados, no cuando se terminan de decir.
            searching.value = false
            searchResults.value = results
            searchQuery.value = listOfNotNull(query, where?.name).joinToString(" · ")
            if (results.isEmpty()) {
                narration.say(Phrasebook.nothingFound(c, query, where?.name)) { voiceInput.listenForAnswer() }
                return@launch
            }
            memory.listed(results)
            val reply = Phrasebook.found(c, query, results.take(SEARCH_SPOKEN), area = where?.name, total = results.size)
            memory.remember(query, reply)
            narration.say(reply) { voiceInput.listenForAnswer() }
        }.also { job ->
            // Si se cancela o falla. Solo la última: la que se canceló al empezar
            // otra no apaga el rastreo de esta.
            job.invokeOnCompletion { if (searchJob === job) searching.value = false }
        }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    /** Si hay un rastreo en marcha: el mapa lanza ondas y la lista espera. */
    private val searching = MutableStateFlow(false)

    /** Dónde y hasta dónde está buscando el rastreo: el mapa lo enseña como el anillo. */
    data class SearchScan(val center: Coordinates, val radiusM: Double)

    private val searchScan = MutableStateFlow<SearchScan?>(null)

    /**
     * Por dónde empieza el rastreo de cada cosa, cuántas bastan para no seguir y
     * cuántas se enseñan como mucho: de lo que abunda, más; de lo que no, menos.
     */
    private data class NaturalSearch(val startM: Double, val enough: Int, val max: Int)

    private fun naturalSearchOf(category: String?): NaturalSearch = when (category) {
        "restaurant" -> NaturalSearch(1_000.0, enough = 12, max = 60)
        "gas_station" -> NaturalSearch(2_000.0, enough = 5, max = 20)
        "parking_lot" -> NaturalSearch(1_000.0, enough = 6, max = 30)
        "hotel" -> NaturalSearch(2_000.0, enough = 8, max = 40)
        "pharmacy" -> NaturalSearch(1_000.0, enough = 5, max = 20)
        "atm" -> NaturalSearch(1_000.0, enough = 5, max = 20)
        else -> NaturalSearch(1_500.0, enough = 6, max = 40)
    }

    /** Una vuelta del rastreo: lo de [category] a menos de [radiusM] de [center]. */
    private suspend fun scanOnce(query: String, category: String?, center: Coordinates, radiusM: Double, max: Int): List<Place> {
        val wide = search.search(query, center, limit = maxOf(max, SEARCH_SHOWN * 3), category = category, within = boundsAround(center, radiusM))
        // Un radio grande se busca por partes, y cada una trae lo más cercano a su
        // propio centro: lo de al lado del centro se quedaba fuera. Lo cercano, aparte.
        val near = if (radiusM > NEAR_SEARCH_M) {
            search.search(query, center, limit = SEARCH_SHOWN * 3, category = category, within = boundsAround(center, NEAR_SEARCH_M))
        } else {
            emptyList()
        }
        return (near + wide).distinctBy { it.id }
            .filter { center.distanceTo(it.position) <= radiusM }
            .let { mixed ->
                // Donde el buscador mezcla lo que no es —tiendas de dentro de un
                // centro comercial marcadas como centro comercial—, solo lo que lo
                // dice en el nombre, más lo que OpenStreetMap sabe que es.
                val strict = VoiceGrammar.strictness(category) ?: return@let mixed
                val tagged = coroutineScope {
                    strict.osmQueries.map { q -> async { areas.findTagged(strict.osmTag, q, center, boundsAround(center, radiusM), language) } }.awaitAll().flatten()
                }
                (mixed.filter { VoiceGrammar.nameSays(it.name, strict) } + tagged)
                    .distinctBy { it.name.lowercase().trim() }
                    .filter { center.distanceTo(it.position) <= radiusM }
            }
            .also { Log.i("SWSearch", "rastreo «$query» a ${radiusM.toInt()} m: ${it.size}") }
    }

    /**
     * Lleva a un sitio dicho por su nombre o su dirección. Si el buscador
     * devuelve primero uno que se llama como lo pedido, ruta directa; si no,
     * las opciones en la lista, para elegir de viva voz o tocando.
     */
    private fun navigateToNamed(name: String, area: String?) {
        searchJob?.cancel()
        searchJob = lifecycleScope.launch {
            val here = vehicle.state.value.position
            val c = Phrasebook.Context(here, memory.listed, memory, language)
            val where = area?.let { areas.locate(it, here, language) }
            // Dos buscadores de OpenStreetMap a la vez: Nominatim y Photon
            // encuentran cosas distintas. Se elige el que mejor se llama como lo pedido.
            val center = where?.position ?: here
            val (fromMap, fromOsm) = coroutineScope {
                val map = async { search.findByName(name, center, where?.bounds) }
                val osm = async { areas.find(name, center, where?.bounds, language) }
                map.await() to osm.await()
            }
            val found = (fromMap + fromOsm).distinctBy { "${it.name.lowercase()}@${"%.3f".format(java.util.Locale.ROOT, it.position.latitude)}" }
            val best = NameMatcher.best(name, found)
            Log.i("SWSearch", "destino «$name»${where?.let { " en ${it.name}" }.orEmpty()}: elegido ${best?.name} de ${found.joinToString { it.name }}")
            when {
                found.isEmpty() -> narration.say(Phrasebook.namedNotFound(c, name.replaceFirstChar { it.uppercase() }))
                // Solo si se llama como lo pedido: con un único resultado que no
                // coincide también se pregunta, no se da por hecho.
                best != null -> {
                    val target = best
                    clearSearch()
                    navigateTo(target)
                }
                else -> {
                    searchResults.value = found
                    // El título dice que son parecidos, no lo pedido.
                    searchQuery.value = getString(R.string.search_similar, name.replaceFirstChar { it.uppercase() }) + SIMILAR_MARK
                    memory.listed(found)
                    // Ninguno se llama como lo pedido: se dice que no está, y se
                    // ofrecen los parecidos. Enumerarlos sin más parecía que sí.
                    val reply = Phrasebook.closestTo(c, name, found.take(SEARCH_SPOKEN))
                    memory.remember(name, reply)
                    narration.say(reply) { voiceInput.listenForAnswer() }
                }
            }
        }
    }

    /** Vuelve a la lista de siempre. */
    private fun clearSearch() {
        // Lo que se estaba buscando ya no se quiere: que no llegue después.
        searchJob?.cancel()
        searchResults.value = emptyList()
        searchQuery.value = null
        searchScan.value = null
    }

    // ------------------------------------------------------------------ navegación

    /**
     * Traza la ruta hasta [place] y la deja activa: el mapa la dibuja, la guía la
     * sigue y las maniobras se anuncian. Es lo que en el vehículo hará NaviHelper
     * cuando Pleos lo publique; hasta entonces, OSRM (docs/MAP-OPTIONS.md).
     */
    /**
     * Lleva a un sitio. **La navegación no es nuestra**: el destino se le pasa al
     * navegador del usuario. La propia —con OpenStreetMap— queda
     * solo para cuando no hay ninguno instalado.
     */
    /**
     * Lo que hay de camino hasta [to] y tiene historia: los sitios de alrededor,
     * sin las paradas del itinerario.
     */
    private fun onTheWay(from: Coordinates, to: Place, stops: List<Place>): List<Place> {
        if (!::catalogue.isInitialized) return emptyList()
        val candidates = (passingPlaces + memory.listed).distinctBy { it.id }
            .filterNot(PlaceKinds::isCityGuide)
            .filter { !catalogue.textFor(it, language).isNullOrBlank() }
        return com.secretworld.auto.domain.OnTheWay.between(from, to.position, candidates, exclude = stops.map { it.id }.toSet())
            .also { if (it.isNotEmpty()) Log.i("SWItinerary", "de camino a ${to.name}: ${it.joinToString { p -> p.name }}") }
    }

    /** Narrar una historia entera. En un itinerario, se cuenta para el cierre. */
    private fun hear(place: Place) {
        if (tour.value != null) tourHeard += place.id
        narration.listen(place)
    }

    /**
     * [afterSpeech]: lo que se acaba de decir termina antes de pasarle la ruta
     * al navegador, que habla al recibirla. Con tiempo máximo: si la voz falla,
     * la ruta sale igual.
     */
    private fun navigateTo(place: Place, announce: Boolean = true, afterSpeech: Boolean = false) {
        memory.focusOn(place)
        lifecycleScope.launch {
            if (afterSpeech) {
                withTimeoutOrNull(SPEECH_START_MS) { narration.state.first { it !is NarrationController.State.Idle } }
                withTimeoutOrNull(TOUR_SPEECH_WAIT_MS) { narration.state.first { it is NarrationController.State.Idle } }
            }
            val here = vehicle.state.value.position
            val c = Phrasebook.Context(here, memory.listed, memory, language)
            // Con navegador, nada que decir: su voz anuncia la ruta, y la nuestra
            // la pisaba al pasar a la ventana flotante.
            if (announce && !hasExternalNavigation()) narration.say(Phrasebook.routingTo(c, place))
            // En Pleos, la ruta se le pide a su navegador y se le pone delante:
            // el escritorio lo lleva al hueco grande y a nosotros al pequeño, al
            // lado, sin ventana flotante.
            if (usesPleosNavigation) {
                externalRouteOpen = true
                pleosTarget = place
                endNavigation()
                // La repetición del primer pedido puede tardar: no se espera aquí.
                launch { if (!pleosNavigation.open(place)) externalRouteOpen = false }
                return@launch
            }
            if (hasExternalNavigation()) {
                // A pantalla completa, primero a la ventana flotante: así se sigue
                // oyendo y hablando con el navegador delante.
                if (!isInMultiWindowMode && enterPip() && openExternalNavigation(place)) {
                    endNavigation()
                    return@launch
                }
                // Sin ventana flotante, primero termina de hablar: el navegador nos
                // deja detrás, y al irnos la voz se corta a media frase.
                // Lo que se acaba de pedir decir puede no haber empezado aún.
                withTimeoutOrNull(SPEECH_START_MS) { narration.state.first { it !is NarrationController.State.Idle } }
                withTimeoutOrNull(SPEECH_WAIT_MS) { narration.state.first { it is NarrationController.State.Idle } }
                if (openExternalNavigation(place)) {
                    endNavigation()
                    return@launch
                }
            }
            val found = router.route(here, place)
            if (found == null) {
                narration.say(Phrasebook.noRoute(c, place))
                return@launch
            }
            startNavigation(found)
        }
    }

    private fun startNavigation(route: Route) {
        guide = NavigationGuide(route)
        activeRoute.value = route
        Log.i("SWNav", "ruta a ${route.destination.name}: %.0f m, %.0f s, ${route.steps.size} maniobras".format(route.distanceMeters, route.durationSeconds))
    }

    private fun endNavigation() {
        activeRoute.value = null
        guide = null
    }

    /** Fuera de la ruta y en marcha: se recalcula, en silencio, como mucho cada quince segundos. */
    private fun reroute(current: Route, here: Coordinates) {
        val now = System.currentTimeMillis()
        if (now - lastReroute < REROUTE_EVERY_MS) return
        lastReroute = now
        lifecycleScope.launch {
            val found = router.route(here, current.destination) ?: return@launch
            startNavigation(found)
        }
    }

    /** Pasa del simulador a la posición real del dispositivo. */
    private fun useDeviceLocation() {
        val real = device ?: DeviceVehicleSource(this, ROME).also { device = it }
        if (CarVehicleSource.available(this)) {
            val inCar = car ?: CarVehicleSource(this, real, lifecycleScope).also { car = it }
            inCar.start()
            source.value = inCar
        } else {
            real.start()
            source.value = real
        }
    }

    /**
     * Elige cómo se oye y cómo se entiende, según lo que haya instalado.
     *
     * Con los modelos de escucha en el dispositivo, el micrófono es
     * [OnDeviceVoiceInput]: palabra de activación de verdad, sin red. Sin ellos,
     * el reconocedor del sistema reabierto en cada frase, que es lo que había.
     * Con el LLM instalado, lo que la gramática no entiende pasa por él; sin él,
     * la gramática sola. Nada de esto se decide en la tienda: se decide con lo
     * que [ModelStore] encuentra (SPEC RF-1.8.7–1.8.9).
     */
    private fun setUpVoice() {
        if (BuildConfig.PLEOS_SERVICES) return setUpPleosVoice()
        val models = ModelStore(this)
        val local = OnDeviceVoiceInput(this, models, language)

        // Lo que trae el APK cuenta como instalado: se instala justo abajo, antes
        // de cargarlo. Es lo que hace que la demo funcione sin adb ni CDN.
        // Interrumpir hablando: lo decide el sabor, y para medir se puede
        // forzar al abrir la app —adb shell am start ... --ez bargein true
        // --es mic communication— sin recompilar.
        local.bargeIn = intent.getBooleanExtra("bargein", resources.getBoolean(R.bool.barge_in))
        if (intent.getStringExtra("mic") == "communication") {
            local.source = android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION
        }
        // Sin los modelos propios, sin escucha: el reconocedor del sistema había
        // que reabrirlo en cada frase, fallaba y le quitaba el audio a la narración.
        voiceInput = if (local.available || local.bundled) local.also { onDevice = it } else NoVoiceInput(language)
        handsFree = HandsFree(voiceInput, lifecycleScope, appSpeaking)
        // Sin IA, para medir cuánto pesa al arrancar sin recompilar:
        // adb shell am start ... --ez llm false
        llm = if (intent.getBooleanExtra("llm", true)) chooseModel(models) else null
        resolver = resolverFor(llm)
        Log.i(
            "SWVoice",
            "micrófono: ${if (onDevice != null) "en el dispositivo" else "sistema"} · " +
                "LLM: ${llm?.name ?: "no instalado"}",
        )
        // Gemma 4 se baja desde Ajustes: al terminar, entra sin reabrir nada.
        lifecycleScope.launch {
            Gemma4Download.state(this@MainActivity).collect { state ->
                if (state == Gemma4Download.State.Installed && understandingOn.value && llm !is RemoteLanguageModel &&
                    intent.getBooleanExtra("llm", true)
                ) {
                    attachGemma4()
                }
            }
        }

        lifecycleScope.launch {
            installBundledModels(models)
            onDevice?.load()?.onFailure { Log.e("SWVoice", "modelos de escucha", it) }
            voiceReady.value = true
            // El LLM, después de la escucha **y de la voz**: es lo más pesado y lo
            // menos urgente, y hasta que esté la gramática sigue atendiendo.
            // Medido en un Snapdragon 685: cargándolo a la vez, la voz tardaba
            // 57 s en estar lista; sin él, 6,5.
            val model = llm
            if (model != null) {
                kotlinx.coroutines.withTimeoutOrNull(VOICE_FIRST_MS) { narration.warm.first { it } }
                lastVoiceActivity = SystemClock.elapsedRealtime()
                loadModel(model)
            }
        }
    }

    /**
     * Qué modelo entiende lo que la gramática no. Gemma 4 si se bajó y está
     * encendido: entiende negaciones y cambios de idea que Gemma 3 no. Si no,
     * Gemma 3, si esta versión lo trae dentro.
     */
    private fun chooseModel(models: ModelStore): OnDeviceLanguageModel? {
        if (understandingOn.value && models.isAvailable(ModelCatalog.LLM_GEMMA4)) return SharedRemoteLanguageModel.get(this)
        val gemma3 = SharedLanguageModel.get(this)
        return gemma3.takeIf { it.available || it.bundled }
    }

    /**
     * La gramática primero; el modelo, para lo que ella no entiende o puede
     * entender mal. De Gemma 4 solo cuenta la herramienta: lo que se dice sale
     * del [Phrasebook], porque a veces contesta en inglés a una frase en italiano.
     */
    private fun resolverFor(model: OnDeviceLanguageModel?): IntentResolver {
        val gemma4 = model is RemoteLanguageModel
        return LayeredIntentResolver(
            grammar = grammar,
            fallback = model?.let {
                LlmIntentResolver(it, position = { vehicle.state.value.position }, language = language, speaks = !gemma4) { failure ->
                    Log.e("SWVoice", "el LLM no contestó", failure)
                }
            },
            timeoutMs = if (gemma4) GEMMA4_TIMEOUT_MS else LayeredIntentResolver.DEFAULT_TIMEOUT_MS,
        )
    }

    /**
     * Carga el modelo y, en un rato quieto, le deja el prefijo procesado.
     * Prepararlo ocupa todos los núcleos —en un Snapdragon 685, más de un
     * minuto— y la escucha y la voz se arrastran mientras tanto: lo esencial lo
     * resuelve la gramática, y el modelo es solo para lo que ella no entiende.
     */
    private suspend fun loadModel(model: OnDeviceLanguageModel) {
        model.load().onFailure { Log.e("SWVoice", "LLM ${model.name}", it) }.onSuccess {
            awaitQuiet()
            if (llm === model) model.warm(IntentPrompt.PREFIX)
        }
    }

    /** Pasa a Gemma 4 sin reabrir la pantalla: la narración no se corta. */
    private fun attachGemma4() {
        if (llm is RemoteLanguageModel || !ModelStore(this).isAvailable(ModelCatalog.LLM_GEMMA4)) return
        // Dos modelos a la vez no caben: Gemma 3 se suelta.
        (llm as? GemmaLanguageModel)?.release()
        val model = SharedRemoteLanguageModel.get(this)
        llm = model
        resolver = resolverFor(model)
        Log.i("SWVoice", "LLM: ${model.name}")
        lifecycleScope.launch { loadModel(model) }
    }

    /** Apaga Gemma 4: su proceso se cierra y la gramática atiende sola. */
    private fun detachGemma4() {
        val model = llm as? RemoteLanguageModel ?: return
        model.release()
        llm = null
        resolver = resolverFor(null)
        Log.i("SWVoice", "LLM apagado")
    }

    /**
     * La versión para Pleos: nada propio. Escucha con el `SpeechToText` de Pleos
     * y habla con su `TextToSpeech` ([PleosSpeaker], en el [NarrationController]).
     * Sin la caas, el reconocedor estándar de Android, si lo hay.
     *
     * **Sin LLM**: Pleos retiró su SDK en la v2.1.0 y su imagen lo trae
     * desactivado. Lo que la gramática no entiende se contesta con "no te
     * entendí" (docs/PLEOS-EMULATOR-V210.md).
     */
    private fun setUpPleosVoice() {
        val caas = PleosCaas.installed(this)
        val system = SystemVoiceInput(this, language)
        voiceInput = when {
            caas -> PleosVoiceInput(this, language, lifecycleScope, pleosCredentials)
            system.available -> system
            // Sin reconocedor, sin escucha desde el principio: se usa tocando.
            else -> NoVoiceInput(language)
        }
        handsFree = HandsFree(voiceInput, lifecycleScope)
        resolver = LayeredIntentResolver(grammar = grammar, fallback = null)
        // Para quien lo pruebe: qué escucha se usa, en qué modo y qué caas hay.
        Log.i(
            "SWPleos",
            "escucha: ${voiceInput::class.simpleName} · " +
                "modo: ${if (pleosCredentials != null) "HYBRID" else "ON_DEVICE"} · " +
                "caas: ${runCatching { packageManager.getPackageInfo(PleosCaas.PACKAGE, 0).versionName }.getOrNull() ?: "no instalada"} · " +
                "navegación: ${if (pleosNavigation.available) "sí" else "no"}",
        )
        voiceReady.value = true
    }

    /**
     * Instala desde el APK los modelos que traiga y falten. Solo tarda la
     * primera vez —descomprimir el LLM son decenas de segundos—; después no
     * hay nada que hacer y no se enseña nada.
     */
    private suspend fun installBundledModels(models: ModelStore) {
        val packs = models.listening(language) + ModelCatalog.DENOISER + ModelCatalog.LLM
        if (packs.none { !models.isAvailable(it) && models.isBundled(it) }) return
        withContext(Dispatchers.IO) {
            val failed = models.installBundled(
                packs,
                onPack = { pack ->
                    modelsStage.value = if (pack.id.contains("llm")) LoadingStage.ASSISTANT else LoadingStage.LISTENING
                },
                onPercent = { modelsPercent.value = it },
            )
            failed.forEach { Log.e("SWVoice", "no se pudo instalar ${it.id} desde el APK") }
        }
        modelsPercent.value = null
    }

    /** El simulador y el silencio, dentro de los ajustes. No forman parte del producto. */
    @Composable
    private fun testingActions(): List<SettingAction> {
        val simulating = source.collectAsState().value === simulated
        return buildList {
            if (simulating) {
                add(SettingAction(stringResource(R.string.bar_park)) { simulated.park() })
                add(SettingAction(stringResource(R.string.bar_drive)) { simulated.drive() })
                add(SettingAction("+1 km") { simulated.advance(40.0) })
                if (device?.hasPermission == true) add(SettingAction("GPS") { useDeviceLocation() })
            } else {
                add(SettingAction("Sim") { source.value = simulated })
            }
            add(SettingAction(stringResource(R.string.bar_quiet)) { narration.stop() })
        }
    }

    /** Controles del simulador. No forman parte del producto. */
    @Composable
    private fun DeveloperBar(
        mode: DrivingMode,
        speedKmh: Double,
        onPanel: (Panel) -> Unit,
        enabled: Boolean,
        modifier: Modifier = Modifier,
    ) {
        val d = CarTheme.dimens
        Row(
            modifier
                .height(d.utilityBarHeight)
                .clip(RoundedCornerShape(d.cardCorner))
                // Sobre el mapa, sin fondo, esta fila es ilegible.
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = d.spaceS),
            horizontalArrangement = Arrangement.spacedBy(d.spaceXs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${stringResource(if (mode == DrivingMode.PARKED) R.string.mode_parked else R.string.mode_driving)} · %.0f km/h".format(speedKmh),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = d.spaceS),
            )
            if (enabled) {
                CarSecondaryButton(stringResource(R.string.bar_settings), { onPanel(Panel.Settings) }, compact = true)
            }
            // Los mandos del simulador solo con el simulador; con GPS real, el
            // botón cambia de uno a otro.
            val simulating = source.collectAsState().value === simulated
            if (simulating) {
                CarSecondaryButton(stringResource(R.string.bar_park), { simulated.park() }, compact = true)
                CarSecondaryButton(stringResource(R.string.bar_drive), { simulated.drive() }, compact = true)
                CarSecondaryButton("+1 km", { simulated.advance(40.0) }, compact = true)
                if (device?.hasPermission == true) CarSecondaryButton("GPS", { useDeviceLocation() }, compact = true)
            } else {
                CarSecondaryButton("Sim", { source.value = simulated }, compact = true)
            }
            CarSecondaryButton(stringResource(R.string.bar_quiet), { narration.stop() }, compact = true)
        }
    }

    override fun onStart() {
        super.onStart()
        refreshPermissions()
        multiWindow.value = isInMultiWindowMode
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        multiWindow.value = isInMultiWindowMode
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip.value = isInPictureInPictureMode
    }

    /**
     * Con un itinerario en marcha, salir de la app —el botón de inicio— no la
     * esconde: pasa a la ventana flotante y sigue atendiendo la voz.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (tour.value != null) enterPip()
    }

    /**
     * La ventana flotante (SPEC §4.4, en el móvil): al iniciar una ruta, Secret
     * World se hace pequeño junto al navegador y **solo atiende la voz**. Sigue
     * visible, así que no pasa por [onStop]: el micrófono y la narración siguen.
     * En el coche no hay: allí la doble sección la pone el sistema.
     */
    private fun enterPip(): Boolean {
        if (isInPictureInPictureMode) return true
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        val params = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational(PIP_WIDTH, PIP_HEIGHT))
            .build()
        return runCatching { enterPictureInPictureMode(params) }
            .onFailure { Log.w("SWPip", "no se pudo pasar a la ventana flotante", it) }
            .getOrDefault(false)
    }

    /**
     * Si la ruta la lleva el navegador del usuario, se le dice que la cierre él:
     * una app no puede cerrar la de otra. En Pleos sí, con NaviHelper.
     */
    private fun withNavigatorHint(reply: String, c: Phrasebook.Context, floating: Boolean): String {
        if (!externalRouteOpen) return reply
        externalRouteOpen = false
        // En Pleos la ruta se cancela desde aquí: no hay nada que cerrar a mano.
        if (usesPleosNavigation) return reply
        return reply + " " + Phrasebook.closeNavigatorHint(c, floating)
    }

    /**
     * De la ventana flotante a pantalla completa: se acabó la ruta. Desde
     * Android 14 el sistema lo bloquea —una ventana flotante no cuenta como
     * visible para abrir actividades— y hay que tocarla; en versiones
     * anteriores vuelve sola.
     */
    private fun leavePip() {
        if (!isInPictureInPictureMode) return
        startActivity(
            android.content.Intent(this, MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    override fun onStop() {
        super.onStop()
        narration.stop()
        handsFree.disable()
    }

    override fun onDestroy() {
        TripService.stop(this)
        runCatching { unregisterReceiver(sayReceiver) }
        network.stop()
        super.onDestroy()
        car?.stop()
        device?.stop()
        onDevice?.release()
        narration.release()
        // Solo al salir de verdad: al reabrirse —cambio de idioma— el modelo se
        // queda cargado para la actividad nueva.
        if (isFinishing) llm?.release()
        (voiceInput as? PleosVoiceInput)?.release()
        pleosNavigation.release()
    }

    private sealed interface Panel {
        data object Home : Panel
        data class Detail(val place: Place) : Panel
        data object Itinerary : Panel
        data object Settings : Panel
    }

    private companion object {
        /** Lo más que se espera al modelo para entender una respuesta a una propuesta. */
        const val MODEL_REPLY_TIMEOUT_MS = 4_000L
        /** Lo que se espera a saber si la voz de la plataforma habla, al pulsar "escuchar". */
        const val SILENCE_CHECK_MS = 30_000L
        /** Lo más que espera el modelo a que la voz esté lista para cargarse. */
        const val VOICE_FIRST_MS = 60_000L
        /** Sin voz durante esto, se prepara el modelo. */
        const val AI_QUIET_MS = 20_000L
        const val AI_QUIET_POLL_MS = 1_000L
        /** En Ajustes: el tema elegido, claro u oscuro. */
        const val DARK_THEME = "dark_theme"
        /** En Ajustes: si se cerró el aviso de que no hay reconocimiento de voz. */
        const val VOICE_NOTICE_CLOSED = "voice_notice_closed"
        /** Cuánto se queda en pantalla una respuesta del asistente. */
        const val ANSWER_LINGER_MS = 8_000L
        /** Cuántas veces se pregunta dónde se está si no contesta nadie, y cada cuánto. */
        const val WHERE_TRIES = 5
        const val WHERE_RETRY_MS = 5_000L
        const val REROUTE_EVERY_MS = 15_000L
        /** A esta distancia de una parada del itinerario se está en ella. */
        const val ARRIVAL_METERS = 150.0
        /** Entre un aviso al pasar y el siguiente, como poco. */
        const val PASSING_GAP_MS = 45_000L
        /** Cada cuánto se reordena lo de alrededor mientras el coche avanza. */
        const val NEAR_REFRESH_METERS = 300.0
        /** Cuánto vale un sí después de un aviso al pasar. */
        const val PASSING_ANSWER_MS = 30_000L
        /** La ventana flotante, algo más alta que ancha: núcleo, subtítulo y parada. */
        const val PIP_WIDTH = 4
        const val PIP_HEIGHT = 5
        /** Por debajo de este ancho, la pantalla del asistente es compacta. */
        val COMPACT_WIDTH = 600.dp
        /** Compartiendo pantalla, por debajo de este ancho la app cede el sitio al navegador. */
        val SPLIT_COMPACT_WIDTH = 1200.dp
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        const val WAZE = "com.waze"
        /** Lo más que se espera a que termine una frase antes de abrir el navegador. */
        const val SPEECH_WAIT_MS = 12_000L
        const val SPEECH_START_MS = 1_500L
        /** La frase de un itinerario —arranque o siguiente parada— es más larga que una respuesta. */
        const val TOUR_SPEECH_WAIT_MS = 20_000L
        /** Silencio que cuenta como final de una narración, no como la pausa tras la introducción. */
        const val FOCUS_SETTLE_MS = 1_500L
        const val MODEL_MIN_WORDS = 2
        /** Sitios de alrededor tocables en el mapa: más, y se tapan unos a otros. */
        const val MAX_CANDIDATES = 14
        /** Lo más que se enseña "elaboro" sin que la app llegue a contestar. */
        const val THINKING_MAX_MS = 10_000L

        /** Lo que se dice al oír "Siky" a secas, por idioma. */
        fun yes(language: VoiceLanguage) = language.say(en = "Yes?", es = "¿Sí?", it = "Sì?")

        /** No se entendió la respuesta a una pregunta: corto, sin sermón. */
        fun notCaught(language: VoiceLanguage) = language.say(en = "Sorry, I didn't catch that.", es = "Perdona, no te entendí.", it = "Scusa, non ho capito.")

        /** Lo que se dice a un "sí" que no responde a ninguna oferta: adelante. */
        fun goAhead(language: VoiceLanguage) = language.say(en = "Go ahead.", es = "Dime.", it = "Dimmi.")

        /**
         * Las frases sin contexto, que se pueden sintetizar por adelantado.
         * Tienen que ser **idénticas** a las de [Phrasebook] para que se usen.
         */
        fun fixedReplies(language: VoiceLanguage) = listOf(yes(language), goAhead(language), notCaught(language)) + language.say(
            en = listOf("Okay.", "Sure.", "Alright, I'll be quiet.", "There's nothing playing to skip.", "Nothing to skip right now.", "Route ended."),
            es = listOf("Vale.", "Listo.", "Me callo.", "No hay nada sonando que saltar.", "Nada que saltar ahora mismo.", "Ruta terminada."),
            it = listOf("Va bene.", "Fatto.", "D'accordo, faccio silenzio.", "Non c'è niente in riproduzione da saltare.", "Niente da saltare adesso.", "Percorso terminato."),
        )
        /**
         * Se arranca en Roma porque es donde el catálogo tiene densidad real, y
         * junto al Circo Máximo en vez de encima del Coliseo: si el vehículo nace
         * sobre un monumento, todas las distancias salen "3 m" y no se entiende
         * nada de lo que hace la cola.
         */
        val ROME = Coordinates(41.8859, 12.4850)
        /** Cómo se llama el punto de partida en el aviso de ubicación. */
        const val ROME_NAME = "Roma"

        /**
         * Búsquedas de un toque: lo que más se necesita en carretera. La
         * etiqueta es también lo que se dice ("Cerco benzina qui vicino").
         */
        val SHORTCUTS: List<Pair<String, (VoiceLanguage) -> String>> = listOf(
            "restaurant" to { l -> l.say(en = "restaurants", es = "restaurantes", it = "ristoranti") },
            "gas_station" to { l -> l.say(en = "fuel", es = "gasolina", it = "benzina") },
            "parking_lot" to { l -> l.say(en = "parking", es = "parqueaderos", it = "parcheggi") },
            "hotel" to { l -> l.say(en = "hotels", es = "hoteles", it = "hotel") },
            "pharmacy" to { l -> l.say(en = "pharmacies", es = "farmacias", it = "farmacie") },
            "atm" to { l -> l.say(en = "ATMs", es = "cajeros", it = "bancomat") },
        )

        /** Cuántos resultados de búsqueda se enseñan, y cuántos se dicen. */
        const val SEARCH_SHOWN = 8
        /** Búsquedas de imágenes a la vez: más, y Wikipedia limita. */
        const val PICTURE_PARALLEL = 4
        /** Las fotos guardadas en disco, para verlas sin red. */
        const val IMAGE_CACHE_BYTES = 200L * 1024 * 1024
        /** El mapa que se guarda de cada zona: al menos la zona entera, y no media provincia. */
        const val OFFLINE_MIN_RADIUS_KM = 5.0
        const val OFFLINE_MAX_RADIUS_KM = 12.0
        const val OFFLINE_TAG = "SWOffline"
        const val LOADING_EXIT_MS = 600
        const val SAY_ACTION = "com.secretworld.auto.SAY"
        /** Fuera de escena: el panel ocupa el 40 % izquierdo, y un poco más para que no asome. */
        const val HUD_OFFSTAGE = 0.45f
        const val HUD_EXIT_MS = 200
        const val HUD_ENTER_MS = 420
        /** El nuevo entra cuando el de antes ya va saliendo: se reemplazan, no se pisan. */
        const val HUD_ENTER_DELAY_MS = 120
        const val IMAGE_USER_AGENT = "SecretWorldAuto/0.1 (https://sworld.co.uk; bench build)"
        /** Menos que esto en "Qué ver", y el radio se amplía solo. */
        const val FEW_SIGHTS = 3
        /** En el mapa, como mucho estos, repartidos; la lista los tiene todos. */
        const val MAP_MARKERS_MAX = 200
        const val LOGGED_NAMES = 12
        /** Lo de alrededor del coche, buscado aparte cuando el radio es mayor. */
        const val NEAR_SEARCH_M = 1_500.0
        /** Hasta dónde llega el rastreo antes de rendirse. */
        const val SCAN_MAX_M = 32_000.0
        const val RADIUS_KEY = "radius_km"
        const val PASSING_CUES_KEY = "passing_cues"
        const val UNDERSTANDING_KEY = "understanding_gemma4"
        /**
         * Lo que se espera a Gemma 4 antes de quedarse con lo que entendió la
         * gramática: lo mismo que se da el asistente de Pleos a sus funciones.
         */
        const val GEMMA4_TIMEOUT_MS = 7_000L
        const val DEFAULT_RADIUS_KM = 3
        val RADII_KM = listOf(1, 3, 5, 10)
        /** Marca, invisible, de una lista de parecidos: su título va tal cual. */
        const val SIMILAR_MARK = "\u200B"
        const val SEARCH_SPOKEN = 3

        const val SETTINGS = "settings"
        const val LANGUAGE_KEY = "language"
        /** Al reabrir tras un cambio de idioma pedido de viva voz, confirmarlo. */
        const val ANNOUNCE_KEY = "announce_language"

        /** La ubicación, en sus dos precisiones: basta con una. */
        val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/**
 * Una frase oída y por atender. No es `data class` a propósito: la misma orden
 * dicha dos veces son dos turnos, y cada uno se atiende.
 */
private class HeardTurn(val said: VoiceInput.State.Heard)
