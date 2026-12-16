package com.secretworld.auto.phone

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.secretworld.auto.core.data.City
import com.secretworld.auto.feature.car.CarSettings
import com.secretworld.auto.feature.voice.Gemma4Download
import java.util.Locale

@Composable
internal fun Section(title: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(title),
            Modifier.widthIn(max = MAX_WIDTH + EDGE * 2).fillMaxWidth().padding(horizontal = EDGE).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        content()
    }
}

/** La tarjeta de Secret World: borde dorado y, detrás, una foto oscurecida. */
@Composable
internal fun PhotoCard(modifier: Modifier, shade: Brush, onClick: () -> Unit, photo: @Composable () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(SHAPE).background(MaterialTheme.colorScheme.surfaceContainer).border(1.5.dp, Gold.copy(alpha = 0.6f), SHAPE).clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.matchParentSize()) {
            photo()
            Box(Modifier.fillMaxSize().background(shade))
        }
        content()
    }
}

@Composable
internal fun Disc(@DrawableRes icon: Int, color: Color, tint: Color) {
    Box(Modifier.size(44.dp).background(color, CircleShape).border(1.dp, Gold.copy(alpha = 0.45f), CircleShape), Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = tint)
    }
}

/** La cabecera de una sección: su foto, su nombre y la vuelta. */
@Composable
internal fun SectionHero(title: String, @DrawableRes photo: Int, scrolled: () -> Int, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        Box(Modifier.matchParentSize()) {
            OwnPhoto(photo, Modifier.fillMaxSize().graphicsLayer { translationY = scrolled() * 0.3f })
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Night.copy(alpha = 0.6f), 0.4f to Night.copy(alpha = 0.2f), 1f to Night)))
        }
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.height(HEADER).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack, IconButtonDefaults.iconButtonColors(containerColor = Night.copy(alpha = 0.62f), contentColor = MaterialTheme.colorScheme.onBackground))
            }
            Text(
                title,
                Modifier.padding(start = EDGE, end = EDGE, top = 52.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

// ---------------------------------------------------------------------- destinos

/** Ciudades para mirar sin escribir nada; cada una abre su mapa. */
@Composable
internal fun CitiesPage(onExplore: (City) -> Unit, onBack: () -> Unit) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SectionHero(stringResource(R.string.home_destinations), R.drawable.city_cartagena, { scroll.value }, onBack)
            Cities(Modifier.padding(top = 16.dp), onExplore)
        }
        StatusShade { scroll.value }
    }
}

/** A dónde: se escribe cualquier ciudad o se elige una de las que se enseñan. */
@Composable
internal fun SearchPage(model: PlanModel, onExplore: (City) -> Unit, onBack: () -> Unit) {
    val city = model.form.city
    LaunchedEffect(city) { city?.let(onExplore) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().height(HEADER).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            Text(
                stringResource(R.string.new_where),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.padding(horizontal = EDGE, vertical = 8.dp).widthIn(max = MAX_WIDTH)) { Where(model) }
            when (model.status) {
                PlanModel.Status.OFFLINE -> R.string.new_offline
                PlanModel.Status.NO_LOCATION -> R.string.new_no_location
                else -> R.string.edit_none.takeIf { model.form.query.trim().length >= 3 && city == null && !model.searching && model.suggestions.isEmpty() }
            }?.let {
                Text(
                    stringResource(it),
                    Modifier.padding(horizontal = EDGE, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (model.form.query.isBlank()) Section(R.string.home_destinations) { Cities(Modifier, onExplore) }
        }
    }
}

@Composable
private fun Cities(modifier: Modifier, onExplore: (City) -> Unit) {
    Column(modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
        Destination.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                pair.forEach { destination ->
                    val city = City(stringResource(destination.city), destination.country, destination.position)
                    DestinationCard(destination, city, Modifier.weight(1f)) { onExplore(city) }
                }
            }
        }
    }
}

@Composable
private fun DestinationCard(destination: Destination, city: City, modifier: Modifier, onClick: () -> Unit) {
    PhotoCard(modifier, CAPTION, onClick, photo = { DestinationPhoto(destination, Modifier.fillMaxSize()) }) {
        Column(Modifier.heightIn(min = 168.dp).padding(12.dp), verticalArrangement = Arrangement.Bottom) {
            Text(city.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(city.detail.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------- el coche

/** Todo lo del coche: cómo se usa, lo que necesita del teléfono y qué hace durante el viaje. */
@Composable
internal fun CarPage(permits: Permits, onAllow: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SectionHero(stringResource(R.string.home_car), R.drawable.photo_car, { scroll.value }, onBack)
            Text(
                stringResource(R.string.phone_ready),
                Modifier.widthIn(max = MAX_WIDTH + EDGE * 2).fillMaxWidth().padding(start = EDGE, end = EDGE, top = 4.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CarStatus(permits, onAllow)
            Section(R.string.settings_trip) {
                Column(Modifier.widthIn(max = MAX_WIDTH + EDGE * 2)) {
                    val passing by CarSettings.passingCues(context).collectAsState()
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_passing)) },
                        supportingContent = { Text(stringResource(R.string.settings_passing_detail)) },
                        trailingContent = { Switch(checked = passing, onCheckedChange = null) },
                        modifier = Modifier.toggleable(
                            value = passing,
                            role = Role.Switch,
                            onValueChange = { CarSettings.setPassingCues(context, it) },
                        ),
                    )
                    Understanding(context)
                }
            }
        }
        StatusShade { scroll.value }
    }
}

/** Lo que el coche necesita del teléfono, y si está. */
@Composable
private fun CarStatus(permits: Permits, onAllow: () -> Unit) {
    val context = LocalContext.current
    val model by remember { ModelDownload.state(context) }.collectAsState(null)
    Column(
        Modifier
            .padding(horizontal = EDGE)
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .clip(SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, Gold.copy(alpha = 0.28f), SHAPE)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Check(
            permits.location == Permits.Location.PRECISE,
            stringResource(R.string.welcome_location),
            stringResource(
                when (permits.location) {
                    Permits.Location.PRECISE -> R.string.welcome_allowed
                    Permits.Location.APPROXIMATE -> R.string.welcome_approximate
                    Permits.Location.NONE -> R.string.welcome_missing
                },
            ),
        )
        Check(permits.mic, stringResource(R.string.welcome_mic_name), stringResource(if (permits.mic) R.string.welcome_allowed else R.string.welcome_missing))
        model?.let { Check(it.kind == ModelDownload.Kind.INSTALLED, "Gemma 4", modelStatus(it)) }
        if (!permits.complete || permits.location != Permits.Location.PRECISE) {
            Button(onAllow, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.phone_allow), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Gemma 4: bajarlo, ver cómo va y, ya en el teléfono, usarlo o no. */
@Composable
private fun Understanding(context: Context) {
    val state by remember { ModelDownload.state(context) }.collectAsState(null)
    val model = state ?: return
    val on by CarSettings.understanding(context).collectAsState()
    val download = rememberDownload()
    val detail = when (model.kind) {
        ModelDownload.Kind.MISSING ->
            stringResource(R.string.settings_understanding_missing, Gemma4Download.sizeGb(Locale.getDefault()))
        ModelDownload.Kind.INSTALLED -> stringResource(R.string.settings_understanding_installed)
        else -> modelStatus(model)
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_understanding)) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(detail)
                if (model.kind == ModelDownload.Kind.DOWNLOADING) {
                    LinearProgressIndicator(progress = { model.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                // Sin wifi a mano, que decida quien paga los datos.
                if (model.kind == ModelDownload.Kind.WAITING) {
                    OutlinedButton(onClick = { ModelDownload.start(context, anyNetwork = true) }) { Text(stringResource(R.string.model_use_data)) }
                }
            }
        },
        trailingContent = {
            when (model.kind) {
                ModelDownload.Kind.INSTALLED -> Switch(checked = on, onCheckedChange = null)
                ModelDownload.Kind.MISSING -> OutlinedButton(onClick = download) { Text(stringResource(R.string.settings_download)) }
                ModelDownload.Kind.FAILED, ModelDownload.Kind.NO_SPACE ->
                    OutlinedButton(onClick = download) { Text(stringResource(R.string.settings_retry)) }
                ModelDownload.Kind.DOWNLOADING, ModelDownload.Kind.WAITING -> Unit
            }
        },
        modifier = if (model.kind == ModelDownload.Kind.INSTALLED) {
            Modifier.toggleable(value = on, role = Role.Switch, onValueChange = { CarSettings.setUnderstanding(context, it) })
        } else {
            Modifier
        },
    )
}

internal val EDGE = 16.dp
internal val GAP = 10.dp
internal val SHAPE = RoundedCornerShape(16.dp)
/** La letra sobre blanco o sobre dorado. */
internal val INK = Color(0xFF1B150A)
/** Deja ver la foto arriba y leer el título abajo. */
internal val CAPTION = Brush.verticalGradient(0f to Night.copy(alpha = 0.1f), 0.4f to Night.copy(alpha = 0.25f), 1f to Night.copy(alpha = 0.92f))
