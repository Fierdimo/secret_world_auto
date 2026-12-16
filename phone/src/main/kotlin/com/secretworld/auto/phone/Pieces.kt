package com.secretworld.auto.phone

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.secretworld.auto.domain.ItineraryProposal
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarPhotos
import com.secretworld.auto.feature.car.shortDuration
import java.util.Calendar
import java.util.Locale
import com.secretworld.auto.feature.car.R as CarR

/** A qué hora se empieza; tocarla la cambia. */
@Composable
internal fun StartPill(minute: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .border(1.dp, Gold.copy(alpha = 0.45f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_clock), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.trips_start), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(clock(minute), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StartDialog(minute: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minute / 60 % 24, minute % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.trips_start)) },
        text = { TimePicker(state, Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.trips_accept)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.trips_cancel)) } },
    )
}

internal fun DrawScope.dashes() = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))

@Composable
internal fun BackButton(onBack: () -> Unit, colors: IconButtonColors = IconButtonDefaults.iconButtonColors()) {
    IconButton(onClick = onBack, colors = colors) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.trips_back)) }
}

/** La foto del sitio, de la misma caché que el coche; mientras llega, o si no hay, un icono. */
@Composable
internal fun Photo(place: Place, sizePx: Int, modifier: Modifier) {
    val context = LocalContext.current
    val photo by produceState<Bitmap?>(null, place.id, sizePx) {
        val language = VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH
        value = CarPhotos.get(context).load(place, language, sizePx)
    }
    val shown by animateFloatAsState(if (photo != null) 1f else 0f, tween(260), label = "foto")
    Box(modifier) {
        IconTile(R.drawable.ic_place, Modifier.fillMaxSize())
        photo?.let {
            Image(
                remember(it) { it.asImageBitmap() },
                contentDescription = null,
                Modifier.fillMaxSize().graphicsLayer { alpha = shown },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** El fondo oscuro con brillo dorado del icono de la app. */
@Composable
internal fun IconTile(@DrawableRes icon: Int, modifier: Modifier) {
    Box(
        modifier.background(Brush.radialGradient(listOf(Color(0xFF3A2C14), Color(0xFF191409)))),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), contentDescription = null, Modifier.size(30.dp), tint = Gold) }
}

@Composable
internal fun summary(plan: ItineraryProposal): String =
    stopCount(plan) + " · " + shortDuration(plan.minutes)

@Composable
internal fun stopCount(plan: ItineraryProposal): String = pluralStringResource(CarR.plurals.car_stops, plan.stops.size, plan.stops.size)

/** La ciudad del viaje: la de la mayoría de sus paradas. */
internal fun cityOf(plan: ItineraryProposal): String? =
    // Del coche llega «Barrio (Ciudad)»: aquí, la ciudad.
    plan.stops.mapNotNull { it.city }.map { it.substringAfter('(').substringBefore(')').trim() }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/** Sobre el nombre de la primera parada. */
@Composable
internal fun CityName(plan: ItineraryProposal) {
    Text(cityOf(plan) ?: return, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Lo de Wikipedia es CC BY-SA: donde se lee su texto, se dice. */
@Composable
internal fun WikipediaCredit(place: Place) {
    if (place.isFromWikipedia && !place.summary.isNullOrBlank()) {
        Text(stringResource(R.string.place_wikipedia), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }
}

/** La hora, como la enseña el teléfono: con 12 o con 24 horas. */
@Composable
internal fun clock(minute: Int): String {
    val context = LocalContext.current
    return remember(minute) {
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minute / 60 % 24)
            set(Calendar.MINUTE, minute % 60)
        }
        DateFormat.getTimeFormat(context).format(time.time)
    }
}

internal const val STAGE_PHOTO_PX = 1600

/** Lo que ocupa la cerradura, del alto de la pantalla. */
internal const val STAGE = 0.48f
internal val HEADER = 64.dp
internal val MEDAL = 80.dp
internal const val ROW_PHOTO_PX = 256

/** En una tableta o en horizontal, no se estira de lado a lado. */
internal val MAX_WIDTH = 640.dp
