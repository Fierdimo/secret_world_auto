package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secretworld.auto.core.data.City
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.shortDuration
import java.time.LocalDate
import kotlin.math.cos

private const val LIST = "list"
private const val SETTINGS = "settings"
private const val NEW = "new"
private const val NEAR = "near"

/**
 * El teléfono, ya pasada la bienvenida. La portada es la de la app de Secret
 * World, con lo que sirve para el coche: crear un itinerario, lo que hay cerca,
 * los guardados —los mismos que en el coche— y cómo está todo para salir.
 */
@Composable
internal fun Home(model: PlanModel, permits: Permits, onAllow: () -> Unit) {
    val store = model.store
    val initial = remember { store.planned() }
    val trips by remember { store.plannedChanges() }.collectAsState(initial)
    // LIST, SETTINGS, NEW, NEAR, DRAFT o el id del itinerario abierto.
    var screen by rememberSaveable { mutableStateOf(LIST) }
    // Si se va a crear eligiendo las paradas.
    var own by rememberSaveable { mutableStateOf(false) }
    val back = { screen = LIST }
    val scroll = rememberScrollState()
    val row = rememberLazyListState()
    // Recién guardado uno, la portada baja hasta él.
    var kept by remember { mutableStateOf(false) }
    val covers = remember(trips) { covers(trips) }
    BackHandler(enabled = screen != LIST, onBack = back)

    // Surface, y no un fondo: también pone en claro los iconos y la letra.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { BoxWithConstraints {
        val stage = maxHeight * STAGE
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val pages = setOf(SETTINGS, NEW, NEAR)
                when {
                    // De buscar a lo encontrado se mueve la cerradura, no la pantalla.
                    initialState == NEW && targetState == DRAFT -> EnterTransition.None togetherWith ExitTransition.None
                    targetState in pages || (initialState in pages && targetState == LIST) -> {
                        val way = if (targetState == LIST) -1 else 1
                        (slideInHorizontally(tween(320)) { way * it / 5 } + fadeIn(tween(320)))
                            .togetherWith(slideOutHorizontally(tween(180)) { -way * it / 8 } + fadeOut(tween(140)))
                    }
                    else -> fadeIn(tween(260)) togetherWith fadeOut(tween(160))
                }
            },
            label = "pantalla",
        ) { at ->
            when (at) {
                LIST -> Start(
                    trips, covers, scroll, row, permits, onAllow,
                    kept = kept,
                    onShown = { kept = false },
                    onNew = { city, byHand ->
                        model.begin()
                        city?.let(model::pick)
                        own = byHand
                        screen = NEW
                    },
                    onNear = { if (model.canLocate) screen = NEAR else onAllow() },
                    onOpen = { screen = it },
                    onSettings = { screen = SETTINGS },
                )
                SETTINGS -> Settings(permits.complete, onAllow, back)
                NEAR -> NearbyMap(model, back)
                NEW -> NewTrip(model, own, stage, onDraft = { if (screen == NEW) screen = DRAFT }, onBack = back)
                else -> {
                    val found = if (at == DRAFT) model.draft else trips.firstOrNull { it.id == at }
                    // Borrado, sigue a la vista mientras sale la pantalla.
                    var last by remember { mutableStateOf(found) }
                    if (found != null) last = found
                    // Se borró desde el coche, o ya no está al volver a la app.
                    LaunchedEffect(found == null) { if (found == null && screen == at) back() }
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
                                row.requestScrollToItem(0)
                                kept = true
                                back()
                            },
                            onBack = back,
                        )
                    }
                }
            }
        }
    } }
}

/** La foto de cada uno: la de su primera parada que no tenga ya otro, para distinguirlos de un vistazo. */
private fun covers(trips: List<SavedItinerary>): Map<String, Place> {
    val used = HashSet<String>()
    return trips.associate { trip ->
        val stops = trip.proposal.stops
        trip.id to (stops.firstOrNull { it.id !in used } ?: stops.first()).also { used += it.id }
    }
}

// ---------------------------------------------------------------------- la portada

/**
 * Una página que se desplaza, de sección en sección: las que vengan se añaden a
 * la misma columna.
 */
@Composable
private fun Start(
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    scroll: ScrollState,
    row: LazyListState,
    permits: Permits,
    onAllow: () -> Unit,
    kept: Boolean,
    onShown: () -> Unit,
    onNew: (City?, byHand: Boolean) -> Unit,
    onNear: () -> Unit,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
) {
    // Dónde quedan los guardados en la página, para bajar hasta ellos.
    var saved by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (kept) {
            // Un fotograma, para que la página ya tenga su alto.
            withFrameNanos {}
            scroll.animateScrollTo((saved - scroll.viewportSize / 3).coerceAtLeast(0), tween(700, easing = FastOutSlowInEasing))
            onShown()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero({ scroll.value }, onSettings) { onNew(null, false) }
            Section(R.string.home_how) {
                Row(Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Way(R.drawable.ic_spark, R.string.home_proposed, R.string.home_proposed_detail, Destination.ROME, Modifier.weight(1f)) { onNew(null, false) }
                    Way(R.drawable.ic_edit, R.string.home_own, R.string.home_own_detail, Destination.KYOTO, Modifier.weight(1f)) { onNew(null, true) }
                }
            }
            Near(onNear)
            if (trips.isNotEmpty()) Section(R.string.trips_title, Modifier.onPlaced { saved = it.positionInParent().y.toInt() }) {
                LazyRow(state = row, contentPadding = PaddingValues(horizontal = EDGE), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    items(trips, key = { it.id }) { trip -> TripCard(trip, covers.getValue(trip.id), Modifier.animateItem()) { onOpen(trip.id) } }
                }
            }
            Section(R.string.home_destinations) {
                LazyRow(contentPadding = PaddingValues(horizontal = EDGE), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    items(Destination.entries, key = { it }) { destination ->
                        val city = City(stringResource(destination.city), destination.country, destination.position)
                        DestinationCard(destination, city) { onNew(city, false) }
                    }
                }
            }
            Section(R.string.home_car) { CarStatus(permits, onAllow, onSettings) }
        }
        // La hora y la batería se leen también con la página subida.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .graphicsLayer { alpha = (scroll.value / 120.dp.toPx()).coerceIn(0f, 1f) }
                .background(Night.copy(alpha = 0.88f)),
        )
    }
}

/** La cabecera de Secret World: una foto —cada día, la de un destino—, la marca, la frase y el buscador montado en el borde. */
@Composable
private fun Hero(scrolled: () -> Int, onSettings: () -> Unit, onSearch: () -> Unit) {
    val today = remember { Destination.entries[(LocalDate.now().toEpochDay() % Destination.entries.size).toInt()] }
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().padding(bottom = SEARCH / 2).clipToBounds()) {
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
            .heightIn(min = SEARCH)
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

@Composable
private fun Section(title: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(title),
            Modifier.widthIn(max = MAX_WIDTH + EDGE * 2).fillMaxWidth().padding(horizontal = EDGE).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        content()
    }
}

/** La tarjeta de Secret World: borde dorado y, detrás, una foto oscurecida. */
@Composable
private fun PhotoCard(modifier: Modifier, shade: Brush, onClick: () -> Unit, photo: @Composable () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(SHAPE).background(MaterialTheme.colorScheme.surfaceContainer).border(1.5.dp, Gold.copy(alpha = 0.6f), SHAPE).clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.matchParentSize()) {
            photo()
            Box(Modifier.fillMaxSize().background(shade))
        }
        content()
    }
}

/** Una de las dos maneras de crear. */
@Composable
private fun Way(@DrawableRes icon: Int, title: Int, detail: Int, photo: Destination, modifier: Modifier, onClick: () -> Unit) {
    PhotoCard(
        modifier.fillMaxHeight(),
        Brush.verticalGradient(listOf(Night.copy(alpha = 0.5f), Night.copy(alpha = 0.86f))),
        onClick,
        photo = { DestinationPhoto(photo, Modifier.fillMaxSize()) },
    ) {
        Column(Modifier.fillMaxSize().heightIn(min = 148.dp).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Disc(icon, Night.copy(alpha = 0.75f), Gold)
                Icon(painterResource(R.drawable.ic_forward), contentDescription = null, Modifier.size(20.dp), tint = Gold)
            }
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Disc(@DrawableRes icon: Int, color: Color, tint: Color) {
    Box(Modifier.size(44.dp).background(color, CircleShape).border(1.dp, Gold.copy(alpha = 0.45f), CircleShape), Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = tint)
    }
}

/** Lo que hay alrededor: la única en dorado macizo, como en la app de Secret World. */
@Composable
private fun Near(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(start = EDGE, end = EDGE, top = GAP)
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .clip(SHAPE)
            .background(GoldFill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Disc(R.drawable.ic_place, Night, Gold)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.near_title), style = MaterialTheme.typography.headlineSmall, color = INK)
            Text(stringResource(R.string.near_detail), style = MaterialTheme.typography.bodyMedium, color = INK)
        }
        Icon(painterResource(R.drawable.ic_forward), contentDescription = null, tint = INK)
    }
}

/** Un itinerario: su foto entera, lo que dura, la forma del recorrido y por dónde empieza. */
@Composable
private fun TripCard(trip: SavedItinerary, cover: Place, modifier: Modifier, onOpen: () -> Unit) {
    val plan = trip.proposal
    PhotoCard(modifier.width(248.dp), CAPTION, onOpen, photo = { Photo(cover, CARD_PHOTO_PX, Modifier.fillMaxSize()) }) {
        Column(Modifier.heightIn(min = 178.dp).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    shortDuration(plan.minutes),
                    Modifier.background(Night.copy(alpha = 0.72f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (plan.stops.size > 1) RouteShape(plan.stops, Modifier.size(56.dp).background(Night.copy(alpha = 0.6f), CircleShape))
            }
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    plan.stops.first().name.trim(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(cityOf(plan), stopCount(plan)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DestinationCard(destination: Destination, city: City, onClick: () -> Unit) {
    PhotoCard(Modifier.width(132.dp), CAPTION, onClick, photo = { DestinationPhoto(destination, Modifier.fillMaxSize()) }) {
        Column(Modifier.heightIn(min = 168.dp).padding(12.dp), verticalArrangement = Arrangement.Bottom) {
            Text(city.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(city.detail.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lo que el coche necesita del teléfono, y si está. */
@Composable
private fun CarStatus(permits: Permits, onAllow: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val model by remember { ModelDownload.state(context) }.collectAsState(null)
    Column(
        Modifier
            .padding(horizontal = EDGE)
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .clip(SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, Gold.copy(alpha = 0.28f), SHAPE)
            .clickable(role = Role.Button, onClick = onSettings)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Check(
            permits.location == Permits.Location.PRECISE,
            stringResource(R.string.welcome_location),
            stringResource(
                when (permits.location) {
                    Permits.Location.PRECISE -> R.string.welcome_allowed
                    Permits.Location.APPROXIMATE -> R.string.welcome_approximate
                    Permits.Location.NONE -> R.string.welcome_missing
                },
            ),
        )
        Check(permits.mic, stringResource(R.string.welcome_mic_name), stringResource(if (permits.mic) R.string.welcome_allowed else R.string.welcome_missing))
        model?.let { Check(it.kind == ModelDownload.Kind.INSTALLED, "Gemma 4", modelStatus(it)) }
        if (!permits.complete || permits.location != Permits.Location.PRECISE) {
            Button(onAllow, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.phone_allow), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

private val EDGE = 16.dp
private val GAP = 10.dp
private val SEARCH = 52.dp
private val SHAPE = RoundedCornerShape(16.dp)
/** La letra sobre blanco o sobre dorado. */
private val INK = Color(0xFF1B150A)
/** Deja ver la foto arriba y leer el título abajo. */
private val CAPTION = Brush.verticalGradient(0f to Night.copy(alpha = 0.1f), 0.4f to Night.copy(alpha = 0.25f), 1f to Night.copy(alpha = 0.92f))
private const val CARD_PHOTO_PX = 640

/** La forma del recorrido, con las paradas donde están de verdad: cada viaje tiene la suya. */
@Composable
private fun RouteShape(stops: List<Place>, modifier: Modifier) {
    Canvas(modifier) {
        val squash = cos(Math.toRadians(stops.first().position.latitude)).toFloat()
        val xs = stops.map { ((it.position.longitude - stops.first().position.longitude) * squash).toFloat() }
        val ys = stops.map { (stops.first().position.latitude - it.position.latitude).toFloat() }
        val spanX = xs.max() - xs.min()
        val spanY = ys.max() - ys.min()
        val room = size.minDimension - 20.dp.toPx()
        val scale = room / maxOf(spanX, spanY, 1e-6f)
        val points = xs.indices.map {
            Offset(
                center.x + (xs[it] - xs.min() - spanX / 2) * scale,
                center.y + (ys[it] - ys.min() - spanY / 2) * scale,
            )
        }
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, Gold.copy(alpha = 0.18f), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Gold, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashes()))
        points.forEachIndexed { index, point ->
            drawCircle(Gold, if (index == 0) 6.dp.toPx() else 4.dp.toPx(), point)
            drawCircle(Night, if (index == 0) 2.5.dp.toPx() else 1.5.dp.toPx(), point)
        }
    }
}
