package com.secretworld.auto.feature.car

import android.Manifest
import android.content.pm.PackageManager
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.car.app.model.Place as CarPlace

/**
 * Lo que hay alrededor, del más cercano al más lejano. La lista sigue al coche:
 * cambia cada pocos cientos de metros.
 *
 * Con la API 7 del coche, sobre el mapa propio ([CarMap]): cada sitio con su
 * foto, su nombre y la distancia, encuadrados con el coche en la parte libre
 * de la pantalla. Con una más vieja, sobre el mapa del coche.
 */
class NearbyScreen internal constructor(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
    /** El mapa propio de la sesión, si el coche deja pintarlo; si no, el del coche. */
    private val map: CarMap?,
    /** Vuelve al itinerario en marcha. */
    private val resume: () -> Unit,
) : Screen(carContext) {

    init {
        map?.let { own ->
            // Mientras se ve: los sitios en el mapa, con el coche.
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.nearby, companion.state, images.loaded) { places, state, _ ->
                        val here = state.position
                        CarMap.Scene(
                            pins = places.take(MAX_ON_MAP).map { CarMap.Pin(it, number = null) },
                            me = here,
                            withMe = true,
                            cardDp = CARD_DP,
                        )
                    }.collect(own::show)
                }
            }
            // Tocar un sitio en el mapa abre su ficha.
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    own.onPinClick = { place -> screenManager.push(PlaceScreen(carContext, companion, images, place, talk, map)) }
                    try { kotlinx.coroutines.awaitCancellation() } finally { own.onPinClick = null }
                }
            }
        }
        lifecycleScope.launch {
            combine(companion.nearby, companion.loading, images.loaded, companion.itinerary, companion.online) { places, _, _, _, _ -> places }
                .conflate()
                .collect { places ->
                    images.request(places)
                    invalidate()
                    // El coche limita cuántas veces se cambia una plantilla: no
                    // más de una vez cada pocos segundos.
                    delay(MIN_REFRESH_MS)
                }
        }
    }

    override fun onGetTemplate(): Template = if (map != null) ownMap(map) else carMap()

    /**
     * Sobre el mapa propio, que ya enseña cada sitio con su foto, su nombre y la
     * distancia: al lado, solo un resumen corto, para que el mapa se vea. La
     * lista entera, si se pide; y tocar un sitio en el mapa abre su ficha.
     */
    private fun ownMap(map: CarMap): Template {
        val places = companion.nearby.value
        val here = companion.state.value.position
        // Los ajustes, a mano pero sin ocupar un botón: arriba, en la cabecera.
        val header = Header.Builder()
            .setTitle(carContext.getString(R.string.car_title))
            .setStartHeaderAction(Action.APP_ICON)
            .addEndHeaderAction(
                Action.Builder()
                    .setIcon(icon(carContext, R.drawable.ic_car_settings))
                    .setOnClickListener { screenManager.push(CarSettingsScreen(carContext)) }
                    .build(),
            )
            .build()
        val pane = Pane.Builder()
        val nearest = places.firstOrNull()
        val tour = companion.itinerary.value?.tour
        when {
            // Con un itinerario en marcha, lo primero es poder volver a él.
            tour != null -> {
                pane.addRow(
                    Row.Builder()
                        .setTitle(tour.current.name)
                        .addText(
                            android.text.SpannableStringBuilder(carContext.getString(R.string.car_stop_of, tour.index + 1, tour.stops.size))
                                .append(" · ").append(distance(here.distanceTo(tour.current.position))),
                        )
                        .build(),
                )
                pane.addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.car_resume))
                        .setFlags(Action.FLAG_PRIMARY)
                        .setOnClickListener(resume)
                        .build(),
                )
                pane.addAction(explore())
            }
            places.isEmpty() && companion.loading.value -> pane.setLoading(true)
            nearest == null && !companion.online.value -> pane.addRow(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_offline))
                    .addText(carContext.getString(R.string.car_offline_detail))
                    .build(),
            ).addAction(explore()).addAction(itineraries())
            // Sin sitios de Secret World cerca, lo demás (gasolina, comer) sigue a mano.
            nearest == null -> pane.addRow(Row.Builder().setTitle(carContext.getString(R.string.car_nothing_near)).build()).addAction(explore()).addAction(itineraries())
            else -> {
                pane.addRow(
                    Row.Builder()
                        .setTitle(carContext.resources.getQuantityString(R.plurals.car_places_around, places.size, places.size))
                        .addText(
                            // Sin el nombre: no se sabe lo largo que será, y en una línea cabe la distancia.
                            android.text.TextUtils.expandTemplate(
                                carContext.getText(R.string.car_nearest),
                                distance(here.distanceTo(nearest.position)),
                            ),
                        )
                        .build(),
                )
                pane.addAction(explore()).addAction(itineraries())
            }
        }
        return MapWithContentTemplate.Builder()
            .setContentTemplate(PaneTemplate.Builder(pane.build()).setHeader(header).build())
            .build()
    }

    /** «Explorar»: los sitios de Secret World y lo que hace falta en un viaje. */
    private fun explore(): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.car_explore))
        .setOnClickListener { screenManager.push(ExploreScreen(carContext, companion, map, ::showList)) }
        .build()

    /** «Itinerarios»: los guardados, y desde ahí uno nuevo, sugerido o a mano. */
    private fun itineraries(): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.car_itineraries))
        .setOnClickListener { companion.showItineraries() }
        .build()

    /** Todos los sitios de alrededor, en lista. */
    private fun showList() {
        screenManager.push(
            CarListScreen(
                carContext,
                map = map,
                title = { carContext.getString(R.string.car_title) },
                talk = talk,
                updates = combine(companion.nearby, images.loaded) { places, _ -> places },
            ) { screen ->
                val here = companion.state.value.position
                val list = ItemList.Builder()
                val places = companion.nearby.value
                if (places.isEmpty()) list.setNoItemsMessage(carContext.getString(emptyMessage(companion, R.string.car_nothing_near)))
                places.forEach { place ->
                    val row = Row.Builder()
                        .setTitle(place.name)
                        .addText(distance(here.distanceTo(place.position)))
                        .setOnClickListener { screen.screenManager.push(PlaceScreen(carContext, companion, images, place, talk, map)) }
                    list.addItem(row.build())
                }
                list.build()
            },
        )
    }

    /** Sobre el mapa del coche: cada fila lleva su sitio y la distancia. */
    private fun carMap(): Template {
        val places = companion.nearby.value
        val here = companion.state.value.position
        val builder = PlaceListMapTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_title))
            .setHeaderAction(Action.APP_ICON)
            .setCurrentLocationEnabled(hasLocation())
        if (places.isEmpty() && companion.loading.value) return builder.setLoading(true).build()

        val list = ItemList.Builder()
        if (places.isEmpty()) list.setNoItemsMessage(carContext.getString(emptyMessage(companion, R.string.car_nothing_near)))
        places.forEach { place ->
            // La plantilla no admite marcador e imagen a la vez en una fila: la foto va
            // dentro del marcador, que se ve en el mapa y en la fila.
            val marker = PlaceMarker.Builder()
            images.icon(place)?.let { marker.setIcon(it, PlaceMarker.TYPE_IMAGE) }
            val row = Row.Builder()
                .setTitle(place.name)
                .addText(distance(here.distanceTo(place.position)))
                .setMetadata(
                    Metadata.Builder()
                        .setPlace(
                            CarPlace.Builder(CarLocation.create(place.position.latitude, place.position.longitude))
                                .setMarker(marker.build())
                                .build(),
                        )
                        .build(),
                )
                .setOnClickListener { screenManager.push(PlaceScreen(carContext, companion, images, place, talk, map)) }
            list.addItem(row.build())
        }
        return builder.setItemList(list.build()).build()
    }

    private fun hasLocation(): Boolean =
        carContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            carContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MIN_REFRESH_MS = 5_000L
        /** Los sitios que caben en el mapa sin taparse; la lista lleva el resto. */
        const val MAX_ON_MAP = 6

        /** Alto de la tarjeta de inicio: título, una fila y «Ver lista». */
        const val CARD_DP = 385f
    }
}

/**
 * La distancia, en las unidades del coche: la formatea él. En color para los
 * textos; sin él ([colored] falso) para los títulos, que no lo admiten.
 */
internal fun distance(meters: Double, colored: Boolean = true): CharSequence {
    val text = SpannableString(" ")
    // De diez en diez metros: «770 m», no «769,1 m».
    val value = if (meters < 995) Distance.create((meters / 10).roundToInt() * 10.0, Distance.UNIT_METERS) else Distance.create(meters / 1_000, Distance.UNIT_KILOMETERS)
    // Exclusivo: si crece al añadir texto detrás, el coche cambia también ese texto por la distancia.
    text.setSpan(DistanceSpan.create(value), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return if (colored) distanceColored(text) else text
}

/** Por qué no hay nada en una lista: porque no lo hay, o porque no hay red para saberlo. */
internal fun emptyMessage(companion: CarCompanion, none: Int): Int = if (companion.online.value) none else R.string.car_offline

internal fun shortSummary(text: String?, maxChars: Int = 240): String? {
    val clean = text?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (clean.length <= maxChars) return clean
    val cut = clean.take(maxChars)
    val sentence = cut.lastIndexOf(". ").takeIf { it > maxChars / 2 }
    return if (sentence != null) cut.take(sentence + 1) else cut.substringBeforeLast(' ') + "…"
}
