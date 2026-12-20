package com.secretworld.auto.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.secretworld.auto.core.data.City
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.distanceText
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Lo que hay cerca, o en una ciudad, en el mapa: se llega viendo toda la
 * distancia elegida, cada lugar con su foto en un círculo, como en el coche, y
 * juntos los que se taparían. Abajo, sus fichas, de la más cercana a la más
 * lejana. Tocar una foto trae su ficha; un grupo, lo acerca. Cada ficha se puede
 * añadir a un itinerario.
 */
@Composable
internal fun ExploreMap(
    model: PlanModel,
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    onCreate: (City) -> Unit,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    onShowing: (List<Place>, Place?, Coordinates?) -> Unit = { _, _, _ -> },
) {
    BackHandler(onBack = onBack)
    val now = model.around
    val city = model.exploring
    val here = stringResource(R.string.new_here)
    var measuring by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Night)) {
        if (now is PlanModel.Around.Found) Found(now, model, trips, covers, onOpen, onShowing) else Waiting(now) { model.explore(city) }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0.75f to Night.copy(alpha = 0.9f), 1f to Color.Transparent))
                .statusBarsPadding()
                .height(HEADER)
                .padding(start = 12.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onBackground))
            Text(
                city?.name ?: stringResource(R.string.near_title),
                Modifier.weight(1f).semantics { heading() },
                // Con la letra grande, más pequeño antes que cortado.
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (now is PlanModel.Around.Found) {
                IconButton({ onCreate(city ?: City(here, null, now.center)) }) {
                    Icon(painterResource(R.drawable.ic_route_add), stringResource(R.string.new_create), Modifier.size(26.dp), tint = Gold)
                }
            }
            Reach(model.radiusKm, looking = now is PlanModel.Around.Found && now.more) { measuring = true }
        }
    }
    if (measuring) {
        ReachSheet(model.radiusKm, onDismiss = { measuring = false }) {
            measuring = false
            model.reach(it)
        }
    }
}

/** Hasta dónde se mira; tocarlo lo cambia. @param looking si aún llegan sitios. */
@Composable
private fun Reach(km: Int, looking: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.near_reach) + ": " + reachText(km) + if (looking) ". " + stringResource(R.string.near_looking) else ""
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(Night.copy(alpha = 0.82f))
            .border(1.dp, Gold.copy(alpha = 0.6f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (looking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(painterResource(R.drawable.ic_reach), contentDescription = null, Modifier.size(18.dp), tint = Gold)
        Text(reachText(km), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReachSheet(km: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.near_reach), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanModel.RADII_KM.forEach { Choice(reachText(it), it == km) { onPick(it) } }
            }
        }
    }
}

private fun reachText(km: Int) = "$km km"

/** Buscando, o por qué no hay nada. */
@Composable
private fun Waiting(now: PlanModel.Around, retry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text = when (now) {
            PlanModel.Around.NoLocation -> R.string.new_no_location
            PlanModel.Around.Offline -> R.string.new_offline
            PlanModel.Around.Nothing -> R.string.near_none
            else -> R.string.near_looking
        }
        if (now == PlanModel.Around.Looking) CircularProgressIndicator()
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        if (now != PlanModel.Around.Looking) TextButton(retry) { Text(stringResource(R.string.settings_retry), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Found(
    found: PlanModel.Around.Found,
    model: PlanModel,
    trips: List<SavedItinerary>,
    covers: Map<String, Place>,
    onOpen: (String) -> Unit,
    onShowing: (List<Place>, Place?, Coordinates?) -> Unit,
) {
    val places = found.places
    // Al llegar más sitios cambian los puestos: si ya ha elegido uno, sigue en él; si no, en el más cercano.
    val pager = remember(places) { PagerState(places.indexOfFirst { it.id == model.chosen }.coerceAtLeast(0)) { places.size } }
    LaunchedEffect(pager) {
        snapshotFlow { pager.targetPage }.drop(1).collect { model.chosen = places.getOrNull(it)?.id }
    }
    val scope = rememberCoroutineScope()
    // Lo que se ve, para la voz: «agrega este» es el de la ficha de delante.
    LaunchedEffect(places, pager.targetPage) { onShowing(places, places.getOrNull(pager.targetPage), found.center) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    val planned = remember(trips) { trips.flatMapTo(HashSet()) { trip -> trip.proposal.stops.map { it.id } } }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CARD_HEIGHT + 24.dp
    val me = found.center.takeIf { found.here }
    val scene = remember(found) { MapScene(places.map { MapPin(it) }, me, area = MapArea(found.center, found.km, found.best)) }
    Box(Modifier.fillMaxSize()) {
        PlacesMap(
            scene,
            selected = pager.targetPage.coerceIn(places.indices),
            room = with(density) { MapRoom(top.roundToPx(), bottom.roundToPx(), 16.dp.roundToPx()) },
            onSelect = { scope.launch { pager.reach(it) } },
            Modifier.fillMaxSize(),
        )
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
            MapCredit(Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 6.dp))
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp, key = { places[it].id }) { page ->
                val place = places[page]
                val away = distanceText(found.center.distanceTo(place.position))
                Box {
                    PlaceCard(place, if (found.here) away else stringResource(R.string.near_from_center, away)) { opened = place.id }
                    AddBadge(place.id in planned, Modifier.align(Alignment.BottomStart).padding(start = CARD_PICTURE - 34.dp)) { adding = place.id }
                }
            }
        }
    }
    places.firstOrNull { it.id == opened }?.let { place ->
        PlaceSheet(place, me, onAdd = {
            opened = null
            adding = place.id
        }) { opened = null }
    }
    places.firstOrNull { it.id == adding }?.let { place ->
        TripsSheet(
            place, trips, covers, model,
            onOpen = {
                adding = null
                model.chosen = place.id
                onOpen(it)
            },
            onDismiss = { adding = null },
        )
    }
}

/** En la esquina de la foto: añadirlo a un itinerario, o que ya va en alguno. */
@Composable
private fun AddBadge(added: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.near_add)
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            },
        Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (added) Night else Gold).border(2.dp, if (added) Gold else Night, CircleShape),
            Alignment.Center,
        ) {
            if (added) Icon(painterResource(R.drawable.ic_done), contentDescription = null, Modifier.size(36.dp), tint = Gold)
            else Text("+", style = MaterialTheme.typography.titleLarge, color = Night)
        }
    }
}

/** Hasta una ficha. De lejos, directamente: no se pasan veinte por delante. */
internal suspend fun PagerState.reach(page: Int) {
    if (abs(page - currentPage) > 3) scrollToPage(page) else animateScrollToPage(page)
}

/**
 * La ficha de un lugar: su foto, un dato —a cuánto está, a qué hora se llega— y
 * cómo empieza su historia.
 */
@Composable
internal fun PlaceCard(place: Place, fact: String?, color: Color = Gold, food: Boolean = false, tile: Int? = if (food) R.drawable.ic_food else null, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(CARD_HEIGHT)
            .clip(CARD_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.5.dp, color.copy(alpha = 0.6f), CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val picture = Modifier.fillMaxHeight().aspectRatio(0.86f).clip(RoundedCornerShape(12.dp))
        if (tile != null) IconTile(tile, picture) else Photo(place, CARD_PX, picture)
        Column(Modifier.weight(1f).padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            fact?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = color) }
            Text(place.name.trim(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            (place.summary?.takeIf { it.isNotBlank() } ?: place.address?.takeIf { tile != null })?.let {
                Text(it.trim(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaceSheet(place: Place, me: Coordinates?, onAdd: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Photo(place, STAGE_PHOTO_PX, Modifier.fillMaxWidth().aspectRatio(1.6f).clip(CARD_SHAPE))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(place.name.trim(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                me?.let { Text(distanceText(it.distanceTo(place.position)), style = MaterialTheme.typography.titleSmall, color = Gold) }
            }
            place.summary?.takeIf { it.isNotBlank() }?.let { Text(it.trim(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            WikipediaCredit(place)
            val wide = Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().heightIn(min = 50.dp)
            val go = @Composable { Text(stringResource(R.string.near_directions), style = MaterialTheme.typography.titleMedium) }
            if (onAdd == null) {
                Button({ directions(context, place) }, wide) { go() }
            } else {
                Button(onAdd, wide) { Text(stringResource(R.string.near_add), style = MaterialTheme.typography.titleMedium) }
                OutlinedButton({ directions(context, place) }, wide) { go() }
            }
        }
    }
}

/** En la app de mapas que tenga el teléfono. */
private fun directions(context: Context, place: Place) {
    val at = "${place.position.latitude},${place.position.longitude}"
    val uri = "geo:$at?q=$at(${android.net.Uri.encode(place.name.trim())})".toUri()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.openstreetmap.org/directions?to=$at".toUri()))
    }
}

internal val CARD_HEIGHT = 148.dp
/** Hasta dónde llega la foto en la ficha: su margen y su ancho. */
private val CARD_PICTURE = 10.dp + (CARD_HEIGHT - 20.dp) * 0.86f
private val CARD_SHAPE = RoundedCornerShape(18.dp)
private const val CARD_PX = 512
