package com.secretworld.auto.phone

import android.app.LocaleManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.secretworld.auto.feature.car.CarLaunch
import com.secretworld.auto.feature.car.PhoneVoice
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import java.util.Locale

/**
 * El móvil: la primera vez, la bienvenida ([Welcome]) deja listos los permisos y
 * Gemma 4, más cómodo aquí que en el coche. Después, los itinerarios guardados y,
 * detrás de un icono, los ajustes que obedece el coche ([Home]). Con Android Auto
 * conectado, abrirla la trae también a la pantalla del coche.
 */
class PhoneActivity : ComponentActivity() {

    private val plans: PlanModel by viewModels()
    private val voice by lazy { PhoneVoice.of(this) }
    private var permits by mutableStateOf(Permits(Permits.Location.NONE, mic = false))

    override fun onCreate(savedInstanceState: Bundle?) {
        // La app es siempre oscura: la hora y la batería, en claro.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        permits = Permits.of(this)
        val prefs = getSharedPreferences(FILE, MODE_PRIVATE)
        setContent {
            PhoneTheme {
                // Los pasos se deciden al empezar: si cambiaran al ir dando permisos, se saltarían páginas.
                var steps by rememberSaveable {
                    mutableStateOf(if (prefs.getBoolean(WELCOMED, false)) emptyList() else welcomeSteps(this, permits).map { it.name })
                }
                if (steps.isNotEmpty()) {
                    Welcome(
                        steps = steps.map(WelcomeStep::valueOf),
                        permits = permits,
                        refresh = { Permits.of(this).also { permits = it } },
                        onDone = {
                            prefs.edit { putBoolean(WELCOMED, true) }
                            steps = emptyList()
                        },
                    )
                } else {
                    val allow = { steps = missingPermits(permits).map { it.name } }
                    Box(Modifier.fillMaxSize()) {
                        Home(plans, permits, onAllow = allow, voice = voice)
                        MicMark(permits.mic, voice, onAllow = allow, modifier = Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Con Android Auto conectado, abrirla la trae también a la pantalla del
        // coche: es lo que pasa con «Hey Google, abre Secret World» en el viaje.
        // El teléfono no se esconde: los ajustes tienen que poder abrirse siempre.
        CarLaunch.bringToCar(this)
        permits = Permits.of(this)
        voice.resume()
    }

    override fun onPause() {
        voice.pause()
        super.onPause()
    }

    private companion object {
        const val FILE = "phone"
        const val WELCOMED = "welcomed"
    }
}

/** Lo de toda la app. Lo del coche está en su sección. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Settings(onBack: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.trips_settings)) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageChoice(context)
        }
    }
}

/**
 * El idioma de la app, el de Android: cambia a la vez las pantallas del coche,
 * la voz y lo que se narra. Solo los idiomas en que escucha sin manos.
 */
@Composable
private fun LanguageChoice(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val locales = context.getSystemService(LocaleManager::class.java)
    val chosen = locales.applicationLocales.takeUnless { it.isEmpty }?.get(0)?.language
    ListItem(headlineContent = { Text(stringResource(R.string.settings_language)) })
    Column(Modifier.selectableGroup()) {
        val options = listOf(null to stringResource(R.string.settings_language_phone)) +
            LANGUAGES.map { code -> code to nativeName(code) }
        options.forEach { (code, label) ->
            val selected = code == chosen
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { RadioButton(selected = selected, onClick = null) },
                modifier = Modifier.selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = {
                        // Android rehace la pantalla en el idioma nuevo; el coche lo
                        // toma al abrir Secret World la próxima vez.
                        locales.applicationLocales = code?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
                    },
                ),
            )
        }
    }
}

/** «Español», «English»: cada idioma en su propio idioma, para encontrarlo sin entender el actual. */
private fun nativeName(code: String): String {
    val locale = Locale.forLanguageTag(code)
    return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

/** Los idiomas en que la app escucha sin manos: los de `locales_config.xml`. */
private val LANGUAGES = listOf("es", "en")

/**
 * Si el móvil oye: un micrófono pequeño en la esquina que late mientras escucha
 * «Sícret», o tachado en gris si no hay permiso —tocarlo lo pide—. Mientras
 * carga la escucha, o con el coche conectado, no se ve.
 */
@Composable
private fun MicMark(allowed: Boolean, voice: PhoneVoice, onAllow: () -> Unit, modifier: Modifier = Modifier) {
    val listening by voice.listening.collectAsState()
    val place = modifier.statusBarsPadding().padding(top = 2.dp, end = 8.dp)
    if (!allowed) {
        Icon(
            painterResource(R.drawable.ic_mic_off),
            stringResource(R.string.mic_off),
            place.size(14.dp).clickable(onClick = onAllow),
            tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.4f),
        )
        return
    }
    if (!listening) return
    val pulse = rememberInfiniteTransition(label = "mic")
    val alpha by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "micAlpha",
    )
    Icon(
        painterResource(R.drawable.ic_mic),
        stringResource(R.string.mic_on),
        place.size(14.dp).graphicsLayer { this.alpha = alpha },
        tint = Gold,
    )
}
