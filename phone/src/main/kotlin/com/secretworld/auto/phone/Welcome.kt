package com.secretworld.auto.phone

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.secretworld.auto.feature.voice.Gemma4Download
import java.util.Locale

/** Lo que falta por dar, mirado en el sistema: puede cambiar desde los ajustes de Android. */
internal data class Permits(val location: Location, val mic: Boolean) {

    /** Con la aproximada se sabe la ciudad, pero no que se pasa por delante de un sitio ni que se llegó. */
    enum class Location { NONE, APPROXIMATE, PRECISE }

    val complete: Boolean get() = location != Location.NONE && mic

    companion object {
        fun of(context: Context): Permits {
            fun has(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
            return Permits(
                location = when {
                    has(Manifest.permission.ACCESS_FINE_LOCATION) -> Location.PRECISE
                    has(Manifest.permission.ACCESS_COARSE_LOCATION) -> Location.APPROXIMATE
                    else -> Location.NONE
                },
                mic = has(Manifest.permission.RECORD_AUDIO),
            )
        }
    }
}

internal enum class WelcomeStep { HELLO, LOCATION, MIC, MODEL, READY }

/** Los pasos que hacen falta: lo que ya está dado o bajado no se vuelve a pedir. */
internal fun welcomeSteps(context: Context, permits: Permits): List<WelcomeStep> = buildList {
    add(WelcomeStep.HELLO)
    addAll(missingPermits(permits))
    if (Gemma4Download.state(context).value != Gemma4Download.State.Installed) add(WelcomeStep.MODEL)
    add(WelcomeStep.READY)
}

internal fun missingPermits(permits: Permits): List<WelcomeStep> = buildList {
    if (permits.location != Permits.Location.PRECISE) add(WelcomeStep.LOCATION)
    if (!permits.mic) add(WelcomeStep.MIC)
}

/**
 * La bienvenida: deja listo en casa lo que el coche va a necesitar —ubicación,
 * micrófono y, si se quiere, Gemma 4—, de uno en uno y diciendo para qué es cada
 * cosa antes de que Android lo pregunte. Nada es obligatorio para seguir.
 */
@Composable
internal fun Welcome(steps: List<WelcomeStep>, permits: Permits, refresh: () -> Permits, onDone: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val next: () -> Unit = { if (index >= steps.lastIndex) onDone() else index += 1 }
    BackHandler(enabled = index > 0) { index-- }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (steps.size > 1) Progress(index, steps.size)
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(320)) { way * it / 5 } + fadeIn(tween(320)))
                        .togetherWith(slideOutHorizontally(tween(180)) { -way * it / 8 } + fadeOut(tween(140)))
                },
                modifier = Modifier.weight(1f),
                label = "paso",
            ) { at ->
                when (steps[at.coerceIn(steps.indices)]) {
                    WelcomeStep.HELLO -> Hello(next)
                    WelcomeStep.LOCATION -> LocationStep(permits, refresh, next)
                    WelcomeStep.MIC -> MicStep(permits, refresh, next)
                    WelcomeStep.MODEL -> ModelStep(next)
                    WelcomeStep.READY -> Ready(permits, next)
                }
            }
        }
    }
}

@Composable
private fun Progress(index: Int, count: Int) {
    val label = stringResource(R.string.welcome_step, index + 1, count)
    Row(
        Modifier
            .widthIn(max = READING_WIDTH)
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { i ->
            val done by animateFloatAsState(if (i <= index) 1f else 0f, tween(320), label = "avance")
            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(done).height(4.dp).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
private fun Hello(next: () -> Unit) = StepPage(
    hero = { Hero { Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.fillMaxSize()) } },
    title = stringResource(R.string.welcome_title),
    body = stringResource(R.string.welcome_body),
    primary = stringResource(R.string.welcome_start) to next,
)

@Composable
private fun LocationStep(permits: Permits, refresh: () -> Permits, next: () -> Unit) {
    val ask = rememberAsk(
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        granted = { refresh().location == Permits.Location.PRECISE },
        next = next,
    )
    val precise = permits.location == Permits.Location.PRECISE
    val approximate = permits.location == Permits.Location.APPROXIMATE
    StepPage(
        hero = { IconHero(R.drawable.ic_place) },
        title = stringResource(R.string.welcome_location),
        body = stringResource(
            when {
                approximate -> R.string.welcome_location_approximate
                ask.blocked && !precise -> R.string.welcome_location_blocked
                else -> R.string.welcome_location_body
            },
        ),
        primary = when {
            precise -> stringResource(R.string.welcome_next) to next
            ask.blocked -> stringResource(R.string.welcome_open_settings) to ask.request
            else -> stringResource(if (approximate) R.string.welcome_location_precise else R.string.welcome_location_allow) to ask.request
        },
        secondary = if (precise) null else stringResource(R.string.welcome_later) to next,
    )
}

@Composable
private fun MicStep(permits: Permits, refresh: () -> Permits, next: () -> Unit) {
    val ask = rememberAsk(arrayOf(Manifest.permission.RECORD_AUDIO), granted = { refresh().mic }, next = next)
    StepPage(
        hero = { IconHero(R.drawable.ic_mic) },
        title = stringResource(R.string.welcome_mic),
        body = stringResource(if (ask.blocked && !permits.mic) R.string.welcome_mic_blocked else R.string.welcome_mic_body),
        primary = when {
            permits.mic -> stringResource(R.string.welcome_next) to next
            ask.blocked -> stringResource(R.string.welcome_open_settings) to ask.request
            else -> stringResource(R.string.welcome_mic_allow) to ask.request
        },
        secondary = if (permits.mic) null else stringResource(R.string.welcome_later) to next,
    )
}

@Composable
private fun ModelStep(next: () -> Unit) {
    val context = LocalContext.current
    val state by remember { ModelDownload.state(context) }.collectAsState(null)
    val download = rememberDownload(then = next)
    val pending = when (state?.kind) {
        null, ModelDownload.Kind.MISSING, ModelDownload.Kind.FAILED, ModelDownload.Kind.NO_SPACE -> true
        else -> false
    }
    StepPage(
        hero = { IconHero(R.drawable.ic_spark) },
        title = stringResource(R.string.welcome_model),
        body = stringResource(R.string.welcome_model_body, Gemma4Download.sizeGb(Locale.getDefault())),
        primary = if (pending) stringResource(R.string.settings_download) to download else stringResource(R.string.welcome_next) to next,
        secondary = if (pending) stringResource(R.string.welcome_later) to next else null,
    )
}

@Composable
private fun Ready(permits: Permits, next: () -> Unit) {
    val context = LocalContext.current
    val model by remember { ModelDownload.state(context) }.collectAsState(null)
    StepPage(
        hero = { IconHero(R.drawable.ic_car) },
        title = stringResource(if (permits.complete) R.string.welcome_ready else R.string.welcome_almost),
        body = stringResource(R.string.phone_ready),
        primary = stringResource(R.string.welcome_finish) to next,
    ) {
        Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Check(
                permits.location != Permits.Location.NONE,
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
        }
    }
}

@Composable
internal fun modelStatus(state: ModelDownload.State): String = when (state.kind) {
    ModelDownload.Kind.MISSING -> stringResource(R.string.model_missing)
    ModelDownload.Kind.DOWNLOADING -> stringResource(R.string.settings_understanding_downloading, state.percent)
    ModelDownload.Kind.WAITING -> stringResource(R.string.model_waiting)
    ModelDownload.Kind.NO_SPACE -> stringResource(R.string.model_no_space, Gemma4Download.sizeGb(Locale.getDefault()))
    ModelDownload.Kind.FAILED -> stringResource(R.string.settings_understanding_failed)
    ModelDownload.Kind.INSTALLED -> stringResource(R.string.model_installed)
}

@Composable
private fun Check(done: Boolean, name: String, status: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        Icon(painterResource(if (done) R.drawable.ic_done else R.drawable.ic_pending), contentDescription = null, tint = tint)
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

// --- Las piezas ---

/** Una página: lo que cuenta, que se desplaza si la letra es grande, y los botones, siempre a la vista. */
@Composable
private fun StepPage(
    hero: @Composable () -> Unit,
    title: String,
    body: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
    extra: @Composable () -> Unit = {},
) {
    Column(Modifier.widthIn(max = READING_WIDTH).fillMaxSize().padding(horizontal = 28.dp)) {
        // Centrado si cabe; si no, se desplaza.
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                hero()
                Spacer(Modifier.height(36.dp))
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                extra()
            }
        }
        Button(onClick = primary.second, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(primary.first, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        // El hueco se queda aunque no haya segundo botón: el primero no salta de sitio.
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            secondary?.let { (label, act) ->
                TextButton(onClick = act, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** El disco oscuro con brillo dorado del icono, también en claro: es la cara de la app. */
@Composable
private fun Hero(content: @Composable () -> Unit) {
    Box(
        Modifier.size(208.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF3A2C14), Color(0xFF191409), Color(0xFF0A0906)))),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun IconHero(@DrawableRes icon: Int) = Hero {
    Canvas(Modifier.fillMaxSize()) {
        // Los anillos del radar, como en el icono.
        val line = Stroke(1.5.dp.toPx())
        drawCircle(Gold.copy(alpha = 0.33f), radius = size.minDimension * 0.41f, style = line)
        drawCircle(Gold.copy(alpha = 0.22f), radius = size.minDimension * 0.30f, style = line)
    }
    Icon(painterResource(icon), contentDescription = null, Modifier.size(76.dp), tint = Gold)
}

/**
 * Pedir un permiso. [blocked]: preguntarlo no sirve, y [request] abre los ajustes.
 * Porque Android ya no lo pregunta, o porque se cerró el diálogo sin contestar:
 * si otra app dibuja algo encima —en los Honor, su asistente de voz, un solo
 * píxel—, Android no hace caso a sus botones y solo queda salir con «atrás».
 */
private class Ask(val blocked: Boolean, val request: () -> Unit)

@Composable
private fun rememberAsk(permissions: Array<String>, granted: () -> Boolean, next: () -> Unit): Ask {
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (granted()) next() else blocked = activity != null && permissions.none(activity::shouldShowRequestPermissionRationale)
    }
    return Ask(blocked) { if (blocked) activity?.openSettings() else launcher.launch(permissions) }
}

private fun Activity.openSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

/**
 * Empezar la descarga. Android pide permiso para enseñar el aviso con la barra;
 * se diga lo que se diga, se descarga.
 */
@Composable
internal fun rememberDownload(then: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val start = {
        ModelDownload.start(context)
        then()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
    return {
        val ask = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (ask) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
    }
}

/** En una tableta o en horizontal, la lectura no se estira de lado a lado. */
private val READING_WIDTH = 480.dp
