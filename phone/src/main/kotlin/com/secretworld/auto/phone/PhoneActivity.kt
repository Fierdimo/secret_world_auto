package com.secretworld.auto.phone

import android.app.LocaleManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.secretworld.auto.feature.car.CarLaunch
import com.secretworld.auto.feature.car.CarSettings
import com.secretworld.auto.feature.voice.Gemma4Download
import java.util.Locale

/**
 * El móvil: la primera vez, la bienvenida ([Welcome]) deja listos los permisos y
 * Gemma 4, más cómodo aquí que en el coche. Después, los itinerarios guardados y,
 * detrás de un icono, los ajustes que obedece el coche ([Home]). Con Android Auto
 * conectado, abrirla la trae también a la pantalla del coche.
 */
class PhoneActivity : ComponentActivity() {

    private val plans: PlanModel by viewModels()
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
                    Home(plans, permitted = permits.complete, onAllow = { steps = missingPermits(permits).map { it.name } })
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
    }

    private companion object {
        const val FILE = "phone"
        const val WELCOMED = "welcomed"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Settings(permitted: Boolean, onAllow: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.trips_settings)) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            PhoneCard(permitted, onAllow)

            Section(R.string.settings_voice)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageChoice(context)
            Understanding(context)

            Section(R.string.settings_trip)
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
        }
    }
}

/** Cómo se usa en el coche o, si falta algún permiso, pedirlo. */
@Composable
internal fun PhoneCard(permitted: Boolean, onAllow: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(if (permitted) R.string.phone_ready else R.string.phone_location),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (!permitted) Button(onClick = onAllow) { Text(stringResource(R.string.phone_allow)) }
        }
    }
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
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

/** Los idiomas en que la app escucha sin manos: los de `locales_config.xml`. */
private val LANGUAGES = listOf("es", "en")
