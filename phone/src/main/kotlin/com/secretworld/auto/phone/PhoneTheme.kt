package com.secretworld.auto.phone

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** El dorado del icono, sobre fondo oscuro. */
internal val Gold = Color(0xFFE8B04B)

/** Los colores de Secret World: los mismos que en Pleos, con las superficies que usa el móvil. */
private val Dark = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF221A08),
    primaryContainer = Color(0xFF4A3812),
    onPrimaryContainer = Color(0xFFF6CF7A),
    secondary = Color(0xFF7FB0A5),
    background = Color(0xFF101112),
    onBackground = Color(0xFFF2F2F0),
    surface = Color(0xFF101112),
    onSurface = Color(0xFFF2F2F0),
    surfaceVariant = Color(0xFF272A2D),
    onSurfaceVariant = Color(0xFFC3C6C8),
    surfaceContainer = Color(0xFF1B1D1F),
    surfaceContainerHigh = Color(0xFF222527),
    surfaceContainerHighest = Color(0xFF272A2D),
    outline = Color(0xFF8A9094),
    outlineVariant = Color(0xFF44494D),
)

private val Light = lightColorScheme(
    primary = Color(0xFF8B600E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF7E3B8),
    onPrimaryContainer = Color(0xFF3A2805),
    secondary = Color(0xFF2F6459),
    background = Color(0xFFFBFAF7),
    onBackground = Color(0xFF17181A),
    surface = Color(0xFFFBFAF7),
    onSurface = Color(0xFF17181A),
    surfaceVariant = Color(0xFFEDEAE3),
    onSurfaceVariant = Color(0xFF4A4E52),
    surfaceContainer = Color(0xFFF3F0EA),
    surfaceContainerHigh = Color(0xFFEFECE5),
    surfaceContainerHighest = Color(0xFFEDEAE3),
    outline = Color(0xFF7A7870),
    outlineVariant = Color(0xFFC6C3BC),
)

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
