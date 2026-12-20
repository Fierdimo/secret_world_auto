package com.secretworld.auto.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.secretworld.auto.feature.car.PhoneVoice

/**
 * Los recorridos que arma la voz —«un itinerario de cinco horas»—, para verlos
 * mientras se oyen: numerados como se dicen, y se elige diciéndolo o tocando.
 */
@Composable
internal fun VoiceRoutes(voice: PhoneVoice, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val routes by voice.routes.collectAsState()
    // Cerrados de viva voz («no, déjalo»): no queda nada que ver.
    LaunchedEffect(routes == null) { if (routes == null) onBack() }
    val shown = routes ?: return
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
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(GAP),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            shown.all.forEachIndexed { index, route ->
                val plan = route.item.proposal
                SpokenRouteCard(route.anchor, plan, plan.title ?: route.anchor.name, index + 1) { voice.pickRoute(index) }
            }
            when {
                shown.exhausted -> Text(
                    stringResource(R.string.options_no_more),
                    Modifier.widthIn(max = MAX_WIDTH).padding(horizontal = 24.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                else -> OutlinedButton(
                    voice::moreRoutes,
                    Modifier.padding(horizontal = EDGE).widthIn(max = MAX_WIDTH).fillMaxWidth().heightIn(min = 50.dp),
                    enabled = !shown.searching,
                    colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = Gold),
                ) {
                    if (shown.searching) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), color = Gold, strokeWidth = 2.dp)
                    Text(stringResource(if (shown.searching) R.string.options_renewing else R.string.options_more), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
