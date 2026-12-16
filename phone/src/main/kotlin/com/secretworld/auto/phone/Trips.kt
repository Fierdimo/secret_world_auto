package com.secretworld.auto.phone

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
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
import com.secretworld.auto.core.data.City
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.shortDuration
import kotlin.math.cos

/**
 * Los itinerarios, los mismos que en el coche: arriba, la cerradura con los
 * destinos, que invita a crear otro; debajo, los guardados, que ya se ven al
 * entrar.
 */
@Composable
internal fun TripsPage(
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    scroll: ScrollState,
    kept: Boolean,
    onShown: () -> Unit,
    onNew: (City?) -> Unit,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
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
        Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Invitation(if (trips.isEmpty()) LOCK_ALONE else LOCK, onNew, onBack)
            if (trips.isNotEmpty()) Section(R.string.trips_title, Modifier.onPlaced { saved = it.positionInParent().y.toInt() }) {
                Column(Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    trips.forEach { trip -> key(trip.id) { TripCard(trip, covers.getValue(trip.id), Modifier.fillMaxWidth()) { onOpen(trip.id) } } }
                }
            }
        }
        StatusShade { scroll.value }
    }
}

/** La cerradura del icono, quieta, con los destinos pasando por detrás: del que se ve, se crea un itinerario. */
@Composable
private fun Invitation(lock: Dp, onNew: (City?) -> Unit, onBack: () -> Unit) {
    val pager = rememberPagerState { Destination.entries.size }
    var opened by rememberSaveable { mutableStateOf(false) }
    val aperture = remember { Animatable(if (opened) PEEKING else CLOSED) }
    LaunchedEffect(Unit) {
        aperture.animateTo(PEEKING, tween(800, easing = FastOutSlowInEasing))
        opened = true
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val height = top + lock
    val here = Destination.entries[pager.currentPage]
    val city = City(stringResource(here.city), here.country, here.position)
    Box(Modifier.fillMaxWidth()) {
        Keyhole({ aperture.value }, top, Modifier.fillMaxWidth().height(height)) {
            Destination.entries.forEachIndexed { index, destination ->
                if (index !in (pager.currentPage - 1)..(pager.currentPage + 1)) return@forEachIndexed
                key(destination) {
                    DestinationPhoto(
                        destination,
                        // Solo lo que ocupa la cerradura: a todo lo ancho, se vería un trozo.
                        Modifier.align(Alignment.TopCenter).padding(top = top).fillMaxHeight().aspectRatio(PHOTO_RATIO).graphicsLayer {
                            translationX = (index - pager.currentPage - pager.currentPageOffsetFraction) * size.width
                        },
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(pager, key = { Destination.entries[it] }, verticalAlignment = Alignment.Top) { page ->
                val destination = Destination.entries[page]
                val name = stringResource(destination.city)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = stringResource(R.string.new_create)) {
                            onNew(City(name, destination.country, destination.position))
                        }
                        .padding(top = height + 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(name, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
                    Text(destination.country, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Position(pager.currentPage, Destination.entries.size, Modifier.padding(top = 10.dp))
            Row(
                Modifier.padding(start = EDGE, end = EDGE, top = 12.dp).widthIn(max = MAX_WIDTH),
                horizontalArrangement = Arrangement.spacedBy(GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button({ onNew(city) }, Modifier.weight(1f).heightIn(min = 50.dp)) {
                    Text(stringResource(R.string.new_create), style = MaterialTheme.typography.titleMedium)
                }
                // Otra ciudad, la que sea: al asistente, a escribirla.
                OutlinedIconButton({ onNew(null) }, Modifier.size(50.dp), border = BorderStroke(1.dp, Gold.copy(alpha = 0.6f))) {
                    Icon(painterResource(R.drawable.ic_search), stringResource(R.string.trips_other_city), tint = Gold)
                }
            }
        }
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onBackground))
            Text(
                stringResource(R.string.trips_hero),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

/** Por cuál se va: una cerradura dorada entre puntos. */
@Composable
private fun Position(page: Int, count: Int, modifier: Modifier) {
    val label = stringResource(R.string.trips_position, page + 1, count)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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

/** La foto de cada uno: la de su primera parada que no tenga ya otro, para distinguirlos de un vistazo. */
internal fun covers(trips: List<SavedItinerary>): Map<String, Place> {
    val used = HashSet<String>()
    return trips.associate { trip ->
        val stops = trip.proposal.stops
        trip.id to (stops.firstOrNull { it.id !in used } ?: stops.first()).also { used += it.id }
    }
}

/** Un itinerario: su foto entera, lo que dura, la forma del recorrido y por dónde empieza. */
@Composable
private fun TripCard(trip: SavedItinerary, cover: Place, modifier: Modifier, onOpen: () -> Unit) {
    val plan = trip.proposal
    PhotoCard(modifier, CAPTION, onOpen, photo = { Photo(cover, CARD_PHOTO_PX, Modifier.fillMaxSize()) }) {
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

private const val CARD_PHOTO_PX = 960
/** El alto de la cerradura: pequeña, para que debajo se vean los guardados. */
private val LOCK = 196.dp
/** Y sin ninguno guardado, que hay sitio. */
private val LOCK_ALONE = 340.dp
/** La proporción de las fotos de los destinos. */
private const val PHOTO_RATIO = 0.8f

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
