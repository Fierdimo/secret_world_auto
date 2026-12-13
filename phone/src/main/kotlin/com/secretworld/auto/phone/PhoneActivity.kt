package com.secretworld.auto.phone

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.secretworld.auto.feature.car.CarLaunch
import com.secretworld.auto.feature.car.CarSettings
import com.secretworld.auto.feature.voice.Gemma4Download
import java.util.Locale

/**
 * El móvil: pide la ubicación y el micrófono, más cómodo aquí que en Android
 * Auto, y guarda los ajustes que obedece el coche. Con Android Auto conectado,
 * abrirla la trae también a la pantalla del coche.
 */
class PhoneActivity : ComponentActivity() {

    private var permitted by mutableStateOf(false)

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitted = hasPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PhoneTheme {
                Settings(
                    permitted = permitted,
                    onAllow = { askPermissions.launch(LOCATION + MIC) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Con Android Auto conectado, abrirla la trae también a la pantalla del
        // coche: es lo que pasa con «Hey Google, abre Secret World» en el viaje.
        // El teléfono no se esconde: los ajustes tienen que poder abrirse siempre.
        CarLaunch.bringToCar(this)
        permitted = hasPermissions()
    }

    private fun hasPermissions(): Boolean =
        LOCATION.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } &&
            MIC.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private companion object {
        val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val MIC = arrayOf(Manifest.permission.RECORD_AUDIO)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Settings(permitted: Boolean, onAllow: () -> Unit) {
    val context = LocalContext.current
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        stringResource(if (permitted) R.string.phone_ready else R.string.phone_location),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (!permitted) Button(onClick = onAllow) { Text(stringResource(R.string.phone_allow)) }
                }
            }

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
    val download by Gemma4Download.state(context).collectAsState()
    val on by CarSettings.understanding(context).collectAsState()
    val installed = download == Gemma4Download.State.Installed
    val detail = when (val d = download) {
        Gemma4Download.State.Missing ->
            stringResource(R.string.settings_understanding_missing, Gemma4Download.sizeGb(Locale.getDefault()))
        is Gemma4Download.State.Downloading -> stringResource(R.string.settings_understanding_downloading, d.percent)
        is Gemma4Download.State.Failed -> stringResource(R.string.settings_understanding_failed)
        Gemma4Download.State.Installed -> stringResource(R.string.settings_understanding_installed)
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_understanding)) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(detail)
                (download as? Gemma4Download.State.Downloading)?.let { d ->
                    LinearProgressIndicator(progress = { d.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        trailingContent = {
            when (download) {
                Gemma4Download.State.Installed -> Switch(checked = on, onCheckedChange = null)
                Gemma4Download.State.Missing -> OutlinedButton(onClick = { Gemma4Download.start(context) }) {
                    Text(stringResource(R.string.settings_download))
                }
                is Gemma4Download.State.Failed -> OutlinedButton(onClick = { Gemma4Download.start(context) }) {
                    Text(stringResource(R.string.settings_retry))
                }
                is Gemma4Download.State.Downloading -> Unit
            }
        },
        modifier = if (installed) {
            Modifier.toggleable(value = on, role = Role.Switch, onValueChange = { CarSettings.setUnderstanding(context, it) })
        } else {
            Modifier
        },
    )
}

@Composable
private fun PhoneTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** Los idiomas en que la app escucha sin manos: los de `locales_config.xml`. */
private val LANGUAGES = listOf("es", "en")
