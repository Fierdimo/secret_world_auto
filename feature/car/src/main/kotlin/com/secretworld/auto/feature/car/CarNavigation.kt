package com.secretworld.auto.feature.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.secretworld.auto.domain.Place

/**
 * La ruta, al navegador del coche: Google Maps, Waze o el que tenga el
 * conductor. Secret World no traza rutas; cuenta lo que hay por el camino.
 */
internal object CarNavigation {

    fun to(carContext: CarContext, place: Place) {
        val label = Uri.encode(place.name)
        val target = "${place.position.latitude},${place.position.longitude}"
        open(carContext, "geo:$target?q=$target($label)")
    }

    /** Un sitio por su nombre o un tipo de sitio: lo busca el navegador. */
    fun search(carContext: CarContext, query: String) = open(carContext, "geo:0,0?q=${Uri.encode(query)}")

    private fun open(carContext: CarContext, uri: String) {
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri.toUri())
        runCatching { carContext.startCarApp(intent) }.onFailure {
            CarToast.makeText(carContext, R.string.car_no_navigation, CarToast.LENGTH_LONG).show()
        }
    }
}

/** Junto al mapa propio: moverlo y volver a verlo todo. */
internal fun mapControls(carContext: CarContext, map: CarMap): androidx.car.app.navigation.model.MapController {
    val recenter = Action.Builder()
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_recenter)).build())
        .setOnClickListener { map.recenter() }
        .build()
    return androidx.car.app.navigation.model.MapController.Builder()
        .setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).addAction(recenter).build())
        .build()
}
