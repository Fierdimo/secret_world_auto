package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.DayPart
import com.secretworld.auto.domain.Interest
import com.secretworld.auto.domain.ItineraryRequest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Lo que se pregunta para armar un itinerario, para contestarlo tocando además
 * de hablando: cuánto tiempo hay o qué apetece. Con una respuesta basta; luego
 * se queda cargando hasta que sale la propuesta.
 */
internal class ItineraryQuestionScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val map: CarMap?,
) : Screen(carContext) {

    /** Si se fue porque ya se contestó: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        lifecycleScope.launch { companion.question.filterNotNull().collect { invalidate() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeQuestion()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val question = companion.question.value
        val title = when (question) {
            CarItineraries.Question.TIME -> R.string.car_how_long
            CarItineraries.Question.INTERESTS -> R.string.car_what_you_like
            else -> R.string.car_itinerary
        }
        val content = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(carContext.getString(title)).setStartHeaderAction(Action.BACK).build())
        when (question) {
            CarItineraries.Question.TIME -> content.setSingleList(times())
            CarItineraries.Question.INTERESTS -> content.setSingleList(interests())
            else -> content.setLoading(true)
        }
        return if (map == null) content.build() else MapWithContentTemplate.Builder().setContentTemplate(content.build()).build()
    }

    private fun times(): ItemList {
        val list = ItemList.Builder()
        HOURS.forEach { hours ->
            list.addItem(row(carContext.resources.getQuantityString(R.plurals.car_hours, hours, hours), ItineraryRequest(minutes = hours * 60)))
        }
        list.addItem(row(carContext.getString(R.string.car_all_day), ItineraryRequest(dayPart = DayPart.FULL_DAY)))
        return list.build()
    }

    private fun interests(): ItemList {
        val list = ItemList.Builder().addItem(row(carContext.getString(R.string.car_like_all), ItineraryRequest()))
        Interest.entries.forEach { interest ->
            val name = when (interest) {
                Interest.HISTORY -> R.string.car_like_history
                Interest.ART -> R.string.car_like_art
                Interest.RELIGION -> R.string.car_like_religion
                Interest.NATURE -> R.string.car_like_nature
                Interest.CITY -> R.string.car_like_city
            }
            list.addItem(row(carContext.getString(name), ItineraryRequest(interests = setOf(interest))))
        }
        return list.build()
    }

    private fun row(title: String, answer: ItineraryRequest): Row =
        Row.Builder().setTitle(title).setOnClickListener { companion.fillItinerary(answer) }.build()

    private companion object {
        val HOURS = listOf(1, 2, 3, 4)
    }
}

/** Terminar a medio recorrido se confirma: el icono está al lado de otros y se toca conduciendo. */
internal class EndItineraryScreen(carContext: CarContext, private val companion: CarCompanion) : Screen(carContext) {

    init {
        // Si se termina hablando, aquí no queda nada que preguntar.
        lifecycleScope.launch { companion.itinerary.collect { if (it?.tour == null) finish() } }
    }

    override fun onGetTemplate(): Template {
        val content = MessageTemplate.Builder(carContext.getString(R.string.car_finish_question))
            .setHeader(Header.Builder().setTitle(carContext.getString(R.string.car_itinerary)).setStartHeaderAction(Action.BACK).build())
            .addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_finish))
                    .setFlags(Action.FLAG_PRIMARY)
                    .setOnClickListener { companion.endItinerary() }
                    .build(),
            )
            .addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_keep_going))
                    .setOnClickListener(::finish)
                    .build(),
            )
            .build()
        // Solo se llega desde el recorrido sobre el mapa propio.
        return MapWithContentTemplate.Builder().setContentTemplate(content).build()
    }
}
