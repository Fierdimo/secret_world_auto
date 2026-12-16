package com.secretworld.auto.phone

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.min

/** La cerradura, cerrada: aún no se ve nada. */
internal const val CLOSED = 0f
/** Se mira por ella. */
internal const val PEEKING = 1f
/** Abierta del todo: ya no hay cerradura, se está dentro. */
internal const val OPEN = 2f

/**
 * La cerradura del icono, en grande: detrás está el viaje. [aperture] va de
 * [CLOSED] a [OPEN]. Alrededor, los anillos del radar con su haz. La usan la
 * lista y la cabecera del detalle con las mismas medidas, y así abrir un
 * itinerario es abrir la cerradura.
 *
 * @param top lo que se deja libre arriba, para el título.
 */
@Composable
internal fun Keyhole(aperture: () -> Float, top: Dp, modifier: Modifier = Modifier, behind: @Composable BoxScope.() -> Unit) {
    val radar = rememberInfiniteTransition(label = "radar")
    val sweep by radar.animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "haz")
    Box(
        modifier.drawBehind {
            val lock = Lock(size, top.toPx())
            // Abierta la cerradura, el radar ya no se ve: no se pinta.
            val strength = 1f - (aperture() - PEEKING).coerceIn(0f, 1f)
            if (strength > 0f) radar(lock, sweep, strength)
        },
    ) {
        Box(
            // Capa propia: el haz gira sin volver a pintar las fotos.
            Modifier.fillMaxSize().graphicsLayer {}.drawWithContent {
                val at = aperture()
                if (at <= CLOSED) return@drawWithContent
                if (at >= OPEN) return@drawWithContent drawContent()
                val lock = Lock(size, top.toPx())
                val path = lock.path(at)
                // El brillo, por fuera del borde.
                val rim = 1f - (at - PEEKING).coerceIn(0f, 1f)
                if (rim > 0f) {
                    // Muchos trazos tenues, cada vez más anchos: se apaga poco a poco, sin escalones.
                    for (step in 1..GLOW) {
                        drawPath(path, Gold.copy(alpha = 0.035f * rim), style = Stroke((step * 3).dp.toPx(), join = StrokeJoin.Round))
                    }
                }
                clipPath(path) { this@drawWithContent.drawContent() }
                drawPath(path, RIM, style = Stroke(3.dp.toPx()))
            },
            content = behind,
        )
    }
}

private const val GLOW = 12
private val RIM = Brush.verticalGradient(listOf(Color(0xFFF6CF7A), Gold, Color(0xFFB9822A)))

/** Las medidas de la cerradura en un hueco de [size]: las proporciones del icono, con el ojo más grande. */
private class Lock(private val size: Size, top: Float) {
    val radius = min((size.height - top) * 0.92f / HEIGHT, size.width * 0.37f)
    val eye = Offset(size.width / 2, top + radius)

    fun path(aperture: Float): Path {
        val r = radius * scale(aperture)
        return Path().apply {
            arcTo(Rect(eye, r), startAngleDegrees = 120f, sweepAngleDegrees = 300f, forceMoveTo = true)
            lineTo(eye.x + r * 0.80f, eye.y + r * (HEIGHT - 1f))
            lineTo(eye.x - r * 0.80f, eye.y + r * (HEIGHT - 1f))
            close()
        }
    }

    private fun scale(aperture: Float): Float {
        if (aperture <= PEEKING) return aperture
        // Hasta que el ojo cubre la esquina más lejana.
        val far = hypot(size.width / 2, maxOf(eye.y, size.height - eye.y)) / radius * 1.05f
        val t = aperture - PEEKING
        return 1f + (far - 1f) * t * t
    }

    private companion object {
        /** Alto total, en radios del ojo. */
        const val HEIGHT = 2.95f
    }
}

private fun DrawScope.radar(lock: Lock, sweep: Float, strength: Float) {
    val reach = lock.radius * 2.5f
    // Un círculo, que se apaga antes de su borde: la luz no se corta donde acaba el hueco de la cerradura.
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFF3A2C14).copy(alpha = strength), Color.Transparent), center = lock.eye, radius = reach),
        reach, lock.eye,
    )
    val line = Stroke(1.dp.toPx())
    for (ring in 1..3) {
        drawCircle(Gold.copy(alpha = (0.30f - ring * 0.07f) * strength), lock.radius * (1f + ring * 0.36f), lock.eye, style = line)
    }
    rotate(sweep, lock.eye) {
        val r = lock.radius * 2.08f
        drawArc(
            Brush.sweepGradient(
                0f to Color.Transparent, 0.82f to Color.Transparent, 1f to Gold.copy(alpha = 0.22f * strength),
                center = lock.eye,
            ),
            startAngle = 290f, sweepAngle = 70f, useCenter = true,
            topLeft = Offset(lock.eye.x - r, lock.eye.y - r), size = Size(r * 2, r * 2),
        )
    }
}
