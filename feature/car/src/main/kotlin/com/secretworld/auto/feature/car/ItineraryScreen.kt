package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place as CarPlace
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Phrasebook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * El itinerario en el mapa del coche: la propuesta, para empezarla, o el
 * recorrido en marcha, con la parada en curso. Cada parada con su número, su
 * hora y lo que se queda uno. Lo principal se hace hablando; esto acompaña.
 */
class ItineraryScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
) : Screen(carContext) {

    /** Si se fue porque el itinerario terminó o se descartó: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        lifecycleScope.launch {
            companion.itinerary.filterNotNull().conflate().collect {
                images.request(it.proposal.stops)
                invalidate()
                delay(MIN_REFRESH_MS)
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            // «Atrás» con la propuesta delante es dejarla.
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeItinerary()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val view = companion.itinerary.value
        val builder = PlaceListMapTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_itinerary))
            .setHeaderAction(Action.BACK)
        if (view == null) return builder.setLoading(true).build()
        val plan = view.proposal
        val tour = view.tour

        val list = ItemList.Builder()
        plan.stops.forEachIndexed { index, stop ->
            val marker = PlaceMarker.Builder().setLabel("${index + 1}")
            images.icon(stop)?.let { marker.setIcon(it, PlaceMarker.TYPE_IMAGE) }
            val arrival = plan.arrivals.getOrNull(index)
            val stay = plan.stays.getOrNull(index)
            val times = listOfNotNull(
                arrival?.let { a -> stay?.let { "${clock(a)} – ${clock(a + it)}" } ?: clock(a) },
                stay?.let { Phrasebook.spokenDuration(it * 60.0, companion.language) },
            ).joinToString(" · ")
            val row = Row.Builder()
                .setTitle("${index + 1}. ${stop.name}")
                .setMetadata(
                    Metadata.Builder()
                        .setPlace(
                            CarPlace.Builder(CarLocation.create(stop.position.latitude, stop.position.longitude))
                                .setMarker(marker.build())
                                .build(),
                        )
                        .build(),
                )
                .setOnClickListener { screenManager.push(PlaceScreen(carContext, companion, images, stop, talk)) }
            when {
                tour != null && index == tour.index -> row.addText(carContext.getString(R.string.car_now) + " · " + times)
                times.isNotEmpty() -> row.addText(times)
            }
            if (plan.mealAfter == index && index < plan.stops.lastIndex) row.addText(carContext.getString(R.string.car_lunch))
            list.addItem(row.build())
        }

        // Lo que toca ahora, en un botón: empezar la propuesta o pasar a la siguiente parada.
        val main = if (tour == null) {
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_start))
                .setOnClickListener { companion.startItinerary() }
                .build()
        } else {
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_next))
                .setOnClickListener { companion.nextStop() }
                .build()
        }
        val strip = ActionStrip.Builder().addAction(main).addAction(micAction(carContext, talk)).build()
        val summary = carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size) +
            " · " + Phrasebook.spokenDuration(plan.minutes * 60.0, companion.language)
        return builder
            .setTitle(carContext.getString(R.string.car_itinerary) + " · " + summary)
            .setItemList(list.build())
            .setActionStrip(strip)
            .build()
    }

    private fun clock(minute: Int) = "%d:%02d".format((minute / 60) % 24, minute % 60)

    private companion object {
        const val MIN_REFRESH_MS = 3_000L
    }
}
