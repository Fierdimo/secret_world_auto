package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import com.secretworld.auto.feature.voice.NarrationController
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * La ficha de un sitio: lo justo para decidir. Escucharlo o ir; el resto lo
 * cuenta la voz.
 *
 * Con el mapa propio, en una tarjeta a un lado y el sitio en el mapa, con el
 * coche: a pantalla completa la descripción dejaba casi todo vacío. El hueco
 * libre del mapa queda para lo que venga (promociones de sitios, por ejemplo).
 */
class PlaceScreen internal constructor(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    val place: Place,
    private val talk: () -> Unit,
    private val map: CarMap? = null,
    /** Si es de Secret World y tiene historia que escuchar; un restaurante o una gasolinera, no. */
    private val story: Boolean = true,
) : Screen(carContext) {

    init {
        images.request(listOf(place))
        lifecycleScope.launch { images.loaded.collect { invalidate() } }
        // «Escuchar», «Preparando…» o «Detener», según lo que suene.
        lifecycleScope.launch {
            companion.narration.state.map { soundOf(it, place) }.distinctUntilChanged().drop(1).collect { invalidate() }
        }
        // Al salir de la ficha, su historia se calla; lo demás (otro sitio, un aviso) sigue.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (soundOf(companion.narration.state.value, place) != Sound.NONE) companion.interrupt()
            }
        })
        map?.let { own ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.state, images.loaded) { state, _ ->
                        CarMap.Scene(
                            pins = listOf(CarMap.Pin(place, number = null)),
                            me = state.position,
                            focus = 0,
                            cardDp = CARD_DP,
                        )
                    }.collect(own::show)
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val here = companion.state.value.position
        // El nombre va arriba, en la cabecera; la fila empieza por la distancia.
        val row = Row.Builder().setTitle(distance(here.distanceTo(place.position), colored = false))
        // En la tarjeta, corta: lo demás lo cuenta «Escuchar».
        if (story) shortSummary(companion.textFor(place), maxChars = if (map != null) CARD_SUMMARY_CHARS else FULL_SUMMARY_CHARS)?.let(row::addText)

        val go = Action.Builder()
            .setTitle(carContext.getString(R.string.car_take_me_there))
            .setOnClickListener(::navigate)

        val pane = Pane.Builder().addRow(row.build())
        if (story) {
            pane.addAction(listenAction(carContext, companion, place, primary = true)).addAction(go.build())
        } else {
            // Sin historia, lo único que hay que hacer es ir.
            if (carContext.carAppApiLevel >= PRIMARY_ACTION_API) go.setFlags(Action.FLAG_PRIMARY)
            pane.addAction(go.build())
        }
        if (carContext.carAppApiLevel >= PANE_IMAGE_API) images.icon(place)?.let(pane::setImage)

        val header = Header.Builder()
            .setTitle(place.name)
            .setStartHeaderAction(Action.BACK)
            .build()
        val content = PaneTemplate.Builder(pane.build()).setHeader(header).build()
        if (map == null) return content
        return MapWithContentTemplate.Builder().setContentTemplate(content).build()
    }

    private fun navigate() = CarNavigation.to(carContext, place)

    private companion object {
        /** La foto en la ficha, desde la API 4. */
        const val PANE_IMAGE_API = 4

        /** Alto aproximado de la tarjeta: cabecera, la fila con el resumen y dos botones. */
        const val CARD_DP = 520f
        const val CARD_SUMMARY_CHARS = 140
        const val FULL_SUMMARY_CHARS = 240
    }
}
