package com.secretworld.auto.feature.car

import android.app.Presentation
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.core.graphics.createBitmap
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.core.data.OsmRouter
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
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
import kotlin.math.log2
import kotlin.math.min

/**
 * El mapa propio en la pantalla del coche: el de Pleos, de **OpenStreetMap**
 * con **MapLibre**, pintado en la superficie que da el coche
 * (MapWithContentTemplate). El mapa vive en una pantalla virtual que vuelca en
 * esa superficie. Encima, la ruta por calles de parada en parada, cada parada
 * con su foto y su número, la que toca ahora más grande y el coche.
 *
 * Todo en el hilo principal: ahí llegan las llamadas del coche y ahí quiere
 * MapLibre que se le hable.
 */
internal class CarMap(private val carContext: CarContext, private val images: CarImages) : SurfaceCallback {

    /** Lo que se dibuja: las paradas, cuál toca (si el recorrido está en marcha) y dónde va el coche. */
    data class Scene(val stops: List<Place>, val current: Int?, val me: Coordinates?)

    private val scope = MainScope()
    private val router = OsmRouter(OsmEndpoints())

    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var styleNight: Boolean? = null
    private var dpi = DEFAULT_DPI
    private var size = Rect()
    private var visible: Rect? = null
    private var attribution: TextView? = null

    private var scene: Scene? = null
    private var path: List<Coordinates> = emptyList()
    private var routedFor: List<String>? = null
    private var routing: Job? = null
    /** Para qué se encuadró la cámara la última vez: si no cambia, no se vuelve a encuadrar. */
    private var framedFor: Any? = null
    /** El conductor movió el mapa: hasta que cambie la escena o pida centrar, la cámara es suya. */
    private var moved = false

    fun attach() = carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)

    fun detach() {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        tearDown()
        scope.cancel()
    }

    /** Lo que hay que enseñar ahora. Barato si nada cambió: solo mueve el coche. */
    fun show(next: Scene) {
        val stopsChanged = scene?.stops?.map { it.id } != next.stops.map { it.id }
        val currentChanged = scene?.current != next.current
        scene = next
        if (stopsChanged || currentChanged) moved = false
        route(next.stops)
        draw()
    }

    /** El coche pasó a modo día o noche: el mapa cambia de estilo. */
    fun refresh() = draw()

    /** Volver a ver todo el itinerario tras mover el mapa. */
    fun recenter() {
        moved = false
        framedFor = null
        draw()
    }

    // --- La superficie del coche ---

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        val surface = container.surface ?: return
        tearDown()
        dpi = container.dpi.takeIf { it > 0 } ?: DEFAULT_DPI
        size = Rect(0, 0, container.width, container.height)
        val virtual = carContext.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "SecretWorldMap", container.width, container.height, dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        display = virtual
        MapLibre.getInstance(carContext)
        val shown = Presentation(carContext, virtual.display)
        val context = shown.context
        val view = MapView(context)
        view.onCreate(null)
        // La atribución de OpenStreetMap, en letra: el botón de MapLibre no se puede tocar aquí.
        val credit = TextView(context).apply {
            text = context.getString(R.string.car_map_credit)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(11f))
            setPadding(px(6f).toInt(), px(2f).toInt(), px(6f).toInt(), px(2f).toInt())
        }
        attribution = credit
        shown.setContentView(
            FrameLayout(context).apply {
                addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                addView(credit, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END))
            },
        )
        runCatching { shown.show() }.onFailure {
            Log.w(TAG, "no se pudo enseñar el mapa", it)
            view.onDestroy()
            virtual.release()
            display = null
            return
        }
        presentation = shown
        mapView = view
        view.onStart()
        view.onResume()
        view.getMapAsync { ready ->
            if (mapView !== view) return@getMapAsync
            ready.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                setAllGesturesEnabled(false)
            }
            map = ready
            loadStyle()
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        tearDown()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea)
        placeCredit()
        framedFor = null
        draw()
    }

    override fun onStableAreaChanged(stableArea: Rect) = Unit

    override fun onScroll(distanceX: Float, distanceY: Float) {
        val ready = map ?: return
        moved = true
        ready.scrollBy(-distanceX, -distanceY, 0)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        val ready = map ?: return
        moved = true
        // El coche manda -1 en las coordenadas cuando el zoom viene de un botón: al centro.
        val focus = if (focusX < 0 || focusY < 0) null else android.graphics.Point(focusX.toInt(), focusY.toInt())
        val zoom = log2(scaleFactor.toDouble())
        ready.moveCamera(if (focus == null) CameraUpdateFactory.zoomBy(zoom) else CameraUpdateFactory.zoomBy(zoom, focus))
    }

    override fun onFling(velocityX: Float, velocityY: Float) = Unit

    private fun tearDown() {
        mapView?.let { view ->
            view.onPause()
            view.onStop()
            view.onDestroy()
        }
        runCatching { presentation?.dismiss() }
        display?.release()
        mapView = null
        map = null
        style = null
        styleNight = null
        presentation = null
        display = null
        attribution = null
        framedFor = null
    }

    // --- Estilo, capas y dibujo ---

    private fun loadStyle() {
        val ready = map ?: return
        val night = carContext.isDarkMode
        styleNight = night
        style = null
        ready.setStyle(Style.Builder().fromUri(if (night) OsmEndpoints.PUBLIC_STYLE_NIGHT else OsmEndpoints.PUBLIC_STYLE_DAY)) { loaded ->
            if (map !== ready || styleNight != night) return@setStyle
            // Los nombres de las calles se quedan, que ayudan a situarse; los de comercios, no.
            loaded.layers.filterIsInstance<SymbolLayer>()
                .filter { it.id.contains("poi", ignoreCase = true) }
                .forEach { loaded.removeLayer(it) }
            loaded.addSource(GeoJsonSource(ROUTE))
            loaded.addSource(GeoJsonSource(STOPS))
            loaded.addSource(GeoJsonSource(ME))
            val gold = if (night) GOLD_NIGHT else GOLD_DAY
            // Un halo ancho y la línea encima, como en Pleos.
            loaded.addLayer(
                LineLayer("$ROUTE-halo", ROUTE).withProperties(
                    PropertyFactory.lineColor(gold), PropertyFactory.lineOpacity(0.35f),
                    PropertyFactory.lineWidth(px(14f)), PropertyFactory.lineBlur(px(5f)),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            loaded.addLayer(
                LineLayer("$ROUTE-line", ROUTE).withProperties(
                    PropertyFactory.lineColor(gold), PropertyFactory.lineWidth(px(4f)),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            loaded.addLayer(
                CircleLayer(ME, ME).withProperties(
                    PropertyFactory.circleColor(ME_BLUE), PropertyFactory.circleRadius(px(7f)),
                    PropertyFactory.circleStrokeColor(Color.WHITE), PropertyFactory.circleStrokeWidth(px(2.5f)),
                ),
            )
            loaded.addLayer(
                SymbolLayer(STOPS, STOPS).withProperties(
                    PropertyFactory.iconImage(Expression.get(ICON)),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.symbolSortKey(Expression.get(ORDER)),
                ),
            )
            style = loaded
            framedFor = null
            draw()
        }
    }

    /** La ruta por calles entre paradas; sin red, ese tramo en línea recta. */
    private fun route(stops: List<Place>) {
        val key = stops.map { it.id }
        if (key == routedFor) return
        routedFor = key
        path = stops.map { it.position }
        routing?.cancel()
        routing = scope.launch {
            val legs = coroutineScope {
                stops.zipWithNext { from, to ->
                    async {
                        runCatching { router.route(from.position, to)?.points }.getOrNull()?.takeIf { it.size >= 2 }
                            ?: listOf(from.position, to.position)
                    }
                }.awaitAll()
            }
            val joined = ArrayList<Coordinates>()
            legs.forEach { leg -> joined += if (joined.isEmpty()) leg else leg.drop(1) }
            if (joined.size >= 2) path = joined
            draw()
        }
    }

    private fun draw() {
        val ready = map ?: return
        if (styleNight != carContext.isDarkMode) {
            loadStyle()
            return
        }
        val loaded = style ?: return
        val now = scene ?: return

        loaded.getSourceAs<GeoJsonSource>(ROUTE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                if (path.size >= 2) listOf(Feature.fromGeometry(LineString.fromLngLats(path.map { it.point() }))) else emptyList(),
            ),
        )
        loaded.getSourceAs<GeoJsonSource>(ME)?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(now.me?.let { Feature.fromGeometry(it.point()) })),
        )
        val features = now.stops.mapIndexed { index, stop ->
            val state = when {
                now.current == null -> StopState.PLANNED
                index == now.current -> StopState.CURRENT
                index < now.current -> StopState.DONE
                else -> StopState.PLANNED
            }
            val photo = images.bitmap(stop)
            val id = "stop-$index-${state.name}-${photo != null}-${stop.id}"
            if (loaded.getImage(id) == null) loaded.addImage(id, marker(index + 1, photo, state))
            Feature.fromGeometry(stop.position.point()).apply {
                addStringProperty(ICON, id)
                addNumberProperty(ORDER, if (state == StopState.CURRENT) 1_000 else now.stops.size - index)
            }
        }
        loaded.getSourceAs<GeoJsonSource>(STOPS)?.setGeoJson(FeatureCollection.fromFeatures(features))

        frame(ready, now)
    }

    /** Que se vea todo el itinerario, o la parada que toca y el coche, en la parte libre de la pantalla. */
    private fun frame(ready: MapLibreMap, now: Scene) {
        if (moved || size.isEmpty) return
        val focus = now.current?.let { now.stops.getOrNull(it) }
        val points = if (focus != null) listOfNotNull(focus.position, now.me) else now.stops.map { it.position }
        val key = listOf(focus?.id ?: now.stops.map { it.id }, visible, size)
        // Con el recorrido en marcha el coche se mueve: se reencuadra solo si se sale.
        if (key == framedFor && (focus == null || !farFromFrame(ready, now.me))) return
        framedFor = key
        val area = visible ?: size
        val margin = px(MARGIN_DP)
        val padding = intArrayOf(
            (area.left + margin).toInt(),
            (area.top + margin).toInt(),
            (size.width() - area.right + margin).toInt(),
            (size.height() - area.bottom + margin).toInt(),
        )
        val distinct = points.distinctBy { it.latitude to it.longitude }
        val camera = if (distinct.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(distinct.map { it.latLng() }).build()
            ready.getCameraForLatLngBounds(bounds, padding)?.let {
                CameraPosition.Builder(it).zoom(min(it.zoom, MAX_ZOOM)).build()
            }
        } else {
            distinct.firstOrNull()?.let { only ->
                ready.setPadding(padding[0], padding[1], padding[2], padding[3])
                CameraPosition.Builder().target(only.latLng()).zoom(SINGLE_ZOOM).build()
            }
        } ?: return
        ready.easeCamera(CameraUpdateFactory.newCameraPosition(camera), EASE_MS)
    }

    /** El coche se salió de la parte libre de la pantalla: hay que reencuadrar. */
    private fun farFromFrame(ready: MapLibreMap, me: Coordinates?): Boolean {
        me ?: return false
        val at = ready.projection.toScreenLocation(me.latLng())
        val area = visible ?: size
        return !area.contains(at.x.toInt(), at.y.toInt())
    }

    private fun placeCredit() {
        val credit = attribution ?: return
        val area = visible ?: return
        val params = credit.layoutParams as? FrameLayout.LayoutParams ?: return
        params.rightMargin = (size.width() - area.right).coerceAtLeast(0)
        params.bottomMargin = (size.height() - area.bottom).coerceAtLeast(0)
        credit.layoutParams = params
    }

    // --- Los marcadores ---

    private enum class StopState { PLANNED, CURRENT, DONE }

    /** La foto en un círculo con borde dorado y el número en una pastilla; sin foto, el número. */
    private fun marker(number: Int, photo: Bitmap?, state: StopState): Bitmap {
        val night = carContext.isDarkMode
        val gold = if (night) GOLD_NIGHT else GOLD_DAY
        val diameter = px(if (state == StopState.CURRENT) CURRENT_DP else STOP_DP)
        val ring = px(3f)
        val badge = px(BADGE_DP)
        val side = (diameter + badge / 2).toInt() + 2
        val bitmap = createBitmap(side, side)
        val canvas = Canvas(bitmap)
        val radius = diameter / 2
        val cx = radius
        val cy = side - radius - 1
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Sombra suave para que se despegue del mapa.
        paint.color = Color.argb(70, 0, 0, 0)
        canvas.drawCircle(cx, cy + px(1.5f), radius, paint)
        paint.color = gold
        canvas.drawCircle(cx, cy, radius, paint)
        val inner = radius - ring
        if (photo != null) {
            val shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = (inner * 2) / min(photo.width, photo.height)
            shader.setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(cx - photo.width * scale / 2, cy - photo.height * scale / 2)
                },
            )
            canvas.drawCircle(cx, cy, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        } else {
            paint.color = if (night) Color.rgb(0x22, 0x1A, 0x08) else Color.WHITE
            canvas.drawCircle(cx, cy, inner, paint)
        }
        if (state == StopState.DONE) {
            paint.color = Color.argb(140, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius, paint)
        }

        // El número: en una pastilla arriba a la derecha con foto, en el centro sin ella.
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        if (photo != null) {
            val bx = cx + radius * 0.72f
            val by = cy - radius * 0.72f
            paint.color = gold
            canvas.drawCircle(bx, by, badge / 2, paint)
            text.color = Color.rgb(0x22, 0x1A, 0x08)
            text.textSize = badge * 0.62f
            canvas.drawText("$number", bx, by - (text.ascent() + text.descent()) / 2, text)
        } else {
            text.color = if (night) gold else Color.rgb(0x22, 0x1A, 0x08)
            text.textSize = inner * 1.1f
            canvas.drawText("$number", cx, cy - (text.ascent() + text.descent()) / 2, text)
        }
        return bitmap
    }

    private fun px(dp: Float): Float = dp * dpi / DEFAULT_DPI

    private companion object {
        const val TAG = "SWCarMap"
        const val DEFAULT_DPI = 160
        const val ROUTE = "sw-route"
        const val STOPS = "sw-stops"
        const val ME = "sw-me"
        const val ICON = "icon"
        const val ORDER = "order"
        const val STOP_DP = 44f
        const val CURRENT_DP = 58f
        const val BADGE_DP = 20f
        const val MARGIN_DP = 36f
        const val MAX_ZOOM = 16.0
        const val SINGLE_ZOOM = 15.0
        const val EASE_MS = 600
        // El dorado de Secret World: el del tema oscuro y el del claro.
        val GOLD_NIGHT = Color.rgb(0xE8, 0xB0, 0x4B)
        val GOLD_DAY = Color.rgb(0xB8, 0x82, 0x1E)
        val ME_BLUE = Color.rgb(0x1A, 0x73, 0xE8)
    }
}

private fun Coordinates.latLng(): LatLng = LatLng(latitude, longitude)

private fun Coordinates.point(): Point = Point.fromLngLat(longitude, latitude)
