package com.secretworld.auto.feature.car

import android.content.Intent
import android.net.Uri
import android.util.Log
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

    private const val TAG = "SWCar"

    /** @return si el coche aceptó pasárselo al navegador. */
    fun to(carContext: CarContext, place: Place): Boolean {
        // Solo las coordenadas, sin texto de búsqueda: con «?q=» Google Maps enseña
        // el sitio con «Iniciar»; así arranca la ruta.
        val target = "${place.position.latitude},${place.position.longitude}"
        return open(carContext, "geo:$target")
    }

    /**
     * El itinerario entero, con las paradas intermedias, como lo entiende Google
     * Maps. Android Auto solo promete un destino: si no lo acepta, va la primera.
     */
    fun route(carContext: CarContext, stops: List<Place>): Boolean {
        val first = stops.firstOrNull() ?: return false
        if (stops.size == 1) return to(carContext, first)
        fun at(place: Place) = "${place.position.latitude},${place.position.longitude}"
        val uri = "google.navigation:q=${at(stops.last())}&waypoints=" +
            stops.dropLast(1).joinToString(Uri.encode("|")) { at(it) }
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri.toUri())
        return runCatching { carContext.startCarApp(intent) }
            .onSuccess { Log.i(TAG, "ruta con ${stops.size} paradas al navegador: $uri") }
            .map { true }
            .getOrElse {
                Log.w(TAG, "el coche no acepta la ruta con paradas; solo la primera", it)
                to(carContext, first)
            }
    }

    /** Un sitio por su nombre o un tipo de sitio: lo busca el navegador. */
    fun search(carContext: CarContext, query: String) {
        open(carContext, "geo:0,0?q=${Uri.encode(query)}")
    }

    private fun open(carContext: CarContext, uri: String): Boolean {
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri.toUri())
        return runCatching { carContext.startCarApp(intent) }.onFailure {
            CarToast.makeText(carContext, R.string.car_no_navigation, CarToast.LENGTH_LONG).show()
        }.isSuccess
    }
}
