package com.secretworld.auto.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.SavedItinerary
import com.secretworld.auto.feature.car.distanceText
import com.secretworld.auto.feature.car.shortDuration
import java.text.Normalizer
import com.secretworld.auto.feature.car.R as CarR

/** Una parada: qué es, cuánto se queda uno, en qué puesto va y quitarla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StopSheet(
    stop: Place,
    stay: Int,
    first: Boolean,
    last: Boolean,
    onStay: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Photo(stop, ROW_PHOTO_PX, Modifier.size(88.dp).clip(CircleShape))
                Text(stop.name.trim(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            }
            stop.summary?.takeIf { it.isNotBlank() }?.let {
                Text(it.trim(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            WikipediaCredit(stop)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.edit_stay), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                // De cuarto en cuarto de hora, y en cuartos redondos.
                Step("−", stringResource(R.string.edit_less), enabled = stay > STEP) { onStay(((stay - 1) / STEP * STEP).coerceAtLeast(STEP)) }
                Text(
                    shortDuration(stay),
                    Modifier.heightIn(min = 24.dp).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleLarge,
                    color = Gold,
                    textAlign = TextAlign.Center,
                )
                Step("+", stringResource(R.string.edit_more), enabled = stay < MAX_STAY) { onStay((stay / STEP + 1) * STEP) }
            }
            if (!(first && last)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ onMove(-1) }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !first) { Text(stringResource(R.string.edit_before)) }
                    OutlinedButton({ onMove(1) }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !last) { Text(stringResource(R.string.edit_after)) }
                }
                TextButton(onRemove, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.edit_remove), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Step(sign: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = label }, enabled = enabled) {
        Text(sign, style = MaterialTheme.typography.headlineSmall)
    }
}

/** Dónde comer: las opciones cerca de la parada, o no parar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealSheet(plan: ItineraryProposal, onPick: (Place) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val stop = plan.mealAfter?.let(plan.stops::getOrNull) ?: return
    val options = plan.meal?.options.orEmpty()
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                stringResource(CarR.string.car_pick_food),
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            if (options.isEmpty()) {
                Text(stringResource(CarR.string.car_no_food), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
            }
            options.forEachIndexed { index, place ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = index == 0, role = Role.RadioButton) { onPick(place) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(place.name.trim(), style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(distanceText(stop.position.distanceTo(place.position)), place.address).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (index == 0) Icon(painterResource(R.drawable.ic_done), contentDescription = null, tint = Patina)
                }
            }
            TextButton(onRemove, Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.edit_remove_meal), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Qué añadir: lo de alrededor, del más cercano al más lejano, o cualquier sitio por su nombre. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSheet(model: PlanModel, plan: ItineraryProposal, onToggle: (Place) -> Unit, onDismiss: () -> Unit) {
    // Alrededor de donde empezó: añadir una parada no reordena la lista bajo el dedo.
    val center = remember { plan.stops.firstOrNull()?.position ?: plan.from } ?: return
    LaunchedEffect(Unit) { model.lookAround(center) }
    var query by rememberSaveable { mutableStateOf("") }
    val chosen = plan.stops.mapTo(HashSet()) { it.id }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    model.lookFor(it, center)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                label = { Text(stringResource(R.string.edit_search)) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
            val known = model.candidates
            val wanted = plain(query)
            val matching = remember(known, wanted) { known.orEmpty().filter { wanted.isEmpty() || wanted in plain(it.name) }.take(MAX_SHOWN) }
            val shown = remember(matching, model.extra) {
                val names = matching.mapTo(HashSet()) { plain(it.name) }
                // «Catedral de…» y «Cattedrale di…» en el mismo punto son la misma.
                matching + model.extra.filter { found ->
                    plain(found.name) !in names && matching.none { it.position.distanceTo(found.position) < SAME_PLACE_M }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
                when {
                    shown.isNotEmpty() -> LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        items(shown, key = { it.id }) { place ->
                            Candidate(place, place.name, listOfNotNull(distanceText(center.distanceTo(place.position)), place.address).joinToString(" · "), place.id in chosen) { onToggle(place) }
                        }
                    }
                    known == null -> CircularProgressIndicator(Modifier.padding(48.dp))
                    else -> Text(stringResource(R.string.edit_none), Modifier.padding(48.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Button(onDismiss, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 50.dp)) {
                Text(stringResource(R.string.edit_done), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * En qué itinerario va un sitio del mapa: uno nuevo o los guardados, primero los
 * de por ahí. Tocar uno lo añade, y otra vez lo quita; sin salir del mapa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripsSheet(place: Place, trips: List<SavedItinerary>, covers: Map<String, Place>, model: PlanModel, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    // Cambiar uno lo sube en los guardados; aquí el orden se queda, para que no se mueva bajo el dedo.
    val order = rememberSaveable {
        val (near, far) = trips.partition { trip -> trip.proposal.stops.any { it.position.distanceTo(place.position) < SAME_TRIP_M } }
        ArrayList((near + far).map { it.id })
    }
    var fresh by rememberSaveable { mutableStateOf<String?>(null) }
    var touched by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = trips.sortedBy { trip -> order.indexOf(trip.id) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(stringResource(R.string.near_add), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(place.name.trim(), style = MaterialTheme.typography.titleSmall, color = Gold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                // Con el recién creado a la vista, otro sería el mismo repetido.
                if (fresh == null) item(key = "nuevo") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                fresh = model.startWith(place)
                                touched = fresh
                            }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(R.drawable.ic_route, Modifier.size(60.dp).clip(CircleShape))
                        Text(stringResource(R.string.new_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Plus()
                    }
                }
                items(shown, key = { it.id }) { trip ->
                    val stops = trip.proposal.stops
                    val added = stops.any { it.id == place.id }
                    Candidate(
                        covers[trip.id] ?: stops.first(),
                        stops.first().name,
                        listOfNotNull(cityOf(trip.proposal), stopCount(trip.proposal)).joinToString(" · "),
                        added,
                    ) {
                        // Deshacer el que se acaba de crear es no crearlo.
                        if (added && stops.size == 1 && trip.id == fresh) {
                            model.store.delete(trip.id)
                            fresh = null
                            touched = null
                        } else {
                            model.toggle(trip.id, place)
                            touched = trip.id
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                touched?.takeIf { id -> trips.any { it.id == id } }?.let { id ->
                    OutlinedButton({ onOpen(id) }, Modifier.weight(1f).heightIn(min = 50.dp)) {
                        Text(stringResource(R.string.near_open_trip), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                }
                Button(onDismiss, Modifier.weight(1f).heightIn(min = 50.dp)) {
                    Text(stringResource(R.string.edit_done), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun Plus() = Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), Alignment.Center) {
    Text("+", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge, color = Gold)
}

@Composable
private fun Candidate(place: Place, title: String, detail: String, added: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(added, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Photo(place, ROW_PHOTO_PX, Modifier.size(60.dp).clip(CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title.trim(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (added) {
            Icon(painterResource(R.drawable.ic_done), contentDescription = null, Modifier.size(36.dp), tint = Gold)
        } else {
            Plus()
        }
    }
}

/** Sin acentos ni mayúsculas: «cafe» encuentra «Café». */
private fun plain(text: String): String =
    Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

private const val STEP = 15
private const val MAX_STAY = 240
private const val MAX_SHOWN = 300
private const val SAME_PLACE_M = 60.0
/** Hasta aquí, un sitio cabe en el mismo viaje. */
private const val SAME_TRIP_M = 50_000.0
