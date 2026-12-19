package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.secretworld.auto.domain.PlaceFacts
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * «Explorar», desde el inicio: los sitios de Secret World y, como en Pleos, lo
 * que hace falta en un viaje —restaurantes, gasolina, parqueaderos, hoteles,
 * farmacias y cajeros—. Cada uno con su icono, sin fotos.
 */
internal class ExploreScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val map: CarMap?,
    /** Los sitios de Secret World de alrededor, en lista. */
    private val showInterest: () -> Unit,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        list.addItem(
            Row.Builder()
                .setTitle(carContext.getString(R.string.car_interest))
                .setImage(icon(carContext, R.drawable.ic_car_cat_interest))
                .setOnClickListener(showInterest)
                .build(),
        )
        CarCategory.entries.forEach { category ->
            list.addItem(
                Row.Builder()
                    .setTitle(category.title(companion.language))
                    .setImage(icon(carContext, category.icon))
                    .setOnClickListener { companion.find(category) }
                    .build(),
            )
        }
        val content = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(carContext.getString(R.string.car_explore)).setStartHeaderAction(Action.BACK).build())
            .setSingleList(list.build())
            .build()
        if (map == null) return content
        return MapWithContentTemplate.Builder().setContentTemplate(content).build()
    }
}

/**
 * Lo encontrado de un tipo: numerado en el mapa y en la lista, del más cercano
 * al más lejano. Tocar uno —en la lista o en el mapa— abre su ficha para ir.
 * Mientras el radar busca, la lista lo dice.
 */
class FoundScreen internal constructor(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
    private val map: CarMap?,
) : Screen(carContext) {

    /** Si se fue porque la búsqueda se cerró por otro lado: entonces no hay que avisar. */
    var closing = false

    init {
        lifecycleScope.launch { companion.found.filterNotNull().collect { invalidate() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeFound()
            }
        })
        map?.let { own ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.found.filterNotNull(), companion.state) { found, state ->
                        CarMap.Scene(
                            pins = found.results.take(MAX_ON_MAP).mapIndexed { index, place -> CarMap.Pin(place, number = index + 1) },
                            me = state.position,
                            // En otra zona, el mapa va a ella: con el coche dentro se vería de muy lejos.
                            withMe = !found.elsewhere,
                        )
                    }.collect(own::show)
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    own.onPinClick = ::open
                    try { awaitCancellation() } finally { own.onPinClick = null }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val found = companion.found.value
        val header = Header.Builder()
            .setTitle(found?.title ?: carContext.getString(R.string.car_explore))
            .setStartHeaderAction(Action.BACK)
            .build()
        val content = ListTemplate.Builder().setHeader(header)
        if (found == null || found.searching) {
            content.setLoading(true)
        } else {
            val here = companion.state.value.position
            val list = ItemList.Builder()
            found.results.take(MAX_ON_MAP).forEachIndexed { index, place ->
                list.addItem(
                    Row.Builder()
                        .setTitle("${index + 1}. ${place.name}")
                        // En otra zona, lo que se sabe de él; la distancia al coche no dice nada.
                        .addText(if (found.elsewhere) PlaceFacts.describe(place, companion.language).ifEmpty { listOfNotNull(place.address ?: place.kind?.replaceFirstChar { it.uppercase() }) }.joinToString(" · ") else distance(here.distanceTo(place.position)))
                        .setOnClickListener { open(place) }
                        .build(),
                )
            }
            if (found.results.isEmpty()) list.setNoItemsMessage(carContext.getString(emptyMessage(companion, R.string.car_found_none)))
            content.setSingleList(list.build())
        }
        if (map == null) return content.build()
        return MapWithContentTemplate.Builder().setContentTemplate(content.build()).build()
    }

    private fun open(place: com.secretworld.auto.domain.Place) {
        screenManager.push(PlaceScreen(carContext, companion, images, place, talk, map, story = false))
    }

    private companion object {
        /** Los que caben en el mapa y en una lista del coche. */
        const val MAX_ON_MAP = 12
    }
}

internal fun icon(carContext: CarContext, res: Int): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()
