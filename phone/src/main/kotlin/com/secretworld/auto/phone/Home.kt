package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.secretworld.auto.feature.car.PhoneVoice
import com.secretworld.auto.domain.ScreenRequests
import com.secretworld.auto.domain.RadiusRequests
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secretworld.auto.core.data.City
import java.time.LocalDate

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val CAR = "car"
private const val TRIPS = "trips"
private const val CITIES = "cities"
private const val SEARCH = "search"
private const val MAP = "map"
private const val NEW = "new"
private const val OPTIONS = "options"
private const val FOUND = "found"
private const val ROUTES = "routes"

/** Las secciones y lo que se abre desde ellas: entran de lado. Un itinerario se abre con su cerradura. */
private val PAGES = setOf(HOME, SETTINGS, CAR, TRIPS, CITIES, SEARCH, MAP, NEW, OPTIONS)

/**
 * El teléfono, ya pasada la bienvenida. La portada es la de la app de Secret
 * World: una puerta a cada sección, y ninguna manda sobre las demás. Los
 * itinerarios son una; lo que venga se añade como otra.
 */
@Composable
internal fun Home(model: PlanModel, permits: Permits, onAllow: () -> Unit, voice: PhoneVoice? = null) {
    val store = model.store
    val initial = remember { store.planned() }
    val trips by remember { store.plannedChanges() }.collectAsState(initial)
    // El camino hasta la pantalla que se ve: las de arriba, DRAFT o el id de un itinerario.
    var path by rememberSaveable { mutableStateOf(arrayListOf(HOME)) }
    var forward by remember { mutableStateOf(true) }
    val screen = path.last()
    val open = { to: String ->
        forward = true
        path = ArrayList(path + to)
    }
    // Como [open], sin volver a la de ahora al ir atrás.
    val swap = { to: String ->
        forward = true
        path = ArrayList(path.dropLast(1) + to)
    }
    val back = {
        if (path.size > 1) {
            forward = false
            path = ArrayList(path.dropLast(1))
        }
    }
    val create = { city: City? ->
        model.begin()
        city?.let(model::pick)
        open(NEW)
    }
    val explore = { city: City? ->
        model.explore(city)
        if (path.last() == SEARCH) swap(MAP) else open(MAP)
    }
    val scroll = rememberScrollState()
    val tripsScroll = rememberScrollState()
    // Recién guardado uno, su sección baja hasta él.
    var kept by remember { mutableStateOf(false) }
    val covers = remember(trips) { covers(trips) }
    BackHandler(enabled = path.size > 1) {
        if (screen == TRIPS) voice?.tripsClosed()
        back()
    }

    // Uno guardado a la vista: lo que se diga que se añada va a ese. Fuera de los mapas, nada que nombrar.
    LaunchedEffect(screen, trips) {
        trips.firstOrNull { it.id == screen }?.let { voice?.editing(it) }
        if (screen != MAP && screen != FOUND) voice?.showing(emptyList(), null, null)
    }

    // Propuesto de viva voz y guardado diciéndolo («guárdalo»): se ve ya como guardado.
    LaunchedEffect(trips, screen) {
        if (screen != DRAFT || voice == null) return@LaunchedEffect
        val shown = model.draft?.proposal?.stops?.map { it.id } ?: return@LaunchedEffect
        trips.firstOrNull { trip -> trip.proposal.stops.map { it.id } == shown }?.let { trip ->
            model.discard()
            swap(trip.id)
        }
    }

    // Lo pedido de viva voz se ve: la lista de guardados o el elegido.
    val now by rememberUpdatedState(screen)
    val saved by rememberUpdatedState(trips)
    LaunchedEffect(voice) {
        voice?.screens?.collect { asked ->
            when (asked) {
                PhoneVoice.Screen.Trips -> if (now != TRIPS) open(TRIPS)
                // Mirando sitios en un mapa y añadiendo de viva voz: se sigue mirando, la voz dice lo añadido.
                is PhoneVoice.Screen.Trip -> if (now != MAP && now != FOUND) {
                    val trip = asked.savedId?.let { id -> saved.firstOrNull { it.id == id } }
                        ?: saved.firstOrNull { trip -> trip.proposal.stops.map { it.id } == asked.stops }
                    when {
                        trip != null -> if (now != trip.id) open(trip.id)
                        // Propuesto y sin guardar: se ve como uno nuevo, con guardar y descartar.
                        else -> {
                            model.showSpoken(asked.proposal)
                            if (now != DRAFT) open(DRAFT)
                        }
                    }
                }
                PhoneVoice.Screen.Routes -> if (now != ROUTES) open(ROUTES)
                PhoneVoice.Screen.Found -> if (now != FOUND) open(FOUND)
                is PhoneVoice.Screen.City -> model.findCity(asked.name) { city ->
                    if (city == null) {
                        voice?.say(ScreenRequests.cityMissing(asked.name, voice.language))
                    } else {
                        voice?.say(city.name + ".")
                        explore(city)
                    }
                }
                is PhoneVoice.Screen.Radius -> {
                    val km = when (val change = asked.change) {
                        is RadiusRequests.Change.To -> RadiusRequests.snap(change.km)
                        RadiusRequests.Change.Wider -> RadiusRequests.wider(model.radiusKm)
                        RadiusRequests.Change.Narrower -> RadiusRequests.narrower(model.radiusKm)
                    }
                    model.reach(km)
                    voice?.say(RadiusRequests.changed(km, voice.language))
                    // Se ve en el mapa de alrededor: si no se estaba en él, se abre.
                    if (now != MAP) { if (model.canLocate) explore(null) else onAllow() }
                }
                is PhoneVoice.Screen.Go -> when (asked.target) {
                    ScreenRequests.Target.HOME -> if (now != HOME) {
                        forward = false
                        path = arrayListOf(HOME)
                    }
                    ScreenRequests.Target.BACK -> back()
                    ScreenRequests.Target.TRIPS -> if (now != TRIPS) open(TRIPS)
                    ScreenRequests.Target.DESTINATIONS -> if (now != CITIES) open(CITIES)
                    ScreenRequests.Target.NEAR -> if (now != MAP || model.exploring != null) { if (model.canLocate) explore(null) else onAllow() }
                    ScreenRequests.Target.SETTINGS -> if (now != SETTINGS) open(SETTINGS)
                    ScreenRequests.Target.CAR -> if (now != CAR) open(CAR)
                }
            }
        }
    }

    // Surface, y no un fondo: también pone en claro los iconos y la letra.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { BoxWithConstraints {
        val stage = maxHeight * STAGE
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                when {
                    // De buscar a lo encontrado se mueve la cerradura, no la pantalla.
                    initialState == NEW && targetState == DRAFT -> EnterTransition.None togetherWith ExitTransition.None
                    initialState in PAGES && targetState in PAGES -> {
                        val way = if (forward) 1 else -1
                        (slideInHorizontally(tween(320)) { way * it / 5 } + fadeIn(tween(320)))
                            .togetherWith(slideOutHorizontally(tween(180)) { -way * it / 8 } + fadeOut(tween(140)))
                    }
                    else -> fadeIn(tween(260)) togetherWith fadeOut(tween(160))
                }
            },
            label = "pantalla",
        ) { at ->
            when (at) {
                HOME -> Start(
                    scroll, permits,
                    onSearch = {
                        model.begin()
                        open(SEARCH)
                    },
                    onCar = { open(CAR) },
                    onCities = { open(CITIES) },
                    onNear = { if (model.canLocate) explore(null) else onAllow() },
                    onTrips = { open(TRIPS) },
                    onSettings = { open(SETTINGS) },
                )
                SETTINGS -> Settings(back)
                CAR -> CarPage(permits, onAllow, back)
                CITIES -> CitiesPage(explore, back)
                SEARCH -> SearchPage(model, explore, back)
                MAP -> {
                    LaunchedEffect(Unit) { model.resumeExploring() }
                    ExploreMap(model, trips, covers, onCreate = create, onOpen = open, onBack = back, onShowing = { places, focused, center -> voice?.showing(places, focused, center) })
                }
                TRIPS -> TripsPage(
                    trips, covers, tripsScroll,
                    kept = kept,
                    onShown = { kept = false },
                    onNew = create,
                    onOpen = open,
                    onBack = {
                        voice?.tripsClosed()
                        back()
                    },
                )
                FOUND -> voice?.let { listening ->
                    FoundMap(listening, onBack = {
                        listening.closeFound()
                        // Mientras sale la pantalla, cerrar la búsqueda la vuelve a llamar: una vez basta.
                        if (path.last() == FOUND) back()
                    })
                }
                ROUTES -> voice?.let { listening ->
                    VoiceRoutes(listening, onBack = {
                        listening.closeRoutes()
                        if (path.last() == ROUTES) back()
                    })
                }
                NEW -> NewTrip(model, onDraft = { if (path.last() == NEW) swap(DRAFT) }, onOptions = { if (path.last() == NEW) open(OPTIONS) }, onBack = back)
                OPTIONS -> {
                    // Android cerró la app por detrás: lo propuesto ya no está, se vuelve a pedir.
                    LaunchedEffect(Unit) { if (model.options == null && path.last() == OPTIONS) back() }
                    OptionsPage(model, onPick = { if (path.last() == OPTIONS) open(DRAFT) }, onBack = back)
                }
                else -> {
                    val found = if (at == DRAFT) model.draft else trips.firstOrNull { it.id == at }
                    // Borrado, sigue a la vista mientras sale la pantalla.
                    var last by remember { mutableStateOf(found) }
                    if (found != null) last = found
                    // Se borró desde el coche, o ya no está al volver a la app.
                    LaunchedEffect(found == null) { if (found == null && path.last() == at) back() }
                    last?.let { trip ->
                        TripDetail(
                            trip,
                            model,
                            cover = covers[trip.id] ?: trip.proposal.stops.firstOrNull(),
                            stage = stage,
                            onDelete = {
                                back()
                                if (trip.id == DRAFT) model.discard() else store.delete(trip.id)
                            },
                            onKeep = {
                                model.keep()
                                kept = true
                                // Guardado, se ve con los demás, se creara desde donde se creara.
                                forward = false
                                path = arrayListOf(HOME, TRIPS)
                            },
                            onBack = {
                                back()
                                if (trip.id == DRAFT) model.discard()
                            },
                        )
                    }
                }
            }
        }
        // Un itinerario pedido de viva voz, mientras se arma: encima de lo que se vea.
        voice?.let { listening ->
            val planning by listening.planning.collectAsState()
            var last by remember { mutableStateOf(planning) }
            if (planning != null) last = planning
            AnimatedVisibility(planning != null, enter = fadeIn(tween(260)), exit = fadeOut(tween(200))) {
                last?.let { at -> VoicePlanning(at.area, at.position, onBack = listening::stopPlanning) }
            }
        }
    } }
}

// ---------------------------------------------------------------------- la portada

@Composable
private fun Start(
    scroll: ScrollState,
    permits: Permits,
    onSearch: () -> Unit,
    onCar: () -> Unit,
    onCities: () -> Unit,
    onNear: () -> Unit,
    onTrips: () -> Unit,
    onSettings: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero({ scroll.value }, onSettings, onSearch)
            CarCard(permits, onCar)
            // Con la letra grande no caben tres nombres en una fila: van uno debajo de otro.
            val doors = Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth()
            if (LocalDensity.current.fontScale > 1.15f) {
                Column(doors, verticalArrangement = Arrangement.spacedBy(GAP)) {
                    WideDoor(R.drawable.ic_place, R.string.near_title, R.string.near_detail, null, onNear)
                    WideDoor(R.drawable.ic_route, R.string.trips_section, R.string.trips_detail, R.drawable.photo_trips, onTrips)
                    WideDoor(R.drawable.ic_city, R.string.home_destinations, R.string.destinations_detail, R.drawable.city_paris, onCities)
                }
            } else {
                Row(doors.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Door(R.drawable.ic_city, R.string.home_destinations, R.string.destinations_detail, R.drawable.city_paris, Modifier.weight(1f), onCities)
                    Door(R.drawable.ic_place, R.string.near_title, R.string.near_detail, null, Modifier.weight(1f), onNear)
                    Door(R.drawable.ic_route, R.string.trips_section, R.string.trips_detail, R.drawable.photo_trips, Modifier.weight(1f), onTrips)
                }
            }
        }
        StatusShade { scroll.value }
    }
}

/** La hora y la batería se leen también con la página subida. */
@Composable
internal fun StatusShade(scrolled: () -> Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .graphicsLayer { alpha = (scrolled() / 120.dp.toPx()).coerceIn(0f, 1f) }
            .background(Night.copy(alpha = 0.88f)),
    )
}

/** La cabecera de Secret World: una foto —cada día, la de un destino—, la marca, la frase y el buscador montado en el borde. */
@Composable
private fun Hero(scrolled: () -> Int, onSettings: () -> Unit, onSearch: () -> Unit) {
    val today = remember { Destination.entries[(LocalDate.now().toEpochDay() % Destination.entries.size).toInt()] }
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().padding(bottom = PILL / 2).clipToBounds()) {
            DestinationPhoto(today, Modifier.fillMaxSize().graphicsLayer { translationY = scrolled() * 0.3f })
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Night.copy(alpha = 0.72f), 0.3f to Night.copy(alpha = 0.3f), 0.6f to Night.copy(alpha = 0.5f), 1f to Night.copy(alpha = 0.88f)),
                ),
            )
        }
        Column(Modifier.fillMaxWidth().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().height(HEADER).padding(start = 24.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KeyholeMark(Modifier.size(12.dp, 20.dp))
                Text(
                    "SECRET WORLD",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 2.5.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.trips_settings), tint = MaterialTheme.colorScheme.onBackground)
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 22.dp).semantics(mergeDescendants = true) { heading() }) {
                val line = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black)
                Text(stringResource(R.string.home_line1), style = line, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(R.string.home_line2), style = line.copy(fontSize = 34.sp, lineHeight = 40.sp, fontStyle = FontStyle.Italic), color = Gold)
                Text(stringResource(R.string.home_line3), style = line, color = MaterialTheme.colorScheme.onBackground)
            }
            SearchPill(onSearch)
        }
    }
}

/** La cerradura del icono, en pequeño. */
@Composable
private fun KeyholeMark(modifier: Modifier) {
    Canvas(modifier) {
        val r = size.width / 2
        drawCircle(Gold, r, Offset(r, r))
        drawPath(
            Path().apply {
                moveTo(r * 0.65f, r)
                lineTo(r * 1.35f, r)
                lineTo(r * 1.85f, size.height)
                lineTo(r * 0.15f, size.height)
                close()
            },
            Gold,
        )
    }
}

/** Parece un campo y lleva a él: se escribe en la pantalla siguiente, con sitio para lo que se encuentra. */
@Composable
private fun SearchPill(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = EDGE)
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .heightIn(min = PILL)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = INK)
        Text(stringResource(R.string.new_where), style = MaterialTheme.typography.bodyLarge, color = INK, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** La tarjeta grande: lo que hace distinta a esta app, y si está todo listo para salir. */
@Composable
private fun CarCard(permits: Permits, onClick: () -> Unit) {
    PhotoCard(
        Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth(),
        Brush.horizontalGradient(0f to Night.copy(alpha = 0.94f), 0.45f to Night.copy(alpha = 0.72f), 1f to Night.copy(alpha = 0.1f)),
        onClick,
        photo = { OwnPhoto(R.drawable.photo_car, Modifier.fillMaxSize()) },
    ) {
        Column(Modifier.fillMaxWidth(0.72f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val ready = permits.mic && permits.location == Permits.Location.PRECISE
            Row(
                Modifier.border(1.dp, Gold.copy(alpha = 0.6f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(if (ready) R.drawable.ic_done else R.drawable.ic_pending), contentDescription = null, Modifier.size(14.dp), tint = Gold)
                Text(stringResource(if (ready) R.string.welcome_ready else R.string.welcome_almost), style = MaterialTheme.typography.labelMedium, color = Gold)
            }
            Column {
                Text(stringResource(R.string.car_lead), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(R.string.car_accent), style = MaterialTheme.typography.headlineMedium, color = Gold)
            }
            Text(stringResource(R.string.car_detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            // Se ve como un botón, pero la que se toca es la tarjeta entera.
            Row(
                Modifier.clip(CircleShape).background(GoldFill).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.car_prepare), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = INK)
                Box(Modifier.size(28.dp).background(Night, CircleShape), Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_forward), contentDescription = null, Modifier.size(16.dp), tint = Gold)
                }
            }
        }
    }
}

/** La puerta de una sección. Sin [photo], en dorado macizo: solo una lo va, como en la app de Secret World. */
@Composable
private fun Door(@DrawableRes icon: Int, title: Int, detail: Int, @DrawableRes photo: Int?, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (photo == null) INK else MaterialTheme.colorScheme.onBackground
    DoorCard(photo, modifier.fillMaxHeight(), onClick) {
        Column(
            Modifier.fillMaxSize().heightIn(min = 200.dp).padding(horizontal = 6.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Disc(icon, Night.copy(alpha = if (photo == null) 1f else 0.75f), Gold)
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = ink, textAlign = TextAlign.Center, maxLines = 1)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = ink, textAlign = TextAlign.Center)
            }
            Box(Modifier.padding(top = 12.dp).size(30.dp).background(if (photo == null) Night else MaterialTheme.colorScheme.onBackground, CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_forward), contentDescription = null, Modifier.size(16.dp), tint = if (photo == null) Gold else INK)
            }
        }
    }
}

/** La misma puerta, a lo ancho. */
@Composable
private fun WideDoor(@DrawableRes icon: Int, title: Int, detail: Int, @DrawableRes photo: Int?, onClick: () -> Unit) {
    val ink = if (photo == null) INK else MaterialTheme.colorScheme.onBackground
    DoorCard(photo, Modifier.fillMaxWidth(), onClick) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Disc(icon, Night.copy(alpha = if (photo == null) 1f else 0.75f), Gold)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = ink)
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = ink)
            }
            Icon(painterResource(R.drawable.ic_forward), contentDescription = null, tint = if (photo == null) INK else Gold)
        }
    }
}

@Composable
private fun DoorCard(@DrawableRes photo: Int?, modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    if (photo == null) {
        Box(modifier.clip(SHAPE).background(GoldFill).clickable(role = Role.Button, onClick = onClick), content = content)
    } else {
        PhotoCard(
            modifier,
            Brush.verticalGradient(listOf(Night.copy(alpha = 0.5f), Night.copy(alpha = 0.82f))),
            onClick,
            photo = { OwnPhoto(photo, Modifier.fillMaxSize()) },
            content = content,
        )
    }
}

private val PILL = 52.dp
