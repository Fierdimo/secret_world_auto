package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import kotlinx.coroutines.flow.combine

/**
 * Un itinerario a mano, como en Pleos: los sitios de alrededor, del más cercano
 * al más lejano, y tocar uno lo pone de parada. El primero empieza el itinerario;
 * los siguientes se añaden al final del que está a la vista.
 */
internal fun stopPicker(carContext: CarContext, companion: CarCompanion, images: CarImages, talk: () -> Unit, map: CarMap?): Screen =
    CarListScreen(
        carContext,
        map = map,
        title = { carContext.getString(R.string.car_pick_stop) },
        talk = talk,
        updates = combine(companion.nearby, companion.itinerary, images.loaded) { places, _, _ -> places },
    ) { screen ->
        val list = ItemList.Builder()
        val here = companion.state.value.position
        val candidates = companion.stopCandidates().take(MAX_CANDIDATES)
        candidates.forEach { place ->
            val row = Row.Builder()
                .setTitle(place.name)
                .addText(distance(here.distanceTo(place.position)))
                .setOnClickListener {
                    // Primero fuera la lista: la propuesta se abre encima de lo que quede.
                    screen.finish()
                    companion.addStop(place)
                }
            list.addItem(row.build())
        }
        if (candidates.isEmpty()) list.setNoItemsMessage(carContext.getString(R.string.car_nothing_to_add))
        list.build()
    }

private const val MAX_CANDIDATES = 12
