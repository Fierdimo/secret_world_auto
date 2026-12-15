package com.secretworld.auto.feature.car

import android.content.Context
import android.graphics.Bitmap
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Las fotos de los sitios, para el coche.
 *
 * Las plantillas de Android Auto no cargan imágenes de internet: hay que darles
 * el mapa de bits ya hecho, y pequeño, porque viaja del móvil al coche. Se
 * guardan por sitio y se avisa con [loaded] para que la pantalla se redibuje.
 */
class CarImages(context: Context, private val scope: CoroutineScope, private val language: VoiceLanguage) {

    private val photos = CarPhotos.get(context)

    private val icons = mutableMapOf<String, CarIcon>()
    private val bitmaps = mutableMapOf<String, Bitmap>()
    private val asked = mutableSetOf<String>()
    /** Las que no llegaron: si fue por la red, se vuelven a pedir cuando vuelva ([retry]). */
    private val missing = mutableSetOf<String>()
    private val _loaded = MutableStateFlow(0)

    /** Cambia cada vez que llega una foto. */
    val loaded: StateFlow<Int> = _loaded.asStateFlow()

    fun icon(place: Place): CarIcon? = synchronized(icons) { icons[place.id] }

    /** La misma foto, para pintarla en el mapa propio. */
    fun bitmap(place: Place): Bitmap? = synchronized(icons) { bitmaps[place.id] }

    /** Volvió la red: lo que no llegó se puede pedir otra vez. */
    fun retry() {
        if (missing.isEmpty()) return
        asked -= missing
        missing.clear()
        _loaded.update { it + 1 }
    }

    /** Pide las fotos de [places] que falten. */
    fun request(places: List<Place>) {
        places.filter { asked.add(it.id) }.forEach { place ->
            scope.launch {
                val bitmap = photos.load(place, language)
                if (bitmap == null) {
                    missing += place.id
                    return@launch
                }
                val icon = CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
                synchronized(icons) {
                    icons[place.id] = icon
                    bitmaps[place.id] = bitmap
                }
                _loaded.update { it + 1 }
            }
        }
    }
}
