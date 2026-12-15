package com.secretworld.auto.phone

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

/** El dorado del icono, sobre fondo oscuro. */
internal val Gold = Color(0xFFE8B04B)

/** El verdín del bronce viejo: lo que no es una parada, como la comida. */
internal val Patina = Color(0xFF7FB0A5)

/** El negro cálido del icono. */
internal val Night = Color(0xFF0D0B07)

/**
 * Los colores del icono: dorado sobre un negro cálido. Siempre de noche, también
 * con el teléfono en claro: es la cara de Secret World, en el móvil y en el coche.
 */
private val Colors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF221A08),
    primaryContainer = Color(0xFF4A3812),
    onPrimaryContainer = Color(0xFFF6CF7A),
    secondary = Patina,
    secondaryContainer = Color(0xFF3A2C14),
    onSecondaryContainer = Color(0xFFF6CF7A),
    tertiaryContainer = Color(0xFF4A3812),
    onTertiaryContainer = Color(0xFFF6CF7A),
    background = Night,
    onBackground = Color(0xFFF5EEDF),
    surface = Night,
    onSurface = Color(0xFFF5EEDF),
    surfaceVariant = Color(0xFF2B251A),
    onSurfaceVariant = Color(0xFFC9BFAB),
    surfaceContainerLowest = Night,
    surfaceContainerLow = Color(0xFF16130C),
    surfaceContainer = Color(0xFF1A160F),
    surfaceContainerHigh = Color(0xFF211C13),
    surfaceContainerHighest = Color(0xFF2B251A),
    outline = Color(0xFF94896F),
    outlineVariant = Color(0xFF4A4230),
)

/** Romana de inscripción, como la letra grabada en los monumentos: para los nombres y los títulos. */
private val Carved = FontFamily(Font(R.font.marcellus))

private val Type = Typography().run {
    fun TextStyle.carved() = copy(fontFamily = Carved)
    copy(
        displaySmall = displaySmall.carved(),
        headlineLarge = headlineLarge.carved(),
        headlineMedium = headlineMedium.carved(),
        headlineSmall = headlineSmall.carved(),
        titleLarge = titleLarge.carved(),
    )
}

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
