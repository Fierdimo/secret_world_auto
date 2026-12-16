package com.secretworld.auto.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarPhotos
import com.secretworld.auto.feature.car.NightMap
import com.secretworld.auto.feature.car.PinSpread
import com.secretworld.auto.feature.car.R as CarR
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Un sitio en el mapa: con número si es una parada, o donde se come. */
internal data class MapPin(val place: Place, val number: Int? = null, val food: Boolean = false)

/**
 * Lo que se dibuja: los sitios, dónde está uno y, si es un itinerario, la línea
 * que los une. @param tour son las paradas de un itinerario: se ven todas y
 * ninguna tapa a otra; si no, las que no caben van saliendo al acercarse.
 * @param center de dónde es lo que se enseña: al llegar se ve lo de alrededor.
 */
internal data class MapScene(
    val pins: List<MapPin>,
    val me: Coordinates? = null,
    val path: List<Coordinates> = emptyList(),
    val tour: Boolean = false,
    val center: Coordinates? = null,
)

/** Lo que tapan el título y la ficha, y el margen hasta los sitios. En píxeles. */
internal data class MapRoom(val top: Int, val bottom: Int, val margin: Int)

/** El mapa que se mueve, a pantalla completa. No se puede leer en voz alta; las fichas, sí. */
@Composable
internal fun PlacesMap(scene: MapScene, selected: Int, room: MapRoom, onSelect: (Int) -> Unit, modifier: Modifier) {
    val select by rememberUpdatedState(onSelect)
    val map = rememberPinMap(scene, selected, room) { select(it) }
    MapFrame(map, modifier.clearAndSetSemantics {})
}

/**
 * Un mapa que dura lo que dure quien lo llama, aunque [MapFrame] salga de la
 * lista al desplazarla. @param onSelect sin él, el mapa es una estampa: ni se
 * mueve ni se toca.
 */
@Composable
internal fun rememberPinMap(scene: MapScene, selected: Int?, room: MapRoom, onSelect: ((Int) -> Unit)?): PinMap {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val map = remember { PinMap(context, scope, onSelect) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(map, lifecycle) {
        val view = map.view
        // Al añadirlo, el observador recibe los pasos que ya ha dado la pantalla.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            map.close()
        }
    }
    LaunchedEffect(map, scene, room) { map.show(scene, room) }
    LaunchedEffect(map, selected) { map.select(selected) }
    return map
}

@Composable
internal fun MapFrame(map: PinMap, modifier: Modifier) = AndroidView(
    {
        // Vuelve a la lista: puede seguir colgado del hueco de antes.
        map.view.also { (it.parent as? ViewGroup)?.removeView(it) }
    },
    modifier,
)

/** De quién son los mapas, que hay que decirlo. */
@Composable
internal fun MapCredit(modifier: Modifier) = Text(
    stringResource(CarR.string.car_map_credit),
    modifier.background(Night.copy(alpha = 0.6f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** El mapa de MapLibre y sus sitios. Todo en el hilo principal, que es como lo pide. */
internal class PinMap(private val context: Context, private val scope: CoroutineScope, private val onSelect: ((Int) -> Unit)?) {
    private val density = context.resources.displayMetrics.density
    private val photos = HashMap<String, Bitmap>()
    private val asked = HashSet<String>()
    /** De cuatro en cuatro: Wikimedia corta a quien pide todo de golpe. Las de Secret World, de ocho en ocho. */
    private val wikimedia = Semaphore(4)
    private val own = Semaphore(8)
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var scene: MapScene? = null
    private var room = MapRoom(0, 0, 0)
    private var selected: Int? = null
    private var selectedId: String? = null
    private var framed = false
    /** Se ha movido el mapa, o se ha ido a un sitio: ya no se encuadra todo. */
    private var moved = false
    private var closed = false

    val view: MapView = run {
        MapLibre.getInstance(context)
        // En textura, para que entre y salga con la pantalla; debajo, el color del fondo.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true).foregroundLoadColor(Night.toArgb()))
    }

    init {
        view.onCreate(null)
        view.getMapAsync { ready ->
            if (closed) return@getMapAsync
            map = ready
            ready.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false // Va en letra, en [MapCredit].
                if (onSelect == null) setAllGesturesEnabled(false)
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
            }
            if (onSelect != null) ready.addOnMapClickListener(::tapped)
            ready.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) moved = true }
            // Al acabar de moverse, las paradas que se tapan, otra vez una al lado de otra.
            ready.addOnCameraIdleListener { if (scene?.tour == true) draw() }
            // Solo las fotos de lo que se ve: en una ciudad hay cientos.
            view.addOnDidBecomeIdleListener { loadVisible() }
            frame()
            ready.setStyle(Style.Builder().fromUri(OsmEndpoints.PUBLIC_STYLE_NIGHT)) { loaded ->
                if (closed) return@setStyle
                style = loaded
                NightMap.brighten(loaded)
                addLayers(loaded)
                draw()
            }
        }
    }

    fun close() {
        closed = true
        map = null
        style = null
        view.onDestroy()
    }

    fun show(next: MapScene, space: MapRoom) {
        if (scene?.pins?.map { it.place.id } != next.pins.map { it.place.id }) moved = false
        scene = next
        room = space
        // Llega más con el mapa ya puesto: sigue elegido el mismo, y la cámara, donde estaba.
        selected = next.pins.indexOfFirst { it.place.id == selectedId }.takeIf { it >= 0 } ?: selected?.coerceAtMost(next.pins.lastIndex)
        if (if (next.tour) !moved else !framed) frame()
        draw()
        // Las primeras, ya; las demás, al verse.
        loadPhotos(if (next.tour) next.pins else next.pins.take(FIRST))
    }

    fun select(index: Int?) {
        val pins = scene?.pins.orEmpty()
        val before = selectedId
        val place = index?.let(pins::getOrNull)?.place
        if (index == selected && place?.id == before) return
        selected = index
        selectedId = place?.id
        draw()
        // La primera es la de llegar: se ve todo. Y si la de antes ya no está, no se ha ido a ninguna.
        if (before == null || place == null || place.id == before || pins.none { it.place.id == before }) return
        val ready = map ?: return
        val at = place.position
        moved = true
        ready.easeCamera(CameraUpdateFactory.newLatLngZoom(at.latLng(), ready.cameraPosition.zoom.coerceAtLeast(NEAR_ZOOM)), EASE_MS)
    }

    /** El itinerario entero, o lo más cercano y uno mismo, en el hueco que queda. */
    private fun frame() {
        val ready = map ?: return
        val now = scene ?: return
        val near = now.pins.filter { now.center == null || now.center.distanceTo(it.place.position) < NEAR_M }.ifEmpty { now.pins }
        val places = (if (now.tour) now.pins else near.take(FRAMED)).map { it.place.position }
        val points = (places + now.path + listOfNotNull(now.me)).distinct()
        if (points.isEmpty()) return
        framed = true
        if (points.size == 1) {
            ready.setPadding(0, room.top, 0, room.bottom)
            ready.moveCamera(CameraUpdateFactory.newLatLngZoom(points[0].latLng(), NEAR_ZOOM))
            return
        }
        val bounds = LatLngBounds.Builder().includes(points.map { it.latLng() }).build()
        ready.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, room.margin, room.top + room.margin, room.margin, room.bottom + room.margin))
        if (ready.cameraPosition.zoom > MAX_ZOOM) ready.moveCamera(CameraUpdateFactory.zoomTo(MAX_ZOOM))
    }

    private fun addLayers(loaded: Style) {
        listOf(ROUTE, ME, PLACES, CHOSEN).forEach { loaded.addSource(GeoJsonSource(it)) }
        // Un halo ancho y la línea encima, como en el coche.
        loaded.addLayer(
            LineLayer("$ROUTE-halo", ROUTE).withProperties(
                PropertyFactory.lineColor(Gold.toArgb()), PropertyFactory.lineOpacity(0.35f),
                PropertyFactory.lineWidth(12f), PropertyFactory.lineBlur(5f),
                PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
            ),
        )
        loaded.addLayer(
            LineLayer("$ROUTE-line", ROUTE).withProperties(
                PropertyFactory.lineColor(Gold.toArgb()), PropertyFactory.lineWidth(3.5f),
                PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
            ),
        )
        loaded.addLayer(
            CircleLayer(ME, ME).withProperties(
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleColor(HERE.toArgb()),
                PropertyFactory.circleStrokeWidth(2.5f),
                PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
            ),
        )
        // Los que se taparían no se pintan: al acercarse van saliendo. Las paradas, siempre.
        val all = scene?.tour == true
        loaded.addLayer(
            SymbolLayer(PLACES, PLACES).withProperties(
                PropertyFactory.iconImage(Expression.get(ICON)),
                PropertyFactory.iconPadding(0f),
                PropertyFactory.iconAllowOverlap(all),
                PropertyFactory.iconIgnorePlacement(all),
                PropertyFactory.symbolSortKey(Expression.get(INDEX)),
            ),
        )
        loaded.addLayer(
            SymbolLayer(CHOSEN, CHOSEN).withProperties(
                PropertyFactory.iconImage(Expression.get(ICON)),
                PropertyFactory.iconAllowOverlap(true),
            ),
        )
    }

    private fun draw() {
        val loaded = style ?: return
        val ready = map ?: return
        val now = scene ?: return
        val exact = now.pins.map { it.place.position }
        val at = if (now.tour) PinSpread.place(ready.projection, exact, (STOP_DP * 2 + 4) * density) else exact.map { it.latLng() }
        val features = now.pins.mapIndexed { index, pin ->
            val big = index == selected
            val photo = photos[pin.place.id]
            val id = "${pin.place.id}-${pin.number}-${pin.food}-$big-${photo != null}"
            if (loaded.getImage(id) == null) loaded.addImage(id, marker(pin, photo, big, now.tour))
            Feature.fromGeometry(Point.fromLngLat(at[index].longitude, at[index].latitude)).apply {
                addStringProperty(ICON, id)
                addNumberProperty(INDEX, index)
            }
        }
        fun fill(source: String, with: List<Feature>) = loaded.getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(with))
        fill(ROUTE, if (now.path.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(now.path.map { it.point() }))))
        fill(ME, listOfNotNull(now.me?.let { Feature.fromGeometry(it.point()) }))
        fill(PLACES, features.filterIndexed { i, _ -> i != selected })
        fill(CHOSEN, listOfNotNull(selected?.let(features::getOrNull)))
    }

    private fun loadVisible() {
        val ready = map ?: return
        val pins = scene?.pins ?: return
        if (closed || style == null) return
        val seen = ready.queryRenderedFeatures(RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()), CHOSEN, PLACES)
        loadPhotos(seen.map { it.getNumberProperty(INDEX).toInt() }.distinct().sorted().mapNotNull(pins::getOrNull))
    }

    /** Del primero al último, cada una una vez. */
    private fun loadPhotos(pins: List<MapPin>) {
        val language = VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH
        pins.filter { !it.food && asked.add(it.place.id) }.forEach { pin ->
            scope.launch {
                val photo = (if (pin.place.isFromWikipedia) wikimedia else own).withPermit { runCatching { CarPhotos.get(context).load(pin.place, language) }.getOrNull() } ?: return@launch
                photos[pin.place.id] = photo
                draw()
            }
        }
    }

    private fun tapped(at: LatLng): Boolean {
        val ready = map ?: return false
        val point = ready.projection.toScreenLocation(at)
        val reach = 8 * density
        val hit = ready.queryRenderedFeatures(RectF(point.x - reach, point.y - reach, point.x + reach, point.y + reach), CHOSEN, PLACES).firstOrNull() ?: return false
        onSelect?.invoke(hit.getNumberProperty(INDEX).toInt())
        return true
    }

    /** La foto en un círculo con borde dorado, con su número si es una parada; el elegido, más grande. */
    private fun marker(pin: MapPin, photo: Bitmap?, big: Boolean, tour: Boolean): Bitmap {
        val radius = (if (big) BIG_DP else if (tour) STOP_DP else PLACE_DP) * density
        val ring = (if (big) 3.5f else 2f) * density
        val badge = (if (big) 10f else 8f) * density
        val color = (if (pin.food) Patina else Gold).toArgb()
        // Cuadrado y con el círculo en el centro, que es lo que cae sobre el sitio.
        val side = (radius * 2 + (if (pin.number != null) badge else 0f) + 4 * density).toInt()
        val bitmap = createBitmap(side, side)
        bitmap.density = context.resources.displayMetrics.densityDpi
        val canvas = Canvas(bitmap)
        val c = side / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.argb(90, 0, 0, 0)
        canvas.drawCircle(c, c + density, radius, paint)
        paint.color = color
        canvas.drawCircle(c, c, radius, paint)
        val inner = radius - ring
        if (photo == null) {
            paint.color = Night.toArgb()
            canvas.drawCircle(c, c, inner, paint)
            when {
                pin.food -> ContextCompat.getDrawable(context, R.drawable.ic_food)?.mutate()?.apply {
                    val half = (inner * 0.65f).toInt()
                    setTint(color)
                    setBounds(c.toInt() - half, c.toInt() - half, c.toInt() + half, c.toInt() + half)
                    draw(canvas)
                }
                pin.number != null -> canvas.number(pin.number, c, c, inner * 1.1f, color)
                else -> {
                    paint.color = color
                    canvas.drawCircle(c, c, inner * 0.3f, paint)
                }
            }
            return bitmap
        }
        val scale = inner * 2 / min(photo.width, photo.height)
        val picture = Paint(Paint.ANTI_ALIAS_FLAG)
        picture.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(c - photo.width * scale / 2, c - photo.height * scale / 2)
                },
            )
        }
        canvas.drawCircle(c, c, inner, picture)
        if (pin.number != null) {
            // Abajo a la derecha, como en el sendero de paradas.
            val at = c + radius * 0.72f
            paint.color = color
            canvas.drawCircle(at, at, badge, paint)
            canvas.number(pin.number, at, at, badge * 1.3f, Night.toArgb())
        }
        return bitmap
    }

    private fun Canvas.number(number: Int, x: Float, y: Float, size: Float, color: Int) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = size
            this.color = color
        }
        drawText("$number", x, y - (text.ascent() + text.descent()) / 2, text)
    }

    private companion object {
        const val ROUTE = "sw-ruta"
        const val ME = "sw-yo"
        const val PLACES = "sw-lugares"
        const val CHOSEN = "sw-elegido"
        const val ICON = "icono"
        const val INDEX = "puesto"
        /** Los radios: uno de alrededor, una parada y el elegido. */
        const val PLACE_DP = 23f
        const val STOP_DP = 19f
        const val BIG_DP = 33f
        /** Los que se encuadran al llegar. */
        const val FRAMED = 8
        const val FIRST = 12
        /** Al llegar a una ciudad no se encuadra Windsor, aunque sea de lo más conocido. */
        const val NEAR_M = 6_000.0
        const val NEAR_ZOOM = 14.5
        const val MAX_ZOOM = 16.0
        const val EASE_MS = 500
        /** El azul de «estás aquí» de cualquier mapa. */
        val HERE = Color(0xFF3D9CFF)
    }
}

private fun Coordinates.latLng() = LatLng(latitude, longitude)

private fun Coordinates.point(): Point = Point.fromLngLat(longitude, latitude)
