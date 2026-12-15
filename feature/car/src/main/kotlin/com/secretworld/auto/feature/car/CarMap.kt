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
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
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
import com.secretworld.auto.domain.RouteProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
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
 * esa superficie, y hay **uno por sesión**: al cambiar de pantalla o volver a
 * la app se le cambia la superficie, sin volver a cargarlo.
 *
 * Encima, lo que diga la pantalla que se ve ([Scene]): los sitios de
 * alrededor o las paradas del itinerario, cada uno con su foto, y debajo una
 * etiqueta con el nombre y un dato (la distancia, la hora); la ruta por calles
 * si es un itinerario, y el coche.
 *
 * Todo en el hilo principal: ahí llegan las llamadas del coche y ahí quiere
 * MapLibre que se le hable.
 */
internal class CarMap(private val carContext: CarContext, private val images: CarImages) : SurfaceCallback {

    enum class PinState { PLANNED, CURRENT, DONE }

    /** Un sitio en el mapa: con número si es una parada, y el dato que va debajo del nombre. */
    data class Pin(val place: Place, val number: Int?, val state: PinState = PinState.PLANNED, val icon: Int? = null)

    /**
     * Lo que se dibuja. [route]: unir los sitios por calles, en orden.
     * [focus]: el que toca ahora; entonces se encuadran él y el coche.
     * [withMe]: que el coche entre en el encuadre de todo.
     * [cardDp]: alto aproximado de la tarjeta que el coche pone a la izquierda. El coche da por
     * ocupada toda esa columna; con esto se puede usar también el hueco que queda debajo.
     */
    data class Scene(
        val pins: List<Pin>,
        val me: Coordinates?,
        val route: Boolean = false,
        val focus: Int? = null,
        val withMe: Boolean = false,
        val cardDp: Float = 0f,
    )

    private val scope = MainScope()
    private val router = OsmRouter(OsmEndpoints())

    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    /** Cada sitio y dónde está pintado, que puede no ser su sitio exacto (ver [spread]). */
    private var shown: List<Pair<Pin, LatLng>> = emptyList()
    private var styleNight: Boolean? = null
    private var dpi = DEFAULT_DPI
    private var size = Rect()
    private var visible: Rect? = null
    private var attribution: TextView? = null
    private var root: FrameLayout? = null
    /** «Sin conexión», sobre el mapa: en la tarjeta gastaría los cambios que el coche permite. */
    private var offlineChip: TextView? = null
    private var online = true
    private var chipJob: Job? = null
    /** Algún tramo salió en línea recta porque no hubo red para calcularlo. */
    private var straight = false

    private var scene: Scene? = null
    private var path: List<Coordinates> = emptyList()
    private var routedFor: List<Any>? = null
    /** Desde dónde se calculó el tramo del coche a la parada de ahora. */
    private var routedFrom: Coordinates? = null
    /** El tramo del coche a la parada de ahora, entero, y lo que sigue después de ella. */
    private var leadLeg: List<Coordinates> = emptyList()
    private var rest: List<Coordinates> = emptyList()
    private var routing: Job? = null
    /** Para qué se encuadró la cámara la última vez: si no cambia, no se vuelve a encuadrar. */
    private var framedFor: Any? = null
    /** El conductor movió el mapa: hasta que cambie la escena o pida centrar, la cámara es suya. */
    private var moved = false

    /** Se tocó un sitio en el mapa: lo pone la pantalla que se ve. */
    var onPinClick: ((Place) -> Unit)? = null

    fun attach() = carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)

    fun detach() {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        tearDown()
        scope.cancel()
    }

    /** Lo que hay que enseñar ahora. Barato si nada cambió: solo mueve el coche. */
    fun show(next: Scene) {
        val previous = scene
        scene = next
        val pinsChanged = previous?.pins?.map { it.place.id } != next.pins.map { it.place.id }
        if (pinsChanged || previous?.focus != next.focus) moved = false
        if (pinsChanged) Log.i(TAG, "sitios: " + next.pins.joinToString { "${it.place.name} ${it.place.position}" })
        if (next.route) {
            // En marcha: desde el coche hasta la de ahora, y de ahí las que faltan; las hechas, sin ruta.
            val focus = next.focus
            if (focus != null) route(next.pins.drop(focus).map { it.place }, lead = next.me)
            else route(next.pins.map { it.place }, lead = null)
        } else {
            clearRoute()
        }
        draw()
    }

    /** El coche pasó a modo día o noche: el mapa cambia de estilo. */
    fun refresh() = draw()

    /**
     * Si hay red. El aviso espera un poco, que en un túnel no hace falta; al
     * volver, los tramos que quedaron en línea recta se calculan por calles.
     */
    fun online(now: Boolean) {
        if (now == online) return
        online = now
        chipJob?.cancel()
        chipJob = scope.launch {
            if (!now) delay(CHIP_DELAY_MS)
            offlineChip?.visibility = if (now) View.GONE else View.VISIBLE
        }
        if (now && straight) {
            routedFor = null
            scene?.let(::show)
        }
    }

    /** Volver a encuadrarlo todo tras mover el mapa. */
    fun recenter() {
        moved = false
        framedFor = null
        draw()
    }

    // --- La superficie del coche ---

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        val surface = container.surface ?: return
        dpi = container.dpi.takeIf { it > 0 } ?: DEFAULT_DPI
        size = Rect(0, 0, container.width, container.height)
        framedFor = null
        val existing = display
        if (existing != null) {
            // El mapa ya está cargado: solo cambia dónde se pinta.
            existing.resize(container.width, container.height, dpi)
            existing.surface = surface
            mapView?.onStart()
            mapView?.onResume()
            draw()
            return
        }
        val virtual = carContext.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "SecretWorldMap", container.width, container.height, dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        display = virtual
        MapLibre.getInstance(carContext)
        val shown = Presentation(carContext, virtual.display)
        val context = shown.context
        // Mientras llegan las teselas, el color del fondo del mapa, no negro.
        val ground = groundColor()
        val view = MapView(context, MapLibreMapOptions.createFromAttributes(context).foregroundLoadColor(ground))
        view.onCreate(null)
        // La atribución de OpenStreetMap, en letra: el botón de MapLibre no se puede tocar aquí.
        val credit = TextView(context).apply {
            text = context.getString(R.string.car_map_credit)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(10f))
            setPadding(px(6f).toInt(), px(2f).toInt(), px(6f).toInt(), px(2f).toInt())
        }
        attribution = credit
        val chip = TextView(context).apply {
            text = context.getString(R.string.car_offline)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(16f))
            setTextColor(Color.WHITE)
            setPadding(px(14f).toInt(), px(6f).toInt(), px(14f).toInt(), px(6f).toInt())
            background = GradientDrawable().apply {
                setColor(CHIP_GROUND)
                cornerRadius = px(20f)
            }
            visibility = if (online) View.GONE else View.VISIBLE
        }
        offlineChip = chip
        val frame = FrameLayout(context).apply {
            setBackgroundColor(ground)
            addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(credit, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END))
        }
        frame.addView(chip, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        root = frame
        placeCredit()
        shown.setContentView(frame)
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
            // Al acabar de moverse: los sitios que se tapan, otra vez uno al lado del otro.
            ready.addOnCameraIdleListener { placePins() }
            loadStyle()
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        // Se guarda el mapa para la próxima superficie; solo deja de pintarse.
        display?.surface = null
        mapView?.onPause()
        mapView?.onStop()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea)
        Log.i(TAG, "zona visible $visibleArea de $size")
        placeCredit()
        framedFor = null
        draw()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        Log.i(TAG, "zona estable $stableArea")
    }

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

    /** Un toque en el mapa: el sitio más cercano al dedo, si cae sobre su círculo. */
    override fun onClick(x: Float, y: Float) {
        Log.i(TAG, "toque en el mapa: $x, $y")
        val ready = map ?: return
        val reach = px(TOUCH_DP)
        val hit = shown.map { (pin, where) ->
            val at = ready.projection.toScreenLocation(where)
            pin to kotlin.math.hypot(at.x - x, at.y - y)
        }.filter { it.second <= reach }.minByOrNull { it.second }?.first ?: return
        onPinClick?.invoke(hit.place)
    }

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
        offlineChip = null
        root = null
        framedFor = null
    }

    // --- Estilo, capas y dibujo ---

    private fun groundColor() = if (carContext.isDarkMode) GROUND_NIGHT else GROUND_DAY

    private fun loadStyle() {
        val ready = map ?: return
        val night = carContext.isDarkMode
        Log.i(TAG, "estilo del mapa: ${if (night) "noche" else "día"}")
        styleNight = night
        style = null
        root?.setBackgroundColor(groundColor())
        ready.setStyle(Style.Builder().fromUri(if (night) OsmEndpoints.PUBLIC_STYLE_NIGHT else OsmEndpoints.PUBLIC_STYLE_DAY)) { loaded ->
            if (map !== ready || styleNight != night) return@setStyle
            // Los nombres de las calles se quedan, que ayudan a situarse; los de comercios, no.
            loaded.layers.filterIsInstance<SymbolLayer>()
                .filter { it.id.contains("poi", ignoreCase = true) }
                .forEach { loaded.removeLayer(it) }
            if (night) brightenStreets(loaded)
            loaded.addSource(GeoJsonSource(ROUTE))
            loaded.addSource(GeoJsonSource(PINS))
            loaded.addSource(GeoJsonSource(ME))
            val gold = if (night) GOLD_NIGHT else GOLD_DAY
            // Un halo ancho y la línea encima, como en Pleos.
            loaded.addLayer(
                LineLayer("$ROUTE-halo", ROUTE).withProperties(
                    PropertyFactory.lineColor(gold), PropertyFactory.lineOpacity(0.35f),
                    PropertyFactory.lineWidth(12f), PropertyFactory.lineBlur(5f),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            loaded.addLayer(
                LineLayer("$ROUTE-line", ROUTE).withProperties(
                    PropertyFactory.lineColor(gold), PropertyFactory.lineWidth(3.5f),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            loaded.addLayer(
                CircleLayer(ME, ME).withProperties(
                    PropertyFactory.circleColor(ME_BLUE), PropertyFactory.circleRadius(6f),
                    PropertyFactory.circleStrokeColor(Color.WHITE), PropertyFactory.circleStrokeWidth(2f),
                ),
            )
            // Los sitios, siempre a la vista.
            loaded.addLayer(
                SymbolLayer(PINS, PINS).withProperties(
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

    /**
     * La ruta por calles entre paradas; sin red, ese tramo en línea recta. Con
     * [lead], primero desde ahí (el coche) hasta la primera: lo recorrido se va
     * borrando, y ese tramo solo se vuelve a pedir si el coche se sale de él.
     */
    private fun route(stops: List<Place>, lead: Coordinates?) {
        val key = stops.map { it.id } + listOf(lead != null)
        if (key != routedFor) {
            routedFor = key
            routedFrom = lead
            leadLeg = emptyList()
            rest = stops.map { it.position }
            path = listOfNotNull(lead) + rest
            routing?.cancel()
            straight = false
            routing = scope.launch {
                coroutineScope {
                    val toFirst = lead?.let { async { leg(it, stops.first()) } }
                    val between = stops.zipWithNext { from, to -> async { leg(from.position, to) ?: listOf(from.position, to.position).also { straight = true } } }.awaitAll()
                    leadLeg = if (lead == null) emptyList() else toFirst?.await() ?: listOf(lead, stops.first().position).also { straight = true }
                    rest = if (between.isEmpty()) rest else between.flatten()
                }
                path = leadLeg + rest
                draw()
            }
            return
        }
        if (lead == null || leadLeg.isEmpty()) return
        val progress = RouteProgress.along(leadLeg, lead)
        if (progress.offMeters <= OFF_ROUTE_M) {
            path = progress.ahead + rest
            return
        }
        // Se salió: otra desde aquí. Mientras llega, se queda la que había.
        if (routing?.isActive == true || (routedFrom?.distanceTo(lead) ?: Double.MAX_VALUE) < REROUTE_M) return
        routedFrom = lead
        routing = scope.launch {
            // Sin red no hay otra: se queda la que había, que es mejor que una línea recta.
            leadLeg = leg(lead, stops.first()) ?: return@launch
            path = leadLeg + rest
            draw()
        }
    }

    private suspend fun leg(from: Coordinates, to: Place): List<Coordinates>? = try {
        router.route(from, to)?.points?.takeIf { it.size >= 2 }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "sin ruta a ${to.name}: $e")
        null
    }

    private fun clearRoute() {
        routing?.cancel()
        routedFor = null
        routedFrom = null
        leadLeg = emptyList()
        rest = emptyList()
        path = emptyList()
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
        placePins()
        frame(ready, now)
    }

    /**
     * El estilo oscuro de OpenFreeMap deja calles y agua casi del color del fondo y
     * de noche no hay quien se sitúe: las calles se aclaran un poco y el agua se
     * vuelve azul oscuro, sin perder lo oscuro.
     */
    private fun brightenStreets(loaded: Style) {
        NIGHT_STREETS.forEach { (id, color) ->
            loaded.getLayerAs<LineLayer>(id)?.setProperties(PropertyFactory.lineColor(color))
        }
        loaded.getLayerAs<FillLayer>("water")?.setProperties(PropertyFactory.fillColor(NIGHT_WATER))
        loaded.getLayerAs<LineLayer>("waterway")?.setProperties(PropertyFactory.lineColor(NIGHT_WATER))
    }

    /** Los círculos de los sitios, cada uno donde se ve (ver [spread]). */
    private fun placePins() {
        val ready = map ?: return
        val loaded = style ?: return
        val now = scene ?: return
        val night = carContext.isDarkMode
        // Menor va antes: el de ahora, luego en orden; los hechos, al final.
        fun order(index: Int, pin: Pin) = when (pin.state) {
            PinState.CURRENT -> -1
            PinState.DONE -> 1_000 + index
            PinState.PLANNED -> index
        }
        shown = spread(ready, now.pins)
        val pins = shown.mapIndexed { index, (pin, at) ->
            val photo = images.bitmap(pin.place)
            val id = "pin-${pin.place.id}-${pin.number}-${pin.icon}-${pin.state}-${photo != null}-$night-${scale()}"
            if (loaded.getImage(id) == null) loaded.addImage(id, marker(pin, photo))
            Feature.fromGeometry(Point.fromLngLat(at.longitude, at.latitude)).apply {
                addStringProperty(ICON, id)
                // En los círculos, mayor va encima.
                addNumberProperty(ORDER, -order(index, pin))
            }
        }
        loaded.getSourceAs<GeoJsonSource>(PINS)?.setGeoJson(FeatureCollection.fromFeatures(pins))
    }

    /**
     * Dónde se pinta cada sitio. Los que en pantalla se tapan (el mismo edificio,
     * o dos muy cerca con el mapa lejos) se ponen en fila, uno al lado del otro y
     * centrados donde estaban, para poder tocar cada uno. Se calcula con el mapa
     * como está ahora; al acercarse se separan solos.
     */
    private fun spread(ready: MapLibreMap, pins: List<Pin>): List<Pair<Pin, LatLng>> {
        val projection = ready.projection
        val points = pins.map { projection.toScreenLocation(it.place.position.latLng()) }
        val step = pins.maxOfOrNull { diameterOf(it) }?.plus(px(SPREAD_GAP_DP)) ?: return emptyList()
        val groups = mutableListOf<MutableList<Int>>()
        pins.indices.forEach { i ->
            val near = groups.firstOrNull { group ->
                group.any { kotlin.math.hypot(points[it].x - points[i].x, points[it].y - points[i].y) < step }
            }
            if (near != null) near += i else groups += mutableListOf(i)
        }
        val at = arrayOfNulls<LatLng>(pins.size)
        groups.forEach { group ->
            if (group.size == 1) {
                at[group[0]] = pins[group[0]].place.position.latLng()
                return@forEach
            }
            val cx = group.map { points[it].x }.average().toFloat()
            val cy = group.map { points[it].y }.average().toFloat()
            // De izquierda a derecha como están de verdad; si coinciden, en su orden.
            group.sortedWith(compareBy({ points[it].x }, { it })).forEachIndexed { k, i ->
                val x = cx + (k - (group.size - 1) / 2f) * step
                at[i] = projection.fromScreenLocation(android.graphics.PointF(x, cy))
            }
        }
        return pins.mapIndexed { i, pin -> pin to (at[i] ?: pin.place.position.latLng()) }
    }

    /**
     * El encuadre, en la parte libre de la pantalla: todos los sitios (y el
     * coche, si se pide), o el que toca ahora con el coche. Con margen para que
     * quepan los círculos y sus etiquetas.
     */
    private fun frame(ready: MapLibreMap, now: Scene) {
        if (moved || size.isEmpty || now.pins.isEmpty()) return
        val focus = now.focus?.let { now.pins.getOrNull(it) }
        val points = when {
            // Con su ruta: a veces da un rodeo que se sale de entre los dos.
            focus != null -> listOfNotNull(focus.place.position, now.me) + (if (now.route) leadLeg else emptyList())
            now.withMe -> now.pins.map { it.place.position } + listOfNotNull(now.me)
            else -> now.pins.map { it.place.position }
        }
        val key = listOf(focus?.place?.id ?: now.pins.map { it.place.id }, visible, size, now.route && leadLeg.isNotEmpty())
        // Con el recorrido en marcha el coche se mueve: se reencuadra solo si se sale.
        if (key == framedFor && (focus == null || !farFromFrame(ready, now.me))) return
        framedFor = key
        val area = visible ?: size
        // Lo que mide medio círculo, y aire hasta el borde.
        val side = px(MARGIN_DP + CURRENT_DP / 2)
        // Alrededor, el hueco de medio círculo y algo más.
        val bottom = (size.height() - area.bottom + px(STOP_DP)).toInt()
        val beside = intArrayOf(
            (area.left + side).toInt(),
            (area.top + px(STOP_DP)).toInt(),
            (size.width() - area.right + side).toInt(),
            bottom,
        )
        // Debajo de la tarjeta: todo el ancho, desde donde acaba ella.
        val below = intArrayOf(
            side.toInt(),
            (area.top + now.cardDp * dpi / DEFAULT_DPI + px(STOP_DP)).toInt(),
            (size.width() - area.right + side).toInt(),
            bottom,
        ).takeIf { now.cardDp > 0f && area.left > size.width() / 4 }
        val distinct = points.distinctBy { it.latitude to it.longitude }
        var padding = beside
        val camera = if (distinct.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(distinct.map { it.latLng() }).build()
            // Se queda el hueco donde los sitios se ven más grandes.
            listOfNotNull(beside, below)
                .filter { it[1] + it[3] < size.height() && it[0] + it[2] < size.width() }
                .mapNotNull { pad -> ready.getCameraForLatLngBounds(bounds, pad)?.let { pad to it } }
                .maxByOrNull { it.second.zoom }
                ?.let { (pad, best) ->
                    padding = pad
                    CameraPosition.Builder(best).zoom(min(best.zoom, MAX_ZOOM)).build()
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
        // El aviso, arriba a la derecha de lo que queda libre.
        val chip = offlineChip ?: return
        val place = chip.layoutParams as? FrameLayout.LayoutParams ?: return
        place.rightMargin = (size.width() - area.right).coerceAtLeast(0) + px(12f).toInt()
        place.topMargin = area.top.coerceAtLeast(0) + px(12f).toInt()
        chip.layoutParams = place
    }

    // --- Los marcadores ---

    private fun diameterOf(pin: Pin) = px(
        when {
            pin.state == PinState.CURRENT -> CURRENT_DP
            pin.number == null -> PLACE_DP
            else -> STOP_DP
        },
    )

    /**
     * La foto en un círculo con borde dorado y, si es una parada, el número en
     * una pastilla. Sin foto, el número o un punto dorado.
     */
    private fun marker(pin: Pin, photo: Bitmap?): Bitmap {
        val night = carContext.isDarkMode
        val gold = if (night) GOLD_NIGHT else GOLD_DAY
        val diameter = diameterOf(pin)
        val ring = px(2.5f)
        val badge = px(BADGE_DP)
        // Cuadrado y con el círculo en el centro, que es lo que cae sobre el sitio.
        val side = (diameter + badge).toInt() + 2
        val bitmap = createBitmap(side, side)
        // Que MapLibre lo pinte a su tamaño: si no, lo encoge con la densidad del teléfono.
        bitmap.density = dpi
        val canvas = Canvas(bitmap)
        val radius = diameter / 2
        val cx = side / 2f
        val cy = side / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Sombra suave para que se despegue del mapa.
        paint.color = Color.argb(70, 0, 0, 0)
        canvas.drawCircle(cx, cy + px(1f), radius, paint)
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
            val icon = pin.icon?.let { androidx.core.content.ContextCompat.getDrawable(carContext, it) }
            if (icon != null) {
                val half = (inner * 0.65f).toInt()
                icon.mutate().setTint(gold)
                icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
                icon.draw(canvas)
            } else if (pin.number == null) {
                paint.color = gold
                canvas.drawCircle(cx, cy, inner * 0.45f, paint)
            }
        }
        if (pin.state == PinState.DONE) {
            paint.color = Color.argb(140, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius, paint)
        }

        val number = pin.number ?: return bitmap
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
            text.textSize = badge * 0.64f
            canvas.drawText("$number", bx, by - (text.ascent() + text.descent()) / 2, text)
        } else {
            text.color = if (night) gold else Color.rgb(0x22, 0x1A, 0x08)
            text.textSize = inner * 1.1f
            canvas.drawText("$number", cx, cy - (text.ascent() + text.descent()) / 2, text)
        }
        return bitmap
    }

    private fun px(dp: Float): Float = dp * dpi / DEFAULT_DPI * scale()

    /** En pantallas grandes los sitios crecen un poco, para no quedarse diminutos junto a la tarjeta. */
    private fun scale(): Float =
        if (size.isEmpty) 1f else (size.height() / BASE_HEIGHT_PX).coerceIn(1f, MAX_SCALE)

    private companion object {
        const val TAG = "SWCarMap"
        const val DEFAULT_DPI = 160
        const val BASE_HEIGHT_PX = 700f
        const val MAX_SCALE = 1.25f
        const val ROUTE = "sw-route"
        const val PINS = "sw-pins"
        const val ME = "sw-me"
        const val ICON = "icon"
        const val ORDER = "order"
        const val STOP_DP = 34f
        const val CURRENT_DP = 44f
        /** Un sitio de alrededor, sin número: algo más pequeño que una parada. */
        const val PLACE_DP = 30f
        const val BADGE_DP = 15f
        const val MARGIN_DP = 48f
        /** Lo lejos del centro de un círculo que se cuenta como tocarlo: un dedo. */
        const val TOUCH_DP = 28f
        /** Entre dos círculos puestos en fila porque se tapaban. */
        const val SPREAD_GAP_DP = 4f
        /** A esta distancia de la línea, el coche ya no va por ella. */
        const val OFF_ROUTE_M = 80.0
        /** Lo que tarda en decirse que no hay red: un túnel corto no llega. */
        const val CHIP_DELAY_MS = 8_000L
        const val CHIP_GROUND = 0xE6202124.toInt()
        /** Lo que se aleja el coche de donde se pidió su tramo antes de pedirlo otra vez. */
        const val REROUTE_M = 300.0
        const val MAX_ZOOM = 16.0
        const val SINGLE_ZOOM = 15.0
        const val EASE_MS = 600
        // El dorado de Secret World: el del tema oscuro y el del claro.
        val GOLD_NIGHT = Color.rgb(0xE8, 0xB0, 0x4B)
        val GOLD_DAY = Color.rgb(0xB8, 0x82, 0x1E)
        val ME_BLUE = Color.rgb(0x1A, 0x73, 0xE8)
        val NIGHT_WATER = Color.rgb(0x12, 0x22, 0x38)
        /** Las capas de calles del estilo oscuro y su color más claro: más claras cuanto más importantes. */
        val NIGHT_STREETS = mapOf(
            "highway_path" to Color.rgb(0x2C, 0x2E, 0x31),
            "highway_minor" to Color.rgb(0x38, 0x3B, 0x40),
            "highway_major_subtle" to Color.rgb(0x38, 0x3B, 0x40),
            "highway_major_casing" to Color.rgb(0x26, 0x28, 0x2B),
            "highway_major_inner" to Color.rgb(0x4A, 0x4E, 0x55),
            "highway_motorway_subtle" to Color.rgb(0x38, 0x3B, 0x40),
            "highway_motorway_casing" to Color.rgb(0x2A, 0x2C, 0x30),
            "highway_motorway_inner" to Color.rgb(0x5A, 0x5F, 0x67),
        )
        // El fondo de los estilos de OpenFreeMap, para mientras cargan.
        val GROUND_DAY = Color.rgb(0xF2, 0xEF, 0xE9)
        val GROUND_NIGHT = Color.rgb(0x1C, 0x1C, 0x1C)
    }
}

private fun Coordinates.latLng(): LatLng = LatLng(latitude, longitude)

private fun Coordinates.point(): Point = Point.fromLngLat(longitude, latitude)
