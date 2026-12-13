package com.secretworld.auto.feature.car

import android.content.Context
import android.graphics.Bitmap
import androidx.car.app.model.CarIcon
import androidx.core.content.edit
import androidx.core.graphics.drawable.IconCompat
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.secretworld.auto.core.data.PlaceImages
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Las fotos de los sitios, para el coche.
 *
 * Las plantillas de Android Auto no cargan imágenes de internet: hay que darles
 * el mapa de bits ya hecho, y pequeño, porque viaja del móvil al coche. Se
 * guardan por sitio y se avisa con [loaded] para que la pantalla se redibuje.
 */
class CarImages(private val context: Context, private val scope: CoroutineScope, private val language: VoiceLanguage) {

    private val prefs = context.getSharedPreferences("car_place_images", Context.MODE_PRIVATE)

    /** Para los sitios que no traen foto: la buscan igual que la app de Pleos. */
    private val finder = PlaceImages(object : PlaceImages.Memory {
        override fun get(id: String): String? = prefs.getString(id, null)
        override fun put(id: String, url: String) = prefs.edit { putString(id, url) }
    })

    // Wikimedia devuelve 403 a quien no se identifica.
    private val loader = ImageLoader.Builder(context)
        .components {
            add(
                OkHttpNetworkFetcherFactory(
                    callFactory = {
                        OkHttpClient.Builder()
                            .addInterceptor { chain ->
                                chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
                            }
                            .build()
                    },
                ),
            )
        }
        .build()

    private val icons = mutableMapOf<String, CarIcon>()
    private val bitmaps = mutableMapOf<String, Bitmap>()
    private val asked = mutableSetOf<String>()
    private val _loaded = MutableStateFlow(0)

    /** Cambia cada vez que llega una foto. */
    val loaded: StateFlow<Int> = _loaded.asStateFlow()

    fun icon(place: Place): CarIcon? = synchronized(icons) { icons[place.id] }

    /** La misma foto, para pintarla en el mapa propio. */
    fun bitmap(place: Place): Bitmap? = synchronized(icons) { bitmaps[place.id] }

    /** Pide las fotos de [places] que falten. */
    fun request(places: List<Place>) {
        places.filter { asked.add(it.id) }.forEach { place ->
            scope.launch {
                val url = place.imageUrl ?: runCatching { finder.find(place, language) }.getOrNull() ?: return@launch
                val bitmap = load(url) ?: return@launch
                val icon = CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
                synchronized(icons) {
                    icons[place.id] = icon
                    bitmaps[place.id] = bitmap
                }
                _loaded.update { it + 1 }
            }
        }
    }

    private suspend fun load(url: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(SIZE_PX)
            // Un mapa de bits en la GPU no se puede mandar al coche.
            .allowHardware(false)
            .build()
        return (loader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    private companion object {
        const val SIZE_PX = 256
        const val USER_AGENT = "SecretWorldAuto/0.1 (https://sworld.co.uk; android auto)"
    }
}
