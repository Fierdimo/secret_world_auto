package com.secretworld.auto.phone

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.Experience
import com.secretworld.auto.domain.Theme
import com.secretworld.auto.feature.car.routeTitle
import com.secretworld.auto.feature.car.shortDuration

/**
 * Lo que se propone para la ciudad: varios recorridos, cada uno con su idea. El
 * que se elige se abre por su cerradura; si ninguno convence, hay más.
 */
@Composable
internal fun OptionsPage(model: PlanModel, onPick: () -> Unit, onBack: () -> Unit) {
    val options = model.options ?: return
    // Los que se ven se apagan mientras llegan los que los sustituyen.
    val lit = animateFloatAsState(if (model.renewing) 0.35f else 1f, tween(260), label = "luz")
    val scroll = rememberSaveable(options.round, saver = ScrollState.Saver) { ScrollState(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            Text(
                stringResource(R.string.options_title),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        AnimatedContent(
            options,
            Modifier.weight(1f),
            transitionSpec = { (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 12 }) togetherWith fadeOut(tween(140)) },
            contentKey = { it.round },
            label = "recorridos",
        ) { shown ->
            Column(
                Modifier.fillMaxSize().verticalScroll(if (shown.round == options.round) scroll else rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(GAP),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                shown.all.forEach { option ->
                    val title = routeTitle(LocalContext.current, option)
                    OptionCard(option.experience, title, model.reading.fact(option.experience.anchor), Modifier.graphicsLayer { alpha = lit.value }, enabled = !model.renewing) {
                        model.choose(option, title)
                        onPick()
                    }
                }
                shown.all.map { it.experience.anchor }.firstOrNull { it.isFromWikipedia && model.reading.fact(it) != null }?.let { WikipediaCredit(it) }
                if (model.exhausted) {
                    Text(
                        stringResource(R.string.options_no_more),
                        Modifier.widthIn(max = MAX_WIDTH).padding(horizontal = 24.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    OutlinedButton(
                        model::suggestMore,
                        Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth().heightIn(min = 50.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        enabled = !model.renewing,
                        colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = Gold),
                    ) {
                        if (model.renewing) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), color = Gold, strokeWidth = 2.dp)
                        Text(stringResource(if (model.renewing) R.string.options_renewing else R.string.options_more), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { model.seen() }
    LaunchedEffect(options.round) { model.study() }
}

@Composable
private fun OptionCard(experience: Experience, title: String, fact: String?, modifier: Modifier, enabled: Boolean, onOpen: () -> Unit) {
    val plan = experience.proposal
    PhotoCard(
        modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth(), SHADE, { if (enabled) onOpen() },
        photo = { Photo(experience.anchor, OPTION_PHOTO_PX, Modifier.fillMaxSize()) },
    ) {
        // Todas igual de altas, también cuando llega el dato: lo que no son letras, más sus seis líneas con la letra que se use.
        val height = 104.dp + with(LocalDensity.current) { LINES.fold(0.dp) { sum, line -> sum + line.toDp() } }
        Column(Modifier.height(height).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    shortDuration(plan.minutes),
                    Modifier.background(Night.copy(alpha = 0.72f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                RouteShape(plan.stops, Modifier.size(56.dp).background(Night.copy(alpha = 0.6f), CircleShape))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Fitting(title, 2, MaterialTheme.typography.headlineMedium, MaterialTheme.colorScheme.onBackground)
                // El dato del sitio de la foto dice más que la idea en general, cuando se sabe.
                AnimatedContent(fact ?: stringResource(hookOf(experience.theme)), transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(140)) }, label = "dato") {
                    Fitting(it, 2, MaterialTheme.typography.bodyLarge, Gold)
                }
                Text(
                    plan.stops.joinToString(" · ") { it.name.trim() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Un recorrido propuesto de viva voz: como las de arriba, con su número —«el
 * segundo» es el 2— en lugar del dato del sitio.
 */
@Composable
internal fun SpokenRouteCard(anchor: Place, plan: ItineraryProposal, title: String, number: Int, onOpen: () -> Unit) {
    PhotoCard(
        Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth(), SHADE, onOpen,
        photo = { Photo(anchor, OPTION_PHOTO_PX, Modifier.fillMaxSize()) },
    ) {
        Column(Modifier.height(SPOKEN_HEIGHT).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "$number · " + shortDuration(plan.minutes),
                    Modifier.background(Night.copy(alpha = 0.72f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                RouteShape(plan.stops, Modifier.size(56.dp).background(Night.copy(alpha = 0.6f), CircleShape))
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Fitting(title, 2, MaterialTheme.typography.headlineMedium, MaterialTheme.colorScheme.onBackground)
                Text(
                    plan.stops.joinToString(" · ") { it.name.trim() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val SPOKEN_HEIGHT = 220.dp

/** Un texto que cabe en sus líneas: si es largo, con la letra algo más pequeña. */
@Composable
private fun Fitting(text: String, lines: Int, style: TextStyle, color: Color) {
    Text(
        text, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
    )
}

private fun hookOf(theme: Theme): Int = when (theme) {
    Theme.ESSENTIAL -> R.string.hook_essential
    Theme.ICON -> R.string.hook_icon
    Theme.SECRET -> R.string.hook_secret
    Theme.QUARTER -> R.string.hook_quarter
    Theme.ART -> R.string.hook_art
    Theme.SACRED -> R.string.hook_sacred
    Theme.GREEN -> R.string.hook_green
    Theme.POWER -> R.string.hook_power
    Theme.MYSTERY -> R.string.hook_mystery
    Theme.LOCAL -> R.string.hook_local
}

/** Más oscura que la de las demás tarjetas: aquí hay tres textos sobre la foto. */
private val SHADE = Brush.verticalGradient(0f to Night.copy(alpha = 0.1f), 0.28f to Night.copy(alpha = 0.3f), 0.55f to Night.copy(alpha = 0.78f), 1f to Night.copy(alpha = 0.96f))
/** Dos líneas de título, dos del dato y dos de paradas. Sueltas: Android agranda menos lo que ya es grande, y sumadas no crecerían. */
private val LINES = listOf(28.sp, 28.sp, 22.sp, 22.sp, 18.sp, 18.sp)
private const val OPTION_PHOTO_PX = 1080
