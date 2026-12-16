package com.secretworld.auto.phone

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** El dorado del icono, sobre fondo oscuro. */
internal val Gold = Color(0xFFE8B04B)

/** El verdín del bronce viejo: lo que no es una parada, como la comida. */
internal val Patina = Color(0xFF7FB0A5)

/** El negro cálido del icono. */
internal val Night = Color(0xFF0D0B07)

/** El dorado macizo de la app de Secret World, con su brillo. */
internal val GoldFill = Brush.linearGradient(listOf(Color(0xFFDDB143), Color(0xFFFFE084), Color(0xFFDFAF3E)))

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

/**
 * La letra del propio teléfono, como la app de Secret World: títulos muy gruesos
 * y tamaños de móvil. Se lee entre 13 y 16, y ningún título pasa de 26.
 */
private val Type = Typography().run {
    fun TextStyle.sized(size: Int, line: Int, weight: FontWeight) =
        copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    copy(
        displaySmall = displaySmall.sized(26, 32, FontWeight.ExtraBold),
        headlineLarge = headlineLarge.sized(24, 30, FontWeight.ExtraBold),
        headlineMedium = headlineMedium.sized(22, 28, FontWeight.ExtraBold),
        headlineSmall = headlineSmall.sized(18, 24, FontWeight.ExtraBold),
        titleLarge = titleLarge.sized(16, 22, FontWeight.Bold),
        titleMedium = titleMedium.sized(15, 20, FontWeight.Bold),
        titleSmall = titleSmall.sized(14, 20, FontWeight.Bold),
        bodyLarge = bodyLarge.sized(15, 22, FontWeight.Normal),
        bodyMedium = bodyMedium.sized(13, 18, FontWeight.Normal),
        bodySmall = bodySmall.sized(12, 16, FontWeight.Normal),
        labelLarge = labelLarge.sized(14, 20, FontWeight.Bold),
        labelMedium = labelMedium.sized(12, 16, FontWeight.SemiBold),
        labelSmall = labelSmall.sized(11, 16, FontWeight.SemiBold),
    )
}

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
