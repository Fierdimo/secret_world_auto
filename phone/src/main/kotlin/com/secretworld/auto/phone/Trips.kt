package com.secretworld.auto.phone

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.shortDuration
import kotlin.math.cos

/**
 * Los itinerarios, los mismos que en el coche: las dos maneras de crear uno y,
 * debajo, los guardados.
 */
@Composable
internal fun TripsPage(
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    scroll: ScrollState,
    kept: Boolean,
    onShown: () -> Unit,
    onNew: (byHand: Boolean) -> Unit,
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
            SectionHero(stringResource(R.string.trips_hero), R.drawable.photo_trips, { scroll.value }, onBack)
            Section(R.string.home_how) {
                Row(Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Way(R.drawable.ic_spark, R.string.home_proposed, R.string.home_proposed_detail, Destination.ROME, Modifier.weight(1f)) { onNew(false) }
                    Way(R.drawable.ic_edit, R.string.home_own, R.string.home_own_detail, Destination.KYOTO, Modifier.weight(1f)) { onNew(true) }
                }
            }
            if (trips.isNotEmpty()) Section(R.string.trips_title, Modifier.onPlaced { saved = it.positionInParent().y.toInt() }) {
                Column(Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    trips.forEach { trip -> key(trip.id) { TripCard(trip, covers.getValue(trip.id), Modifier.fillMaxWidth()) { onOpen(trip.id) } } }
                }
            }
        }
        StatusShade { scroll.value }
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
