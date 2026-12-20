package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secretworld.auto.domain.PlaceFacts
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarCompanion
import com.secretworld.auto.feature.car.PhoneVoice
import com.secretworld.auto.feature.car.distanceText
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Lo buscado de viva voz —«hoteles en Bocagrande»—, en el mapa: numerados como
 * se dijeron, y abajo sus fichas. Cerca, a cuánto está cada uno; en otra zona,
 * lo que se sabe de él, como en el coche. Se va al cerrar la búsqueda.
 */
@Composable
internal fun FoundMap(voice: PhoneVoice, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val found by voice.found.collectAsState()
    // Cerrada de viva voz o con otra orden: no queda nada que ver.
    LaunchedEffect(found == null) { if (found == null) onBack() }
    val now = found ?: return
    Box(Modifier.fillMaxSize().background(Night)) {
        if (now.results.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { if (now.searching) CircularProgressIndicator() }
        } else {
            Results(now, voice)
        }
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
                now.title,
                Modifier.weight(1f).semantics { heading() },
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (now.searching && now.results.isNotEmpty()) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Gold)
        }
    }
}

@Composable
private fun Results(found: CarCompanion.Found, voice: PhoneVoice) {
    val places = found.results
    val pager = remember(places) { PagerState { places.size } }
    val scope = rememberCoroutineScope()
    // «Agrega este»: el de la ficha de delante.
    LaunchedEffect(places, pager.targetPage) { voice.showing(places, places.getOrNull(pager.targetPage), places.firstOrNull()?.position) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CARD_HEIGHT + 24.dp
    val here = voice.here
    val language = remember { VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH }
    // Como se dijeron: «el segundo» es el 2 del mapa.
    val scene = remember(places, found.elsewhere) {
        MapScene(places.mapIndexed { index, place -> MapPin(place, number = index + 1) }, me = here.takeUnless { found.elsewhere })
    }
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
                // En otra zona la distancia al coche no dice nada: lo que se sabe de él.
                val fact = if (found.elsewhere) {
                    PlaceFacts.describe(place, language).joinToString(" · ").ifEmpty { null }
                } else {
                    distanceText(here.distanceTo(place.position))
                }
                PlaceCard(place, listOfNotNull("${page + 1}", fact).joinToString(" · "), tile = R.drawable.ic_place) { opened = place.id }
            }
        }
    }
    places.firstOrNull { it.id == opened }?.let { place ->
        PlaceSheet(place, here.takeUnless { found.elsewhere }) { opened = null }
    }
}
