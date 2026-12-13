package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place as CarPlace
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Phrasebook
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * El itinerario en el mapa del coche: la propuesta, para empezarla, o el
 * recorrido en marcha, con la parada en curso. Cada parada con su número, su
 * hora y lo que se queda uno. Lo principal se hace hablando; esto acompaña.
 *
 * Con la API 7 del coche, sobre el mapa propio ([CarMap]): la ruta por calles y
 * las paradas con su foto. Con una más vieja, sobre el mapa del coche, que solo
 * pone chinchetas.
 */
class ItineraryScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
) : Screen(carContext) {

    /** Si se fue porque el itinerario terminó o se descartó: entonces no hay que avisar a nadie. */
    var closing = false

    /** El mapa propio, si el coche deja pintarlo. */
    private val map = if (carContext.carAppApiLevel >= OWN_MAP_API) CarMap(carContext, images) else null

    init {
        map?.let { own ->
            own.attach()
            // El mapa sigue al coche y a las fotos sin rehacer la plantilla.
            lifecycleScope.launch {
                combine(companion.itinerary.filterNotNull(), companion.state, images.loaded) { view, state, _ ->
                    CarMap.Scene(view.proposal.stops, view.tour?.index, state.position)
                }.collect(own::show)
            }
        }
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
                map?.detach()
                if (!closing) companion.closeItinerary()
            }
        })
    }

    /** El coche cambió de día a noche o al revés. */
    fun onCarConfigurationChanged() = map?.refresh()

    override fun onGetTemplate(): Template = if (map != null) ownMap(map) else carMap()

    /** La lista sobre el mapa propio, con la ruta. */
    private fun ownMap(map: CarMap): Template {
        val view = companion.itinerary.value
        val header = Header.Builder().setStartHeaderAction(Action.BACK)
        if (view == null) {
            val loading = ListTemplate.Builder().setHeader(header.setTitle(carContext.getString(R.string.car_itinerary)).build()).setLoading(true).build()
            return MapWithContentTemplate.Builder().setContentTemplate(loading).build()
        }
        val plan = view.proposal
        val tour = view.tour
        val list = ItemList.Builder()
        plan.stops.forEachIndexed { index, stop ->
            val row = Row.Builder()
                .setTitle("${index + 1}. ${stop.name}")
                .setOnClickListener { screenManager.push(PlaceScreen(carContext, companion, images, stop, talk)) }
            images.icon(stop)?.let { row.setImage(it, Row.IMAGE_TYPE_LARGE) }
            row.addText(line(index))
            if (plan.mealAfter == index && index < plan.stops.lastIndex) row.addText(carContext.getString(R.string.car_lunch))
            list.addItem(row.build())
        }
        val content = ListTemplate.Builder()
            .setHeader(header.setTitle(summary()).build())
            .setSingleList(list.build())
            .build()
        // Junto al mapa, volver a ver todo el itinerario después de moverlo.
        val recenter = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_recenter)).build())
            .setOnClickListener { map.recenter() }
            .build()
        val controls = MapController.Builder()
            .setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).addAction(recenter).build())
            .build()
        return MapWithContentTemplate.Builder()
            .setContentTemplate(content)
            .setActionStrip(strip(tour != null))
            .setMapController(controls)
            .build()
    }

    /** Sobre el mapa del coche: cada fila tiene que llevar su sitio y la distancia. */
    private fun carMap(): Template {
        val view = companion.itinerary.value
        val builder = PlaceListMapTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_itinerary))
            .setHeaderAction(Action.BACK)
        if (view == null) return builder.setLoading(true).build()
        val plan = view.proposal
        val tour = view.tour
        val here = companion.state.value.position

        val list = ItemList.Builder()
        plan.stops.forEachIndexed { index, stop ->
            // Con foto, la foto: con número encima, el coche no la enseña. El número
            // ya va en el nombre de la fila. Sin foto, el número en el mapa.
            val marker = PlaceMarker.Builder()
            images.icon(stop)?.let { marker.setIcon(it, PlaceMarker.TYPE_IMAGE) } ?: marker.setLabel("${index + 1}")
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
            // La plantilla del mapa exige la distancia en cada fila: va delante,
            // y detrás la hora y lo que se queda uno.
            row.addText(line(index, here))
            if (plan.mealAfter == index && index < plan.stops.lastIndex) row.addText(carContext.getString(R.string.car_lunch))
            list.addItem(row.build())
        }

        return builder
            // Corto: el coche recorta el título, y "itinerario" ya se ve en la lista.
            .setTitle(summary())
            .setItemList(list.build())
            .setActionStrip(strip(tour != null))
            .build()
    }

    /**
     * Lo que va debajo del nombre: la distancia, si es la de ahora, y la hora con
     * lo que se queda uno. La distancia es un DistanceSpan para que el coche la
     * dé en sus unidades.
     */
    private fun line(index: Int, here: com.secretworld.auto.domain.Coordinates = companion.state.value.position): CharSequence {
        val view = companion.itinerary.value ?: return ""
        val plan = view.proposal
        val stop = plan.stops[index]
        val arrival = plan.arrivals.getOrNull(index)
        val stay = plan.stays.getOrNull(index)
        val times = listOfNotNull(
            arrival?.let { a -> stay?.let { "${clock(a)} – ${clock(a + it)}" } ?: clock(a) },
            stay?.let { Phrasebook.spokenDuration(it * 60.0, companion.language) },
        ).joinToString(" · ")
        val line = android.text.SpannableStringBuilder(distance(here.distanceTo(stop.position)))
        if (view.tour != null && index == view.tour.index) line.append(" · ").append(carContext.getString(R.string.car_now))
        if (times.isNotEmpty()) line.append(" · ").append(times)
        return line
    }

    private fun summary(): String {
        val plan = companion.itinerary.value?.proposal ?: return carContext.getString(R.string.car_itinerary)
        return carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size) +
            " · " + Phrasebook.spokenDuration(plan.minutes * 60.0, companion.language)
    }

    /** Lo que toca ahora, en un botón: empezar la propuesta o pasar a la siguiente parada. */
    private fun strip(touring: Boolean): ActionStrip {
        val main = if (!touring) {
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
        return ActionStrip.Builder().addAction(main).addAction(micAction(carContext, talk)).build()
    }

    private fun clock(minute: Int) = "%d:%02d".format((minute / 60) % 24, minute % 60)

    private companion object {
        const val MIN_REFRESH_MS = 3_000L
        /** Desde aquí el coche deja pintar un mapa propio junto a la lista. */
        const val OWN_MAP_API = 7
    }
}
