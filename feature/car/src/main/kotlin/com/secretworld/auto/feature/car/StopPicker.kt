package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.Row
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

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

/** Dónde comer, de lo que hay cerca de la parada: el elegido pasa al itinerario. */
internal fun mealPicker(carContext: CarContext, companion: CarCompanion, talk: () -> Unit, map: CarMap?): Screen =
    CarListScreen(
        carContext,
        map = map,
        title = { carContext.getString(R.string.car_pick_food) },
        talk = talk,
        updates = companion.itinerary,
        // Las opciones, con su número, alrededor de la parada.
        scene = combine(companion.itinerary.filterNotNull(), companion.state) { view, state ->
            CarMap.Scene(
                pins = view.proposal.meal?.options.orEmpty().mapIndexed { index, place -> CarMap.Pin(place, number = index + 1) },
                me = state.position,
            )
        },
    ) { screen ->
        val list = ItemList.Builder()
        val plan = companion.itinerary.value?.proposal
        val stop = plan?.mealAfter?.let(plan.stops::getOrNull)
        val options = plan?.meal?.options.orEmpty()
        options.forEachIndexed { index, place ->
            val row = Row.Builder().setTitle("${index + 1}. ${place.name}").setOnClickListener {
                screen.finish()
                companion.eatAt(place)
            }
            stop?.let { row.addText(distance(it.position.distanceTo(place.position))) }
            list.addItem(row.build())
        }
        if (options.isEmpty()) list.setNoItemsMessage(carContext.getString(R.string.car_no_food))
        list.build()
    }

private const val MAX_CANDIDATES = 12
