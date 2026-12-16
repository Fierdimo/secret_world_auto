package com.secretworld.auto.phone

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.secretworld.auto.domain.Coordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Un sitio al que ir, para empezar sin escribir nada. Son solo una muestra: se
 * puede crear un itinerario en cualquier ciudad. La foto va dentro de la app —es
 * lo primero que se ve, también sin red— y es de dominio público o CC0: ver
 * `phone/licenses/destinations.md`.
 */
internal enum class Destination(@StringRes val city: Int, private val countryCode: String, @DrawableRes val photo: Int, val position: Coordinates) {
    LONDON(R.string.city_london, "GB", R.drawable.city_london, Coordinates(51.5074, -0.1278)),
    ROME(R.string.city_rome, "IT", R.drawable.city_rome, Coordinates(41.8933, 12.4829)),
    PARIS(R.string.city_paris, "FR", R.drawable.city_paris, Coordinates(48.8566, 2.3522)),
    NEW_YORK(R.string.city_new_york, "US", R.drawable.city_new_york, Coordinates(40.7484, -73.9857)),
    FLORENCE(R.string.city_florence, "IT", R.drawable.city_florence, Coordinates(43.7696, 11.2558)),
    BARCELONA(R.string.city_barcelona, "ES", R.drawable.city_barcelona, Coordinates(41.3870, 2.1701)),
    KYOTO(R.string.city_kyoto, "JP", R.drawable.city_kyoto, Coordinates(35.0037, 135.7751)),
    ISTANBUL(R.string.city_istanbul, "TR", R.drawable.city_istanbul, Coordinates(41.0082, 28.9784)),
    SEVILLE(R.string.city_seville, "ES", R.drawable.city_seville, Coordinates(37.3861, -5.9926)),
    CARTAGENA(R.string.city_cartagena, "CO", R.drawable.city_cartagena, Coordinates(10.4236, -75.5483));

    /** El país, en el idioma del teléfono. */
    val country: String get() = Locale.Builder().setRegion(countryCode).build().displayCountry
}

@Composable
internal fun DestinationPhoto(destination: Destination, modifier: Modifier) = OwnPhoto(destination.photo, modifier)

/** Una foto de las que van en la app, leída fuera del hilo principal: al deslizar no da tirones. */
@Composable
internal fun OwnPhoto(@DrawableRes photo: Int, modifier: Modifier) {
    val resources = LocalContext.current.resources
    val image by produceState<ImageBitmap?>(null, photo) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeResource(resources, photo)?.asImageBitmap() }
    }
    val shown by animateFloatAsState(if (image != null) 1f else 0f, tween(200), label = "foto propia")
    Box(modifier) {
        image?.let { Image(it, contentDescription = null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }, Alignment.Center, ContentScale.Crop) }
    }
}
