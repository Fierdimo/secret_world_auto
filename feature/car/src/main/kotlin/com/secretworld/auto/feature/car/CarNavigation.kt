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

    /** @return si el coche aceptó pasárselo al navegador. */
    fun to(carContext: CarContext, place: Place): Boolean {
        // Solo las coordenadas, sin texto de búsqueda: con «?q=» Google Maps enseña
        // el sitio con «Iniciar»; así arranca la ruta.
        val target = "${place.position.latitude},${place.position.longitude}"
        return open(carContext, "geo:$target")
    }

    /**
     * Lo que queda del itinerario: al navegador va la parada de ahora. Android Auto
     * solo acepta «geo:», un destino; las demás se mandan al llegar a cada una.
     */
    fun route(carContext: CarContext, stops: List<Place>): Boolean =
        stops.firstOrNull()?.let { to(carContext, it) } ?: false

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
