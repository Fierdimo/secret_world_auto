package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Phrasebook
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Los itinerarios guardados, mientras se elige uno. Se dicen en voz alta y se
 * elige hablando ("el segundo", "el del castillo"); tocar uno lo empieza.
 */
class SavedItinerariesScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val talk: () -> Unit,
) : Screen(carContext) {

    /** Si se fue porque ya se eligió: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        lifecycleScope.launch { companion.savedItineraries.filterNotNull().collect { invalidate() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeItinerary()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val saved = companion.savedItineraries.value.orEmpty()
        val list = ItemList.Builder()
        saved.forEachIndexed { index, item ->
            val plan = item.proposal
            list.addItem(
                Row.Builder()
                    .setTitle("${index + 1}. ${plan.stops.first().name}")
                    .addText(
                        carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size) +
                            " · " + Phrasebook.spokenDuration(plan.minutes * 60.0, companion.language),
                    )
                    .setOnClickListener { companion.startSaved(index) }
                    .build(),
            )
        }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_saved))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .setActionStrip(micStrip(carContext, talk))
            .build()
    }
}
