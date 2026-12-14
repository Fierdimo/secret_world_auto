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
import com.secretworld.auto.domain.Phrasebook
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * «Mis itinerarios», como en Pleos: arriba, empezar uno nuevo (sugerido o a
 * mano); debajo, los guardados. En el mapa, dónde empieza cada uno, con su
 * número. Tocar uno —en la lista o en el mapa— lo abre con su recorrido, listo
 * para empezar. También se elige hablando ("el segundo", "el del castillo").
 */
class SavedItinerariesScreen internal constructor(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
    private val map: CarMap?,
) : Screen(carContext) {

    /** Si se fue porque ya se eligió: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        lifecycleScope.launch { companion.savedItineraries.filterNotNull().collect { invalidate() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeLibrary()
            }
        })
        map?.let { own ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.savedItineraries.filterNotNull(), companion.state, images.loaded) { saved, state, _ ->
                        CarMap.Scene(
                            pins = saved.mapIndexed { index, item -> CarMap.Pin(item.proposal.stops.first(), number = index + 1) },
                            me = state.position,
                            withMe = saved.isEmpty(),
                        )
                    }.collect(own::show)
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    own.onPinClick = { place ->
                        val index = companion.savedItineraries.value.orEmpty().indexOfFirst { it.proposal.stops.first().id == place.id }
                        if (index >= 0) companion.openSaved(index)
                    }
                    try { awaitCancellation() } finally { own.onPinClick = null }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val saved = companion.savedItineraries.value.orEmpty()
        val list = ItemList.Builder()
        list.addItem(
            Row.Builder()
                .setTitle(carContext.getString(R.string.car_new_suggested))
                .setImage(icon(R.drawable.ic_car_suggested))
                .setOnClickListener { companion.suggestItinerary() }
                .build(),
        )
        list.addItem(
            Row.Builder()
                .setTitle(carContext.getString(R.string.car_new_manual))
                .setImage(icon(R.drawable.ic_car_manual))
                .setOnClickListener {
                    screenManager.push(stopPicker(carContext, companion, images, talk))
                    companion.startManualItinerary()
                }
                .build(),
        )
        saved.forEachIndexed { index, item ->
            val plan = item.proposal
            val row = Row.Builder()
                .setTitle("${index + 1}. ${plan.stops.first().name}")
                .setImage(icon(R.drawable.ic_car_route))
                .addText(
                    carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size) +
                        " · " + Phrasebook.spokenDuration(plan.minutes * 60.0, companion.language),
                )
                .setOnClickListener { companion.openSaved(index) }
            list.addItem(row.build())
        }
        val content = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(carContext.getString(R.string.car_saved)).setStartHeaderAction(Action.BACK).build())
            .setSingleList(list.build())
            .build()
        if (map == null) return content
        return MapWithContentTemplate.Builder().setContentTemplate(content).build()
    }

    /** Un icono por tipo de fila, no fotos: sugerido, a mano o uno guardado. */
    private fun icon(res: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()
}
