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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import kotlin.math.abs
import kotlin.math.cos

private const val LIST = "list"
private const val SETTINGS = "settings"
private const val NEW = "new"
private const val MAX_DOTS = 10

/**
 * El teléfono, ya pasada la bienvenida: los itinerarios guardados —los mismos que
 * en el coche—, vistos por la cerradura del icono; abrir uno es abrirla. Los
 * ajustes, detrás de un icono.
 */
@Composable
internal fun Home(model: PlanModel, permitted: Boolean, onAllow: () -> Unit) {
    val store = model.store
    val initial = remember { store.planned() }
    val trips by remember { store.plannedChanges() }.collectAsState(initial)
    // LIST, SETTINGS, NEW, DRAFT o el id del itinerario abierto.
    var screen by rememberSaveable { mutableStateOf(LIST) }
    // Desde dónde se mueve la cerradura al volver a la lista: cerrada al abrir la app, abierta al salir de uno.
    var from by rememberSaveable { mutableFloatStateOf(CLOSED) }
    val back = {
        from = if (screen == SETTINGS || screen == NEW) PEEKING else OPEN
        screen = LIST
    }
    val pager = rememberPagerState { trips.size }
    val scroll = rememberScrollState()
    val covers = remember(trips) { covers(trips) }
    BackHandler(enabled = screen != LIST, onBack = back)

    // Surface, y no un fondo: también pone en claro los iconos y la letra.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { BoxWithConstraints {
        // La misma medida en la lista y en el detalle: la foto no se mueve al pasar de una a otro.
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
                    // Entre la lista y uno se mueve la cerradura, no la pantalla.
                    EnterTransition.None togetherWith ExitTransition.None
                }
            },
            label = "pantalla",
        ) { at ->
            when (at) {
                LIST -> TripList(trips, covers, pager, scroll, stage, from, permitted, onAllow, onOpen = { screen = it }, onNew = {
                    model.begin()
                    screen = NEW
                }, onSettings = { screen = SETTINGS })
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
                                // El recién guardado, delante.
                                pager.requestScrollToPage(0)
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

// ---------------------------------------------------------------------- la lista

/**
 * La cerradura, quieta, y los viajes pasando por detrás: al deslizar cambian la
 * foto y lo de debajo. Es la cabecera de una página que se desplaza: lo que
 * venga después —otras secciones— va a continuación, en la misma columna.
 */
@Composable
private fun TripList(
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    pager: PagerState,
    scroll: ScrollState,
    stage: Dp,
    from: Float,
    permitted: Boolean,
    onAllow: () -> Unit,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onSettings: () -> Unit,
) {
    val aperture = remember { Animatable(from) }
    LaunchedEffect(Unit) { aperture.animateTo(PEEKING, tween(if (from == CLOSED) 900 else 520, easing = FastOutSlowInEasing)) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Keyhole({ aperture.value }, top, Modifier.fillMaxWidth().height(stage)) {
            if (trips.isEmpty()) {
                Glow()
            }
            val near = (pager.currentPage - 1)..(pager.currentPage + 1)
            trips.forEachIndexed { index, trip ->
                if (index !in near) return@forEachIndexed
                key(trip.id) {
                    Photo(
                        covers.getValue(trip.id),
                        STAGE_PHOTO_PX,
                        Modifier.fillMaxSize().graphicsLayer {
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
        ) {
            if (trips.isEmpty()) {
                Empty(Modifier.padding(top = stage))
            } else {
                Box {
                    HorizontalPager(pager, key = { trips.getOrNull(it)?.id ?: it }, verticalAlignment = Alignment.Top) { page ->
                        trips.getOrNull(page)?.let { trip -> TripPage(trip, stage, onOpen = { onOpen(trip.id) }) }
                    }
                    // Justo bajo la cerradura: ahí no salta aunque un nombre ocupe más líneas que otro.
                    if (trips.size > 1) Position(pager.currentPage, trips.size, Modifier.padding(top = stage))
                }
            }
            val create = Modifier.align(Alignment.CenterHorizontally).widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 56.dp)
            if (trips.isEmpty()) {
                Button(onNew, create) { Text(stringResource(R.string.new_create), style = MaterialTheme.typography.titleMedium) }
            } else {
                OutlinedButton(onNew, create, border = BorderStroke(1.dp, Gold.copy(alpha = 0.45f))) {
                    Text(stringResource(R.string.new_create), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (!permitted) PhoneCard(permitted, onAllow)
        }
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.trips_title),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.trips_settings), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Un viaje: arriba, el hueco de la cerradura, que también lo abre; debajo, de dónde a dónde, su forma y cuánto es. */
@Composable
private fun TripPage(trip: SavedItinerary, stage: Dp, onOpen: () -> Unit) {
    val plan = trip.proposal
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val open = stringResource(R.string.trips_open)
        Box(
            Modifier
                .fillMaxWidth()
                .height(stage + POSITION)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = open, onClick = onOpen),
        )
        Row(
            Modifier.widthIn(max = MAX_WIDTH).padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CityName(plan)
                Text(
                    plan.stops.first().name.trim(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (plan.stops.size > 1) {
                    Text(
                        stringResource(R.string.trips_until, plan.stops.last().name.trim()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(summary(plan), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.trips_saved, savedOn(LocalContext.current, trip.savedAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (plan.stops.size > 1) RouteShape(plan.stops, Modifier.padding(top = 8.dp).size(84.dp))
        }
        Button(onOpen, Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 56.dp)) {
            Text(open, style = MaterialTheme.typography.titleMedium)
        }
    }
}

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

/** Sin itinerarios: la cerradura, con luz dentro. */
@Composable
private fun Empty(modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.trips_empty),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.trips_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
