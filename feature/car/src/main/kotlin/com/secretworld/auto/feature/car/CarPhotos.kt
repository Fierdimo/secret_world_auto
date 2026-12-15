package com.secretworld.auto.feature.car

import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.edit
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.secretworld.auto.core.data.PlaceImages
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import okhttp3.OkHttpClient

/**
 * De dónde salen las fotos: se buscan, se bajan y se quedan en el disco. Una sola
 * para toda la app: la pantalla del coche ([CarImages]), la del teléfono y lo que se guarda para cuando no
 * haya red ([CarOffline]) usan la misma caché.
 */
class CarPhotos private constructor(private val context: Context) {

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

    /** La foto de [place], lista para el coche, o `null` si no hay o no se pudo traer. El teléfono la pide más grande. */
    suspend fun load(place: Place, language: VoiceLanguage, sizePx: Int = SIZE_PX): Bitmap? {
        val url = urlOf(place, language) ?: return null
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(sizePx)
            // Un mapa de bits en la GPU no se puede mandar al coche.
            .allowHardware(false)
            .build()
        return (loader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    /** La deja en el disco, para cuando no haya red. */
    suspend fun store(place: Place, language: VoiceLanguage): Boolean {
        val url = urlOf(place, language) ?: return false
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(SIZE_PX)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        return loader.execute(request) is SuccessResult
    }

    private suspend fun urlOf(place: Place, language: VoiceLanguage): String? =
        place.imageUrl ?: runCatching { finder.find(place, language) }.getOrNull()

    companion object {
        private const val SIZE_PX = 256
        private const val USER_AGENT = "SecretWorldAuto/0.1 (https://sworld.co.uk; android auto)"

        @Volatile private var instance: CarPhotos? = null

        fun get(context: Context): CarPhotos = instance ?: synchronized(this) {
            instance ?: CarPhotos(context.applicationContext).also { instance = it }
        }
    }
}
