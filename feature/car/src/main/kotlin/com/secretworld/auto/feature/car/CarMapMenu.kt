package com.secretworld.auto.feature.car

import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * La barra de iconos de arriba a la derecha, sobre el mapa, como en Pleos: un
 * toque despliega el icono con su nombre —se sabe qué es sin adivinarlo—; un
 * segundo toque, ya desplegado, lo activa. Si no se toca nada, se recoge sola.
 *
 * Se pinta en la superficie del mapa: el coche no la conoce, así que los toques
 * llegan por [tap] desde el mapa.
 */
internal class CarMapMenu(private val px: (Float) -> Float) {

    data class Entry(val id: String, @param:DrawableRes val icon: Int, val label: String, val onActivate: () -> Unit)

    var entries: List<Entry> = emptyList()
        set(value) {
            field = value
            build()
        }

    private var column: LinearLayout? = null
    private var open: String? = null
    private var night = false
    private val handler = Handler(Looper.getMainLooper())
    private val collapse = Runnable {
        open = null
        build()
    }

    fun attach(parent: FrameLayout) {
        val made = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        parent.addView(made, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        column = made
        build()
    }

    fun detach() {
        handler.removeCallbacks(collapse)
        column = null
        open = null
    }

    /** Dentro de la parte libre de la pantalla: [right] y [top] son lo que el coche tapa. */
    fun place(right: Int, top: Int) {
        val view = column ?: return
        val params = view.layoutParams as? FrameLayout.LayoutParams ?: return
        params.rightMargin = right + px(EDGE_DP).toInt()
        params.topMargin = top + px(EDGE_DP).toInt()
        view.layoutParams = params
    }

    /** Lo que ocupa a la derecha, recogida: para que los sitios no queden debajo. */
    fun width(): Int = if (entries.isEmpty()) 0 else (px(SIZE_DP) + px(EDGE_DP) * 2).toInt()

    fun setNight(dark: Boolean) {
        if (dark == night) return
        night = dark
        build()
    }

    /**
     * Un toque en el mapa: si cae en un icono, lo despliega o lo activa y devuelve
     * `true`. Si cae fuera, la recoge y deja que el toque siga (un sitio, el mapa).
     */
    fun tap(x: Float, y: Float): Boolean {
        val view = column ?: return false
        val bounds = Rect()
        for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            child.getHitRect(bounds)
            bounds.offset(view.left, view.top)
            // Algo de holgura: es un dedo en un coche en marcha.
            bounds.inset(-px(SLACK_DP).toInt(), -px(SLACK_DP).toInt())
            if (!bounds.contains(x.toInt(), y.toInt())) continue
            val entry = entries.getOrNull(i) ?: return true
            if (open == entry.id) {
                open = null
                build()
                entry.onActivate()
            } else {
                open = entry.id
                build()
                handler.removeCallbacks(collapse)
                handler.postDelayed(collapse, COLLAPSE_MS)
            }
            return true
        }
        if (open != null) {
            open = null
            build()
        }
        return false
    }

    private fun build() {
        val view = column ?: return
        view.removeAllViews()
        val gold = if (night) GOLD_NIGHT else GOLD_DAY
        entries.forEachIndexed { index, entry ->
            val expanded = open == entry.id
            val ink = when {
                expanded -> if (night) Color.rgb(0x22, 0x1A, 0x08) else Color.WHITE
                night -> Color.rgb(0xF2, 0xF2, 0xF0)
                else -> Color.rgb(0x17, 0x18, 0x1A)
            }
            val size = px(SIZE_DP).toInt()
            val button = LinearLayout(view.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = size / 2f
                    // Del color de las tarjetas, algo transparente; desplegado, dorado.
                    setColor(if (expanded) gold else if (night) Color.argb(214, 0x1B, 0x1D, 0x1F) else Color.argb(224, 0xFF, 0xFF, 0xFF))
                    setStroke(px(1f).toInt().coerceAtLeast(1), if (expanded) gold else Color.argb(102, Color.red(gold), Color.green(gold), Color.blue(gold)))
                }
                if (expanded) setPadding(px(LABEL_PAD_DP).toInt(), 0, 0, 0)
            }
            if (expanded) {
                button.addView(
                    TextView(view.context).apply {
                        text = entry.label
                        setTextColor(ink)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_DP))
                        maxLines = 1
                    },
                )
            }
            button.addView(
                ImageView(view.context).apply {
                    setImageDrawable(ContextCompat.getDrawable(view.context, entry.icon)?.mutate()?.apply { setTint(ink) })
                    val pad = ((size - px(ICON_DP)) / 2).toInt()
                    setPadding(pad, pad, pad, pad)
                },
                LinearLayout.LayoutParams(size, size),
            )
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, size)
            if (index > 0) params.topMargin = px(GAP_DP).toInt()
            view.addView(button, params)
        }
        view.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
    }

    private companion object {
        const val SIZE_DP = 52f
        const val ICON_DP = 24f
        const val LABEL_DP = 15f
        const val LABEL_PAD_DP = 16f
        const val GAP_DP = 10f
        const val EDGE_DP = 10f
        const val SLACK_DP = 6f
        const val COLLAPSE_MS = 3_500L
        val GOLD_NIGHT = Color.rgb(0xE8, 0xB0, 0x4B)
        val GOLD_DAY = Color.rgb(0xB8, 0x82, 0x1E)
    }
}
