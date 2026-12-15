package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * Una lista entera, a pantalla completa, para cuando se pide verla: los sitios
 * de alrededor o las paradas del itinerario. Lo normal es el mapa con un
 * resumen corto; esto es el detalle.
 */
internal class CarListScreen(
    carContext: CarContext,
    private val title: () -> String,
    private val talk: () -> Unit,
    updates: Flow<Any?>,
    /** Con el mapa propio, la lista va en la tarjeta de un lado, como las demás. */
    private val map: CarMap? = null,
    /** Lo que enseña el mapa mientras se ve la lista; sin ello, se queda como estaba. */
    scene: Flow<CarMap.Scene>? = null,
    private val items: (CarListScreen) -> ItemList,
) : Screen(carContext) {

    init {
        if (map != null && scene != null) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) { scene.collect(map::show) }
            }
        }
        lifecycleScope.launch {
            updates.conflate().collect {
                invalidate()
                // El coche limita cuántas veces se cambia una plantilla.
                delay(MIN_REFRESH_MS)
            }
        }
    }

    override fun onGetTemplate(): Template {
        val content = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(title()).setStartHeaderAction(Action.BACK).build())
            .setSingleList(items(this))
            .build()
        if (map == null) return content
        return MapWithContentTemplate.Builder().setContentTemplate(content).build()
    }

    private companion object {
        const val MIN_REFRESH_MS = 3_000L
    }
}
