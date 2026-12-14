package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.launch

/**
 * La ficha de un sitio: lo justo para decidir. Escucharlo o ir; el resto lo
 * cuenta la voz.
 */
class PlaceScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    val place: Place,
    private val talk: () -> Unit,
) : Screen(carContext) {

    init {
        images.request(listOf(place))
        lifecycleScope.launch { images.loaded.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val here = companion.state.value.position
        // El título no admite color: la distancia va de texto, debajo del nombre.
        val row = Row.Builder().setTitle(place.name).addText(distance(here.distanceTo(place.position)))
        shortSummary(companion.textFor(place))?.let(row::addText)

        val listen = Action.Builder()
            .setTitle(carContext.getString(R.string.car_listen))
            .setOnClickListener { companion.listen(place) }
        if (carContext.carAppApiLevel >= PRIMARY_ACTION_API) listen.setFlags(Action.FLAG_PRIMARY)

        val go = Action.Builder()
            .setTitle(carContext.getString(R.string.car_take_me_there))
            .setOnClickListener(::navigate)

        val pane = Pane.Builder()
            .addRow(row.build())
            .addAction(listen.build())
            .addAction(go.build())
        if (carContext.carAppApiLevel >= PANE_IMAGE_API) images.icon(place)?.let(pane::setImage)

        // Arriba, dónde está; el nombre va en la fila, con la distancia en color debajo.
        return PaneTemplate.Builder(pane.build())
            .setTitle(place.city ?: place.name)
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun navigate() = CarNavigation.to(carContext, place)

    private companion object {
        /** La acción principal, resaltada, desde la API 4 del coche. */
        const val PRIMARY_ACTION_API = 4

        /** La foto en la ficha, desde la API 4. */
        const val PANE_IMAGE_API = 4
    }
}
