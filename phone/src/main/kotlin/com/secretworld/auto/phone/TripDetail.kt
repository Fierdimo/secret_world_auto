package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.ItineraryDesigner
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.R as CarR
import com.secretworld.auto.feature.car.shortDuration
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Dentro: la foto a todo lo ancho y, debajo, el sendero de parada en parada. Se
 * cambia ahí mismo, sin modo de edición: tocar una parada, arrastrarla o añadir
 * otra. Uno guardado se guarda solo; uno nuevo, con el botón de abajo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripDetail(
    trip: SavedItinerary,
    model: PlanModel,
    cover: Place?,
    stage: Dp,
    onDelete: () -> Unit,
    onKeep: () -> Unit,
    onBack: () -> Unit,
) {
    val draft = trip.id == DRAFT
    // Mientras se arrastra una parada, el orden es el del dedo; al soltarla se guarda.
    var moving by remember { mutableStateOf<ItineraryProposal?>(null) }
    LaunchedEffect(trip) { moving = null }
    LaunchedEffect(trip.proposal.stops.map { it.id }.toSet()) { model.reading.learn(trip.proposal.stops) }
    val plan = moving ?: trip.proposal
    var stopOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var mealOpen by rememberSaveable { mutableStateOf(false) }
    // Uno a mano empieza eligiendo.
    var adding by rememberSaveable { mutableStateOf(plan.stops.isEmpty()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var timing by rememberSaveable { mutableStateOf(false) }
    var entered by rememberSaveable { mutableStateOf(false) }
    var mapOpen by rememberSaveable { mutableStateOf(false) }
    // El guardado, no el que se arrastra: la ruta se pide al soltar.
    val scene = rememberTripScene(trip.proposal, model)
    val aperture = remember { Animatable(if (entered) OPEN else if (draft) PEEKING else CLOSED) }
    LaunchedEffect(Unit) {
        aperture.animateTo(OPEN, tween(if (draft) 620 else 900, easing = FastOutSlowInEasing))
        entered = true
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val scroll = rememberLazyListState()
    val order = rememberReorderableLazyListState(scroll) { from, to ->
        val now = moving ?: trip.proposal
        val stop = now.stops.firstOrNull { it.id == from.key } ?: return@rememberReorderableLazyListState
        val target = now.stops.indexOfFirst { it.id == to.key }
        if (target >= 0) moving = ItineraryDesigner.startingAt(ItineraryDesigner.moved(now, stop, target), now.startMinute)
    }
    // Una propuesta sin tocar se puede dejar sin más: sigue entre las demás.
    val leave = { if (draft && plan.stops.isNotEmpty() && model.touched) deleting = true else onBack() }
    BackHandler(onBack = leave)
    // Con la cerradura ya abierta, que cargar el mapa no la frene. Aquí, y no en la lista: al subirla no se pierde.
    val map = if (entered && scene.pins.isNotEmpty()) {
        val room = with(LocalDensity.current) { MapRoom(0, 0, 34.dp.roundToPx()) }
        rememberPinMap(scene, null, room, null)
    } else {
        null
    }
    // Lo de debajo entra de uno en uno mientras se abre.
    fun Modifier.entering(order: Int) = graphicsLayer {
        val t = ((aperture.value - PEEKING) * 1.6f - order * 0.12f).coerceIn(0f, 1f)
        alpha = t
        translationY = (1f - t) * 28.dp.toPx()
    }
    // Con el mapa encima, lo de debajo no se lee en voz alta.
    Box(Modifier.fillMaxSize().then(if (mapOpen) Modifier.clearAndSetSemantics {} else Modifier)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            scroll,
            contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (draft) 112.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "foto") {
                Box(Modifier.fillMaxWidth().height(stage).clipToBounds()) {
                    Keyhole({ aperture.value }, top, Modifier.fillMaxSize()) {
                        if (cover == null) Glow() else Photo(
                            cover,
                            STAGE_PHOTO_PX,
                            Modifier.fillMaxSize().graphicsLayer {
                                // Al subir la lista, la foto se queda un poco atrás.
                                if (scroll.firstVisibleItemIndex == 0) translationY = scroll.firstVisibleItemScrollOffset * 0.4f
                            },
                        )
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .graphicsLayer { alpha = (aperture.value - PEEKING).coerceIn(0f, 1f) }
                            .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Night.copy(alpha = 0.82f), 1f to Night))
                            .padding(start = 24.dp, end = 24.dp, top = 96.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CityName(plan)
                        Text(
                            plan.name.ifEmpty { model.form.query },
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (plan.stops.isNotEmpty()) Text(summary(plan), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (scene.pins.isNotEmpty()) {
                item(key = "mapa") {
                    TripMapCard(map, Modifier.entering(0).widthIn(max = MAX_WIDTH).padding(start = 24.dp, end = 24.dp, top = 12.dp)) { mapOpen = true }
                }
            }
            item(key = "inicio") {
                StartPill(plan.startMinute, Modifier.entering(0).widthIn(max = MAX_WIDTH).padding(horizontal = 24.dp, vertical = 12.dp)) { timing = true }
            }
            val meal = plan.mealAfter?.takeIf { it in plan.stops.indices }
            val rows = plan.stops.size + if (meal != null) 1 else 0
            plan.stops.forEachIndexed { index, stop ->
                // Detrás de la comida, una más abajo en el sendero.
                val row = if (meal != null && index > meal) index + 1 else index
                item(key = stop.id) {
                    ReorderableItem(order, key = stop.id) { dragging ->
                        StopRow(
                            index + 1, stop, model.reading.fact(stop), plan.arrivals[index], plan.stays[index], Trail(row, rows),
                            Modifier.entering(row + 1).graphicsLayer {
                                val scale = if (dragging) 1.03f else 1f
                                scaleX = scale
                                scaleY = scale
                            },
                            onClick = { stopOpen = stop.id },
                            handle = if (plan.stops.size < 2) null else Modifier.draggableHandle(
                                onDragStopped = { moving?.let { moved -> model.edit(trip.id) { moved } } },
                            ),
                        )
                    }
                }
                if (index == meal) {
                    item(key = "comida") {
                        MealRow(plan.meal?.place, plan.arrivals[index] + plan.stays[index], Trail(row + 1, rows), Modifier.entering(row + 2)) { mealOpen = true }
                    }
                }
            }
            plan.stops.firstOrNull { it.isFromWikipedia && model.reading.fact(it) != null }?.let { stop ->
                item(key = "wikipedia") {
                    Box(Modifier.entering(rows + 1).widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) { WikipediaCredit(stop) }
                }
            }
            item(key = "añadir") {
                FlowRow(
                    Modifier.entering(rows + 1).widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AddButton(R.drawable.ic_place, CarR.string.car_add_stop, Gold) { adding = true }
                    if (plan.mealAfter == null && plan.stops.isNotEmpty()) {
                        AddButton(R.drawable.ic_food, R.string.edit_add_meal, Patina) { model.edit(trip.id, ItineraryDesigner::withLunch) }
                    }
                }
            }
        }
        if (draft && plan.stops.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = (aperture.value - PEEKING).coerceIn(0f, 1f) }
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Night))
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 12.dp),
                Alignment.Center,
            ) {
                Button(onKeep, Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().heightIn(min = 50.dp)) {
                    Text(stringResource(R.string.edit_save), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        // La hora y la batería se leen también sobre una foto clara o con la lista subida.
        Box(
            Modifier
                .fillMaxWidth()
                .height(top)
                .graphicsLayer { alpha = (aperture.value - PEEKING).coerceIn(0f, 1f) }
                // Con la foto ya arriba del todo, opaco: las filas no se mezclan con la flecha.
                .background(
                    if (scroll.firstVisibleItemIndex > 0) Brush.verticalGradient(0.75f to Night, 1f to Color.Transparent)
                    else Brush.verticalGradient(listOf(Night.copy(alpha = 0.75f), Color.Transparent)),
                ),
        )
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val glass = IconButtonDefaults.iconButtonColors(containerColor = Night.copy(alpha = 0.62f), contentColor = MaterialTheme.colorScheme.onBackground)
            BackButton(leave, glass)
            if (!draft) {
                IconButton(onClick = { deleting = true }, colors = glass) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.trips_delete))
                }
            }
        }
    }
    AnimatedVisibility(mapOpen, enter = fadeIn(tween(260)), exit = fadeOut(tween(160))) {
        TripMap(trip.proposal, scene) { mapOpen = false }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(if (draft) R.string.edit_discard_title else R.string.trips_delete_title)) },
            text = if (draft) null else ({ Text(stringResource(R.string.trips_delete_body)) }),
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onDelete()
                }) { Text(stringResource(if (draft) R.string.edit_discard else R.string.trips_delete_yes), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.trips_cancel)) } },
        )
    }
    if (timing) {
        StartDialog(plan.startMinute, onDismiss = { timing = false }) {
            timing = false
            model.start(trip.id, it)
        }
    }
    val opened = plan.stops.indexOfFirst { it.id == stopOpen }
    if (opened >= 0) {
        val stop = plan.stops[opened]
        StopSheet(
            stop,
            stay = plan.stays[opened],
            first = opened == 0,
            last = opened == plan.stops.lastIndex,
            onStay = { minutes -> model.edit(trip.id) { ItineraryDesigner.staying(it, stop, minutes) } },
            onMove = { by -> model.edit(trip.id) { p -> ItineraryDesigner.moved(p, p.stops.first { it.id == stop.id }, opened + by) } },
            onRemove = {
                stopOpen = null
                model.edit(trip.id) { p -> ItineraryDesigner.without(p, p.stops.first { it.id == stop.id }) }
            },
            onDismiss = { stopOpen = null },
        )
    }
    if (mealOpen && plan.mealAfter != null) {
        MealSheet(
            plan,
            onPick = { place ->
                mealOpen = false
                model.edit(trip.id) { p -> p.meal?.options?.firstOrNull { it.id == place.id }?.let { ItineraryDesigner.eatingAt(p, it) } ?: p }
            },
            onRemove = {
                mealOpen = false
                model.edit(trip.id, ItineraryDesigner::withoutMeal)
            },
            onDismiss = { mealOpen = false },
        )
    }
    if (adding) {
        AddSheet(
            model,
            plan,
            onToggle = { place ->
                model.edit(trip.id) { p ->
                    val there = p.stops.firstOrNull { it.id == place.id }
                    when {
                        there == null -> ItineraryDesigner.appended(p, place)
                        // Uno guardado no se puede quedar sin paradas: para eso está borrarlo.
                        p.stops.size > 1 || draft -> ItineraryDesigner.without(p, there)
                        else -> p
                    }
                }
            },
            onDismiss = {
                adding = false
                if (draft && plan.stops.isEmpty()) onBack()
            },
        )
    }
}

@Composable
private fun AddButton(@DrawableRes icon: Int, label: Int, color: Color, onClick: () -> Unit) {
    OutlinedButton(
        onClick,
        Modifier.heightIn(min = 48.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
        Text(stringResource(label), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
    }
}

/** El puesto de una fila en el sendero, que va de lado a lado. */
private class Trail(val row: Int, val rows: Int) {
    val x: Dp get() = if (row % 2 == 0) 40.dp else 68.dp
}

/** Una parada: su número y su foto, cuándo se llega, cuándo se va y lo que se queda uno. */
@Composable
private fun StopRow(number: Int, stop: Place, fact: String?, arrival: Int, stay: Int, trail: Trail, modifier: Modifier, onClick: () -> Unit, handle: Modifier?) = TrailRow(
    trail,
    modifier,
    onClick,
    handle,
    color = Gold,
    medal = {
        Photo(stop, ROW_PHOTO_PX, Modifier.fillMaxSize().clip(CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).size(28.dp).background(Gold, CircleShape).border(2.dp, Night, CircleShape), Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
        }
    },
    title = stop.name.trim(),
    times = "${clock(arrival)} · ${shortDuration(stay)}",
    detail = fact,
)

/** Dónde se come, en su sitio del recorrido; sin sitio elegido, solo la hora. */
@Composable
private fun MealRow(food: Place?, minute: Int, trail: Trail, modifier: Modifier, onClick: () -> Unit) {
    val at = clock(minute)
    TrailRow(
        trail,
        modifier,
        onClick,
        handle = null,
        color = Patina,
        medal = {
            Box(Modifier.fillMaxSize().background(Color(0xFF16231F), CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_food), contentDescription = null, Modifier.size(30.dp), tint = Patina)
            }
        },
        title = food?.name?.trim() ?: stringResource(R.string.trips_meal),
        times = if (food != null) stringResource(R.string.trips_meal_at, at) else at,
        detail = food?.address,
    )
}

/** Una fila del sendero: la línea llega de la anterior, pasa por su medalla y sigue a la siguiente. */
@Composable
private fun TrailRow(
    trail: Trail,
    modifier: Modifier,
    onClick: () -> Unit,
    /** Por dónde se arrastra, si se puede. */
    handle: Modifier?,
    color: Color,
    medal: @Composable BoxScope.() -> Unit,
    title: String,
    times: String,
    detail: String? = null,
) {
    // Al reordenar, la medalla pasa al otro lado del sendero.
    val at by animateDpAsState(trail.x, label = "lado")
    Row(
        modifier
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp)
            .drawBehind {
                val x = at.toPx()
                // Entre dos filas, siempre a medio camino: así casan sin saber una de la otra.
                val edge = 54.dp.toPx()
                val mid = size.height / 2
                val path = Path()
                if (trail.row > 0) {
                    path.moveTo(edge, 0f)
                    path.quadraticTo(x, mid * 0.35f, x, mid)
                } else {
                    path.moveTo(x, mid)
                }
                if (trail.row < trail.rows - 1) path.quadraticTo(x, mid * 1.65f, edge, size.height)
                drawPath(path, Gold.copy(alpha = 0.8f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashes()))
            }
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(108.dp)) {
            Box(
                Modifier.padding(start = at - MEDAL / 2).size(MEDAL).background(Night, CircleShape).border(2.dp, color, CircleShape).padding(5.dp),
                content = medal,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(times, style = MaterialTheme.typography.titleSmall, color = color)
            // El dato de una parada llega cuando Gemma la ha leído: que la fila crezca sin saltar.
            AnimatedVisibility(detail != null) {
                Text(detail.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Con TalkBack se mueve desde la ficha de la parada, que tiene botones.
        handle?.let { Icon(painterResource(R.drawable.ic_drag), contentDescription = null, it.size(44.dp).padding(10.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
