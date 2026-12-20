package com.secretworld.auto.phone

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Company
import com.secretworld.auto.domain.Interest
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarPhotos
import com.secretworld.auto.feature.car.R as CarR
import java.util.Locale

/**
 * Un viaje nuevo: a dónde, cuánto tiempo y qué apetece. Lo propone Secret World
 * o se eligen las paradas a mano; las dos cosas acaban en el mismo sendero, que
 * se puede cambiar antes de guardarlo.
 */
@Composable
internal fun NewTrip(model: PlanModel, onDraft: () -> Unit, onOptions: () -> Unit, onBack: () -> Unit) {
    LaunchedEffect(model.draft) { if (model.draft != null) onDraft() }
    LaunchedEffect(model.status) { if (model.status == PlanModel.Status.READY) onOptions() }
    if (model.status == PlanModel.Status.PLANNING || model.status == PlanModel.Status.READY) {
        BackHandler { model.cancel() }
        Planning(model)
        return
    }
    val form = model.form
    var timing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            Text(
                stringResource(R.string.new_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Column(
            Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = MAX_WIDTH)
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column {
                Question(stringResource(R.string.new_where)) { Where(model) }
                AnimatedVisibility(form.city != null) {
                    // Al borrar la ciudad, la pregunta se va como estaba.
                    val city = remember { form.city }
                    Column(Modifier.padding(top = 28.dp)) {
                        Question(if (city?.detail == null) stringResource(R.string.new_first_here) else stringResource(R.string.new_first_time, city.name)) {
                            listOf(true to R.string.new_first_yes, false to R.string.new_first_no).forEach { (first, label) ->
                                val on = form.firstTime == first
                                Choice(stringResource(label), on) { model.change(form.copy(firstTime = if (on) null else first)) }
                            }
                        }
                    }
                }
            }
            Question(stringResource(R.string.new_with)) {
                Company.entries.forEach { company ->
                    val on = form.company == company
                    Choice(stringResource(nameOf(company)), on) { model.change(form.copy(company = if (on) null else company)) }
                }
                Choice(stringResource(R.string.new_easy), form.easy) { model.change(form.copy(easy = !form.easy)) }
            }
            Question(stringResource(CarR.string.car_how_long)) {
                HOURS.forEach { hours ->
                    Choice(pluralStringResource(CarR.plurals.car_hours, hours, hours), form.hours == hours) { model.change(form.copy(hours = hours)) }
                }
                Choice(stringResource(CarR.string.car_all_day), form.hours == null) { model.change(form.copy(hours = null)) }
            }
            Question(stringResource(CarR.string.car_what_you_like)) {
                Choice(stringResource(CarR.string.car_like_all), form.interests.isEmpty()) { model.change(form.copy(interests = emptySet())) }
                Interest.entries.forEach { interest ->
                    val on = interest in form.interests
                    Choice(stringResource(nameOf(interest)), on) {
                        model.change(form.copy(interests = if (on) form.interests - interest else form.interests + interest))
                    }
                }
            }
            StartPill(form.start) { timing = true }
        }
        // Eligiendo ciudad, el sitio es para las ciudades.
        if (model.suggestions.isEmpty()) Column(
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = MAX_WIDTH).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val problem = when (model.status) {
                PlanModel.Status.NOTHING -> R.string.new_nothing
                PlanModel.Status.EXHAUSTED -> R.string.options_no_more
                PlanModel.Status.OFFLINE -> R.string.new_offline
                PlanModel.Status.NO_LOCATION -> R.string.new_no_location
                else -> null
            }
            problem?.let {
                Text(
                    stringResource(it),
                    Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Button(model::suggest, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = form.city != null) {
                Text(stringResource(R.string.new_propose), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(model::byHand, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = form.city != null) {
                Text(stringResource(R.string.new_by_hand), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    if (timing) {
        StartDialog(form.start, onDismiss = { timing = false }) {
            timing = false
            model.change(form.copy(start = it))
        }
    }
}

/** La ciudad, escrita o elegida de lo que se va encontrando; o donde se está. */
@Composable
internal fun Where(model: PlanModel, focused: Boolean = true) {
    val form = model.form
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    // Sin ciudad elegida, se viene a escribirla.
    LaunchedEffect(Unit) { if (focused && model.form.query.isEmpty()) field.requestFocus() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = form.query,
            onValueChange = model::type,
            modifier = Modifier.fillMaxWidth().focusRequester(field),
            label = { Text(stringResource(R.string.new_city)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_place), contentDescription = null) },
            trailingIcon = if (form.city == null) null else ({ Icon(painterResource(R.drawable.ic_done), contentDescription = null, tint = Gold) }),
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions {
                model.suggestions.firstOrNull()?.let(model::pick)
                focus.clearFocus()
            },
        )
        model.suggestions.forEach { city ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        model.pick(city)
                        focus.clearFocus()
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(city.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                city.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (model.searching && model.suggestions.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        if (form.query.isEmpty() && model.canLocate) {
            val here = stringResource(R.string.new_here)
            Choice(here, selected = false) {
                focus.clearFocus()
                model.here(here)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Question(title: String, answers: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) { answers() }
    }
}

@Composable
internal fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.titleSmall) },
        // Se ve de 40; para el dedo, Material le deja 48.
        modifier = Modifier.heightIn(min = 40.dp),
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            labelColor = MaterialTheme.colorScheme.onBackground,
            selectedContainerColor = Gold,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/** Mientras se busca: la cerradura en medio, con la ciudad detrás, y debajo cómo va. */
@Composable
private fun Planning(model: PlanModel) {
    val city = model.form.city
    val search = model.search
    val done = model.status == PlanModel.Status.READY
    // Cuánto falta no se sabe. Avanza cada vez más despacio hacia el final de cada paso, y solo lo pasa al cumplirse.
    val progress = remember { Animatable(0f) }
    val step = if (done) 1f else if (search.places > 0) 0.92f else 0.55f
    LaunchedEffect(step) { progress.animateTo(step, tween(if (done) 220 else 12_000, easing = LinearOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding(), Alignment.Center) {
        val lock = minOf(maxHeight * 0.46f, 360.dp)
        Column(
            Modifier.fillMaxWidth().padding(bottom = maxHeight * 0.04f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Keyhole({ PEEKING }, 0.dp, Modifier.fillMaxWidth().height(lock)) {
                Glow()
                val known = remember(city) { city?.let { c -> Destination.entries.firstOrNull { it.position.distanceTo(c.position) < NEAR_M } } }
                if (known != null) DestinationPhoto(known, Modifier.fillMaxSize()) else search.photo?.let { FoundPhoto(it) }
            }
            Text(
                if (city?.detail == null) stringResource(R.string.new_planning_here) else stringResource(R.string.new_planning, city.name),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 28.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            LinearProgressIndicator(
                progress = { progress.value },
                Modifier.padding(top = 20.dp).width(240.dp).height(6.dp),
                color = Gold,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                if (search.places == 0) stringResource(R.string.new_gathering) else pluralStringResource(R.plurals.new_found, search.places, search.places),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Pedido de viva voz, mientras se arma: lo mismo que al pedirlo tocando —la
 * cerradura, la ciudad detrás y cómo va—, para que se vea que se está pensando.
 */
@Composable
internal fun VoicePlanning(area: String?, position: Coordinates?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    // Cuánto falta no se sabe: avanza cada vez más despacio y no llega hasta tenerlo.
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(0.92f, tween(25_000, easing = LinearOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding(), Alignment.Center) {
        val lock = minOf(maxHeight * 0.46f, 360.dp)
        Column(
            Modifier.fillMaxWidth().padding(bottom = maxHeight * 0.04f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Keyhole({ PEEKING }, 0.dp, Modifier.fillMaxWidth().height(lock)) {
                Glow()
                val known = remember(position) { position?.let { at -> Destination.entries.firstOrNull { it.position.distanceTo(at) < NEAR_M } } }
                if (known != null) DestinationPhoto(known, Modifier.fillMaxSize())
            }
            Text(
                if (area == null) stringResource(R.string.new_planning_here) else stringResource(R.string.new_planning, area),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 28.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            LinearProgressIndicator(
                progress = { progress.value },
                Modifier.padding(top = 20.dp).width(240.dp).height(6.dp),
                color = Gold,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                stringResource(R.string.new_gathering),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 14.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** La foto de algo que ya se ha encontrado; hasta que llega, se ve la luz. */
@Composable
private fun FoundPhoto(place: Place) {
    val context = LocalContext.current
    val photo by produceState<Bitmap?>(null, place.id) {
        value = CarPhotos.get(context).load(place, VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH, FOUND_PHOTO_PX)
    }
    val shown by animateFloatAsState(if (photo != null) 1f else 0f, tween(500), label = "encontrado")
    photo?.let { Image(remember(it) { it.asImageBitmap() }, contentDescription = null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }, contentScale = ContentScale.Crop) }
}

/** La luz que sale de la cerradura cuando aún no hay viaje detrás. */
@Composable
internal fun Glow() {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFF6CF7A), Color(0xFF8A5F1C), Night))))
}

private fun nameOf(company: Company): Int = when (company) {
    Company.SOLO -> R.string.new_with_solo
    Company.COUPLE -> R.string.new_with_couple
    Company.CHILDREN -> R.string.new_with_children
    Company.FRIENDS -> R.string.new_with_friends
}

private fun nameOf(interest: Interest): Int = when (interest) {
    Interest.HISTORY -> CarR.string.car_like_history
    Interest.ART -> CarR.string.car_like_art
    Interest.RELIGION -> CarR.string.car_like_religion
    Interest.NATURE -> CarR.string.car_like_nature
    Interest.CITY -> CarR.string.car_like_city
}

private val HOURS = listOf(2, 3, 4, 6)
/** Una ciudad de las que llevan foto en la app, aunque se haya buscado escribiéndola. */
private const val NEAR_M = 12_000.0
private const val FOUND_PHOTO_PX = 900
