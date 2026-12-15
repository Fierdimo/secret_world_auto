package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.secretworld.auto.core.data.City
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import kotlin.math.abs
import kotlin.math.cos
import kotlinx.coroutines.launch

private const val LIST = "list"
private const val SETTINGS = "settings"
private const val NEW = "new"
private const val MAX_DOTS = 10

/**
 * El teléfono, ya pasada la bienvenida: a dónde ir, visto por la cerradura del
 * icono, y debajo los itinerarios guardados, los mismos que en el coche. Los
 * ajustes, detrás de un icono.
 */
@Composable
internal fun Home(model: PlanModel, permitted: Boolean, onAllow: () -> Unit) {
    val store = model.store
    val initial = remember { store.planned() }
    val trips by remember { store.plannedChanges() }.collectAsState(initial)
    // LIST, SETTINGS, NEW, DRAFT o el id del itinerario abierto.
    var screen by rememberSaveable { mutableStateOf(LIST) }
    // Desde dónde se mueve la cerradura al volver: de un formulario sigue como estaba; de un itinerario se abre otra vez.
    var from by rememberSaveable { mutableFloatStateOf(CLOSED) }
    val back = {
        from = if (screen == SETTINGS || screen == NEW) PEEKING else CLOSED
        screen = LIST
    }
    val pager = rememberPagerState { Destination.entries.size }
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
                val pages = setOf(SETTINGS, NEW)
                if (targetState in pages || (initialState in pages && targetState == LIST)) {
                    val way = if (targetState == LIST) -1 else 1
                    (slideInHorizontally(tween(320)) { way * it / 5 } + fadeIn(tween(320)))
                        .togetherWith(slideOutHorizontally(tween(180)) { -way * it / 8 } + fadeOut(tween(140)))
                } else {
                    // Entre la portada y uno se mueve la cerradura, no la pantalla.
                    EnterTransition.None togetherWith ExitTransition.None
                }
            },
            label = "pantalla",
        ) { at ->
            when (at) {
                LIST -> Start(
                    trips, covers, pager, scroll, row, stage, from, permitted, onAllow,
                    kept = kept,
                    onShown = { kept = false },
                    onNew = { city ->
                        model.begin()
                        city?.let(model::pick)
                        screen = NEW
                    },
                    onOpen = { screen = it },
                    onSettings = { screen = SETTINGS },
                )
                SETTINGS -> Settings(permitted, onAllow, back)
                NEW -> NewTrip(model, stage, onDraft = { if (screen == NEW) screen = DRAFT }, onBack = back)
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
 * ¿A dónde vas? Arriba, el buscador: cualquier ciudad. La cerradura, quieta, y
 * los destinos pasando por detrás; de cualquiera se crea un itinerario. Es una
 * página que se desplaza: los guardados son su primera sección, y las que vengan
 * van a continuación, en la misma columna.
 */
@Composable
private fun Start(
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    pager: PagerState,
    scroll: ScrollState,
    row: LazyListState,
    stage: Dp,
    from: Float,
    permitted: Boolean,
    onAllow: () -> Unit,
    kept: Boolean,
    onShown: () -> Unit,
    onNew: (City?) -> Unit,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val aperture = remember { Animatable(from) }
    LaunchedEffect(Unit) {
        if (kept) {
            // Un fotograma, para que la página ya tenga su alto.
            withFrameNanos {}
            launch { scroll.animateScrollTo(scroll.maxValue, tween(700, easing = FastOutSlowInEasing)) }
            onShown()
        }
        aperture.animateTo(PEEKING, tween(if (from == CLOSED) 900 else 520, easing = FastOutSlowInEasing))
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER + SEARCH
    val height = stage + SEARCH
    Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Keyhole({ aperture.value }, top, Modifier.fillMaxWidth().height(height)) {
            val near = (pager.currentPage - 1)..(pager.currentPage + 1)
            Destination.entries.forEachIndexed { index, destination ->
                if (index !in near) return@forEachIndexed
                key(destination) {
                    DestinationPhoto(
                        destination,
                        // Solo lo que ocupa la cerradura: en toda la cabecera, se vería un trozo.
                        Modifier.align(Alignment.TopCenter).padding(top = top).fillMaxHeight().aspectRatio(PHOTO_RATIO).graphicsLayer {
                            translationX = (index - pager.currentPage - pager.currentPageOffsetFraction) * size.width
                        },
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp).graphicsLayer {
                alpha = 1f - abs(aperture.value - PEEKING).coerceIn(0f, 1f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                HorizontalPager(pager, key = { Destination.entries[it] }, verticalAlignment = Alignment.Top) { page ->
                    DestinationPage(Destination.entries[page], height, onNew)
                }
                Position(pager.currentPage, Destination.entries.size, Modifier.padding(top = height))
            }
            val here = Destination.entries[pager.currentPage]
            val city = City(stringResource(here.city), here.country, here.position)
            Button(
                { onNew(city) },
                Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.new_create), style = MaterialTheme.typography.titleMedium) }
            if (trips.isNotEmpty()) Saved(trips, covers, row, onOpen)
            if (!permitted) PhoneCard(permitted, onAllow)
        }
        Column(Modifier.statusBarsPadding().fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(HEADER).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.new_where),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.trips_settings), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SearchPill { onNew(null) }
        }
    }
}

/** Parece un campo y lleva a él: se escribe en la pantalla siguiente, con sitio para lo que se encuentra. */
@Composable
private fun SearchPill(onClick: () -> Unit) {
    Row(
        Modifier
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, Gold.copy(alpha = 0.45f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = Gold)
        Text(stringResource(R.string.home_any_city), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Un destino: el hueco de la cerradura, que también lo elige, y su nombre. */
@Composable
private fun DestinationPage(destination: Destination, height: Dp, onNew: (City?) -> Unit) {
    val city = City(stringResource(destination.city), destination.country, destination.position)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height + POSITION)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.new_create)) { onNew(city) },
        )
        Text(city.name, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(destination.country, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Los guardados, en fila. */
@Composable
private fun Saved(trips: List<SavedItinerary>, covers: Map<String, Place>, row: LazyListState, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            stringResource(R.string.trips_title),
            Modifier.padding(horizontal = 24.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(trips, key = { it.id }) { trip -> TripCard(trip, covers.getValue(trip.id), Modifier.animateItem()) { onOpen(trip.id) } }
        }
    }
}

/** Un itinerario: su foto con la forma del recorrido encima, la ciudad, por dónde empieza y cuánto es. */
@Composable
private fun TripCard(trip: SavedItinerary, cover: Place, modifier: Modifier, onOpen: () -> Unit) {
    val plan = trip.proposal
    Column(
        modifier.width(CARD).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onOpen),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(CARD * 0.72f).clip(RoundedCornerShape(24.dp))) {
            Photo(cover, CARD_PHOTO_PX, Modifier.fillMaxSize())
            if (plan.stops.size > 1) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(0.45f to Color.Transparent, 1f to Night.copy(alpha = 0.85f))))
                RouteShape(plan.stops, Modifier.align(Alignment.BottomEnd).padding(6.dp).size(72.dp))
            }
        }
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            cityOf(plan)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(
                plan.stops.first().name.trim(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(summary(plan), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private val SEARCH = 68.dp
private val CARD = 208.dp
/** La proporción de las fotos de los destinos. */
private const val PHOTO_RATIO = 0.8f
private const val CARD_PHOTO_PX = 640

/** Por cuál se va: una cerradura dorada entre puntos; si son muchos, en números. */
@Composable
private fun Position(page: Int, count: Int, modifier: Modifier) {
    val label = stringResource(R.string.trips_position, page + 1, count)
    Box(modifier.fillMaxWidth().height(POSITION), contentAlignment = Alignment.Center) {
        if (count > MAX_DOTS) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Box
        }
        Row(
            Modifier.clearAndSetSemantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(count) { index ->
                val on by animateFloatAsState(if (index == page) 1f else 0f, tween(220), label = "punto")
                Canvas(Modifier.size(12.dp, 18.dp)) {
                    val r = lerp(3.dp.toPx(), 4.5.dp.toPx(), on)
                    val eye = Offset(center.x, center.y - on * 3.dp.toPx())
                    val color = lerp(Color(0xFF6B604A), Gold, on)
                    drawCircle(color, r, eye)
                    // El pie de la cerradura, solo en la de ahora.
                    val foot = Path().apply {
                        moveTo(eye.x - r * 0.4f, eye.y)
                        lineTo(eye.x + r * 0.4f, eye.y)
                        lineTo(eye.x + r * 0.85f, eye.y + r * 2.4f * on)
                        lineTo(eye.x - r * 0.85f, eye.y + r * 2.4f * on)
                        close()
                    }
                    if (on > 0f) drawPath(foot, color)
                }
            }
        }
    }
}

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
