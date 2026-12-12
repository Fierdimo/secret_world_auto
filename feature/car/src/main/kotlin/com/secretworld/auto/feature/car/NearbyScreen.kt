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
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import androidx.car.app.model.Place as CarPlace

/**
 * Lo que hay alrededor, del más cercano al más lejano, con el mapa que dibuja el
 * coche. La lista sigue al coche: cambia cada pocos cientos de metros.
 */
class NearbyScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val talk: () -> Unit,
) : Screen(carContext) {

    init {
        lifecycleScope.launch {
            combine(companion.nearby, companion.loading, images.loaded) { places, _, _ -> places }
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

    override fun onGetTemplate(): Template {
        val places = companion.nearby.value
        val here = companion.state.value.position
        val builder = PlaceListMapTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_title))
            .setHeaderAction(Action.APP_ICON)
            .setCurrentLocationEnabled(hasLocation())
            .setActionStrip(micStrip(carContext, talk))
        if (places.isEmpty() && companion.loading.value) return builder.setLoading(true).build()

        val list = ItemList.Builder()
        if (places.isEmpty()) list.setNoItemsMessage(carContext.getString(R.string.car_nothing_near))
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
                .setOnClickListener { screenManager.push(PlaceScreen(carContext, companion, images, place, talk)) }
            list.addItem(row.build())
        }
        return builder.setItemList(list.build()).build()
    }

    private fun hasLocation(): Boolean =
        carContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            carContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MIN_REFRESH_MS = 5_000L
    }
}

/** La distancia, en las unidades del coche: la formatea él. */
internal fun distance(meters: Double): CharSequence {
    val text = SpannableString(" ")
    val value = if (meters < 1_000) Distance.create(meters, Distance.UNIT_METERS) else Distance.create(meters / 1_000, Distance.UNIT_KILOMETERS)
    text.setSpan(DistanceSpan.create(value), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    return text
}

internal fun shortSummary(text: String?, maxChars: Int = 240): String? {
    val clean = text?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (clean.length <= maxChars) return clean
    val cut = clean.take(maxChars)
    val sentence = cut.lastIndexOf(". ").takeIf { it > maxChars / 2 }
    return if (sentence != null) cut.take(sentence + 1) else cut.substringBeforeLast(' ') + "…"
}
