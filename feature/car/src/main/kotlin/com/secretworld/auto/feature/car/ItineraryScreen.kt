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
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
class ItineraryScreen internal constructor(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
    /** El mapa propio de la sesión, si el coche deja pintarlo; si no, el del coche. */
    private val map: CarMap?,
) : Screen(carContext) {

    /** Si se fue porque el itinerario terminó o se descartó: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        map?.let { own ->
            // Mientras se ve: el mapa sigue al coche y a las fotos sin rehacer la plantilla.
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.itinerary.filterNotNull(), companion.state, images.loaded) { view, state, _ ->
                        scene(view, state.position)
                    }.collect(own::show)
                }
            }
            // Tocar una parada en el mapa abre su ficha.
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    own.onPinClick = { place -> screenManager.push(PlaceScreen(carContext, companion, images, place, talk, map)) }
                    try { kotlinx.coroutines.awaitCancellation() } finally { own.onPinClick = null }
                }
            }
        }
        lifecycleScope.launch {
            // También al acercarse a la parada de ahora, de cien en cien metros, por la distancia.
            combine(companion.itinerary.filterNotNull(), companion.state) { view, state ->
                val stop = view.tour?.let { view.proposal.stops.getOrNull(it.index) }
                view to stop?.let { (state.position.distanceTo(it.position) / STEP_M).toInt() }
            }.distinctUntilChanged().map { it.first }.conflate().collect {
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

    /** Las paradas en el mapa, con su número. */
    private fun scene(view: CarItineraries.View, me: com.secretworld.auto.domain.Coordinates): CarMap.Scene {
        val current = view.tour?.index
        val pins = view.proposal.stops.mapIndexed { index, stop ->
            CarMap.Pin(
                place = stop,
                number = index + 1,
                state = when {
                    current == null || index > current -> CarMap.PinState.PLANNED
                    index == current -> CarMap.PinState.CURRENT
                    else -> CarMap.PinState.DONE
                },
            )
        }
        return CarMap.Scene(pins, me, route = true, focus = current, cardDp = CARD_DP)
    }

    override fun onGetTemplate(): Template = if (map != null) ownMap(map) else carMap()

    /**
     * Sobre el mapa propio, que ya enseña cada parada con su nombre y su hora. Al
     * lado, poco: la propuesta, una línea por parada; en marcha, solo la parada
     * de ahora y un botón grande para pasar a la siguiente.
     */
    private fun ownMap(map: CarMap): Template {
        val view = companion.itinerary.value
        val header = Header.Builder().setStartHeaderAction(Action.BACK)
        val content = when {
            view == null -> ListTemplate.Builder()
                .setHeader(header.setTitle(carContext.getString(R.string.car_itinerary)).build())
                .setLoading(true)
                .build()
            view.tour == null -> proposal(view, header)
            else -> currentStop(view, view.tour.index, header)
        }
        val template = MapWithContentTemplate.Builder()
            .setContentTemplate(content)
        return template.build()
    }

    /**
     * La propuesta, en corto: cuándo empieza y dónde, cuándo termina y dónde. Las
     * paradas ya se ven en el mapa con su número y su hora; la lista, si se pide.
     */
    private fun proposal(view: CarItineraries.View, header: Header.Builder): Template {
        val plan = view.proposal
        val first = plan.stops.first()
        val last = plan.stops.last()
        val pane = Pane.Builder()
        // El sitio de título; la hora debajo, en color: los títulos no lo admiten.
        val start = plan.arrivals.firstOrNull()?.let(::clock)
        val firstRow = Row.Builder().setTitle(first.name)
        start?.let { firstRow.addText(timeColored(carContext.getString(R.string.car_starts_at, it))) }
        pane.addRow(firstRow.build())
        if (plan.stops.size > 1) {
            val end = plan.arrivals.lastOrNull()?.let { a -> clock(a + (plan.stays.lastOrNull() ?: 0)) }
            val lastRow = Row.Builder().setTitle(last.name)
            end?.let { lastRow.addText(timeColored(carContext.getString(R.string.car_ends_at, it))) }
            pane.addRow(lastRow.build())
        }
        pane.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_start))
                .setFlags(Action.FLAG_PRIMARY)
                .setOnClickListener { companion.startItinerary() }
                .build(),
        )
        pane.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_see_stops))
                .setOnClickListener(::showStops)
                .build(),
        )
        return PaneTemplate.Builder(pane.build())
            .setHeader(header.setTitle(summary()).build())
            .build()
    }

    /** Todas las paradas, en lista: el número, el nombre, las horas y la foto. */
    private fun showStops() {
        screenManager.push(
            CarListScreen(
                carContext,
                map = map,
                title = ::summary,
                talk = talk,
                updates = combine(companion.itinerary, images.loaded) { view, _ -> view },
            ) { screen ->
                val list = ItemList.Builder()
                val view = companion.itinerary.value
                val plan = view?.proposal
                // Sin empezar, se puede seguir armando a mano, como en Pleos.
                if (view != null && view.tour == null) {
                    list.addItem(
                        Row.Builder()
                            .setTitle(carContext.getString(R.string.car_add_stop))
                            .setOnClickListener { screen.screenManager.push(stopPicker(carContext, companion, images, talk, map)) }
                            .build(),
                    )
                }
                val at = view?.tour?.index
                plan?.stops?.forEachIndexed { index, stop ->
                    val text = android.text.SpannableStringBuilder()
                    when {
                        at == null || index > at -> text.append(times(index))
                        index == at -> text.append(carContext.getString(R.string.car_now)).append(" · ").append(times(index))
                        else -> text.append(carContext.getString(R.string.car_visited))
                    }
                    if (plan.mealAfter == index && index < plan.stops.lastIndex) {
                        if (text.isNotEmpty()) text.append(" · ")
                        text.append(carContext.getString(R.string.car_lunch))
                    }
                    val row = Row.Builder()
                        .setTitle("${index + 1}. ${stop.name}")
                        .setOnClickListener { screen.screenManager.push(PlaceScreen(carContext, companion, images, stop, talk, map)) }
                    if (text.isNotEmpty()) row.addText(text)
                    list.addItem(row.build())
                }
                list.build()
            },
        )
    }

    /**
     * En marcha: la parada de ahora, lo lejos que está y su hora, y qué viene
     * después; el botón para seguir y el de volver a llevar. Arriba, la lista de
     * paradas y terminar.
     */
    private fun currentStop(view: CarItineraries.View, index: Int, header: Header.Builder): Template {
        val plan = view.proposal
        val stop = plan.stops[index]
        val line = android.text.SpannableStringBuilder(distance(companion.state.value.position.distanceTo(stop.position)))
        times(index).takeIf { it.isNotEmpty() }?.let { line.append(" · ").append(it) }
        val row = Row.Builder().setTitle(stop.name).addText(line)
        val next = plan.stops.getOrNull(index + 1)
        row.addText(
            when {
                plan.mealAfter == index && next != null -> carContext.getString(R.string.car_lunch)
                next != null -> carContext.getString(R.string.car_then, next.name)
                else -> carContext.getString(R.string.car_last_stop)
            },
        )
        val pane = Pane.Builder().addRow(row.build())
        if (next != null) {
            pane.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_next))
                    .setFlags(Action.FLAG_PRIMARY)
                    .setOnClickListener { companion.nextStop() }
                    .build(),
            )
        }
        pane.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_take_me_there))
                .setOnClickListener { CarNavigation.to(carContext, stop) }
                .build(),
        )
        header
            .setTitle(carContext.getString(R.string.car_stop_of, index + 1, plan.stops.size))
            .addEndHeaderAction(
                Action.Builder()
                    .setIcon(icon(carContext, R.drawable.ic_car_stops))
                    .setOnClickListener(::showStops)
                    .build(),
            )
            .addEndHeaderAction(
                Action.Builder()
                    .setIcon(icon(carContext, R.drawable.ic_car_finish))
                    .setOnClickListener { companion.endItinerary() }
                    .build(),
            )
        return PaneTemplate.Builder(pane.build())
            .setHeader(header.build())
            .build()
    }

    /** «10:00 – 11:00 · 1 h», en color: cuándo se llega, cuándo se va y lo que se queda uno. */
    private fun times(index: Int): CharSequence {
        val plan = companion.itinerary.value?.proposal ?: return ""
        val arrival = plan.arrivals.getOrNull(index)
        val stay = plan.stays.getOrNull(index)
        return listOfNotNull(
            arrival?.let { a -> stay?.let { "${clock(a)} – ${clock(a + it)}" } ?: clock(a) },
            stay?.let(::shortDuration),
        ).joinToString(" · ").let(::timeColored)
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
                .setOnClickListener { screenManager.push(PlaceScreen(carContext, companion, images, stop, talk, map)) }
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
        val times = times(index)
        val line = android.text.SpannableStringBuilder(distance(here.distanceTo(stop.position)))
        if (view.tour != null && index == view.tour.index) line.append(" · ").append(carContext.getString(R.string.car_now))
        if (times.isNotEmpty()) line.append(" · ").append(times)
        return line
    }

    private fun summary(): String {
        val plan = companion.itinerary.value?.proposal ?: return carContext.getString(R.string.car_itinerary)
        return carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size) +
            " · " + shortDuration(plan.minutes)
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
        return ActionStrip.Builder().addAction(main).build()
    }

    private fun clock(minute: Int) = "%d:%02d".format((minute / 60) % 24, minute % 60)

    private companion object {
        const val MIN_REFRESH_MS = 3_000L
        /** Cada cuánto cambia la distancia que se enseña. */
        const val STEP_M = 100.0

        /** Alto de la tarjeta del itinerario: título, dos filas y dos botones. */
        const val CARD_DP = 470f

    }
}
