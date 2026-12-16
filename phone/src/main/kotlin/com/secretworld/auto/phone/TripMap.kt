package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.feature.car.shortDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Las paradas en el mapa, con su número, y dónde se come en su sitio de la ruta: lo mismo que enseña el coche. */
internal fun pinsOf(plan: ItineraryProposal): List<MapPin> = plan.stops.flatMapIndexed { index, stop ->
    val food = plan.meal?.place?.takeIf { index == plan.mealAfter }
    listOfNotNull(MapPin(stop, index + 1), food?.let { MapPin(it, food = true) })
}

/** El itinerario en el mapa: sus paradas y, en cuanto se sabe, la ruta por calles. */
@Composable
internal fun rememberTripScene(plan: ItineraryProposal, model: PlanModel): MapScene {
    val pins = remember(plan) { pinsOf(plan) }
    val places = pins.map { it.place }
    var road by remember { mutableStateOf<Pair<List<String>, List<Coordinates>>?>(null) }
    val ids = places.map { it.id }
    LaunchedEffect(ids) {
        while (true) {
            val found = model.road(places)
            road = ids to found.points
            if (found.byStreets) break
            // Algún tramo quedó en línea recta: otra vez cuando pueda haber red.
            delay(RETRY_MS)
        }
    }
    // La de antes de un cambio no vale para las paradas de ahora.
    val path = road?.takeIf { it.first == ids }?.second.orEmpty()
    return remember(pins, path) { MapScene(pins, path = path, tour = true) }
}

/** El recorrido, en pequeño; al pulsarlo se abre entero. */
@Composable
internal fun TripMapCard(map: PinMap?, modifier: Modifier, onOpen: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(TRIP_MAP)
            .clip(SHAPE)
            .background(Night)
            .border(1.dp, Gold.copy(alpha = 0.45f), SHAPE),
    ) {
        if (map != null) MapFrame(map, Modifier.fillMaxSize().clearAndSetSemantics {})
        MapCredit(Modifier.align(Alignment.BottomEnd).padding(8.dp))
        Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(36.dp).background(Night.copy(alpha = 0.7f), CircleShape), Alignment.Center) {
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null, Modifier.size(20.dp), tint = Gold)
        }
        // Encima de todo: el dedo desplaza la lista o abre el mapa, no lo mueve.
        val label = stringResource(R.string.trips_map)
        Box(Modifier.matchParentSize().clickable(role = Role.Button, onClick = onOpen).semantics { contentDescription = label })
    }
}

/** El recorrido a pantalla completa: se mueve, y abajo va una ficha por parada. */
@Composable
internal fun TripMap(plan: ItineraryProposal, scene: MapScene, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val pins = scene.pins
    if (pins.isEmpty()) return
    val pager = rememberPagerState { pins.size }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CARD_HEIGHT + 24.dp
    Box(Modifier.fillMaxSize().background(Night)) {
        PlacesMap(
            scene,
            selected = pager.targetPage.coerceIn(pins.indices),
            room = with(density) { MapRoom(top.roundToPx(), bottom.roundToPx(), 44.dp.roundToPx()) },
            onSelect = { scope.launch { pager.reach(it) } },
            Modifier.fillMaxSize(),
        )
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
            MapCredit(Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 6.dp))
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp, key = { pins[it].place.id }) { page ->
                val pin = pins[page]
                val fact = if (pin.number != null) {
                    "${pin.number} · ${clock(plan.arrivals[pin.number - 1])} · ${shortDuration(plan.stays[pin.number - 1])}"
                } else {
                    val after = plan.mealAfter ?: 0
                    stringResource(R.string.trips_meal_at, clock(plan.arrivals[after] + plan.stays[after]))
                }
                PlaceCard(pin.place, fact, if (pin.food) Patina else Gold, pin.food) { opened = pin.place.id }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0.5f to Night.copy(alpha = 0.85f), 1f to Color.Transparent))
                .statusBarsPadding()
                .height(HEADER)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onBackground))
            Text(
                cityOf(plan) ?: plan.stops.first().name.trim(),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    pins.firstOrNull { it.place.id == opened }?.let { PlaceSheet(it.place, null) { opened = null } }
}

private val TRIP_MAP = 220.dp
private const val RETRY_MS = 15_000L
