package com.secretworld.auto.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.secretworld.auto.core.data.City
import com.secretworld.auto.core.data.OsmEndpoints
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import com.secretworld.auto.domain.VoiceLanguage
import com.secretworld.auto.feature.car.CarPhotos
import com.secretworld.auto.feature.car.NightMap
import com.secretworld.auto.feature.car.distanceText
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
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import com.secretworld.auto.feature.car.R as CarR

/**
 * Lo que hay cerca, o en una ciudad, en el mapa: cada lugar con su foto en un
 * círculo, como en el coche, y abajo su ficha. Pasar de ficha mueve el mapa, y
 * tocar una foto trae su ficha. De ahí mismo se crea un itinerario.
 */
@Composable
internal fun ExploreMap(model: PlanModel, onCreate: (City) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val now = model.around
    val city = model.exploring
    val here = stringResource(R.string.new_here)
    Box(Modifier.fillMaxSize().background(Night)) {
        if (now is PlanModel.Around.Found) Found(now) else Waiting(now) { model.explore(city) }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0.5f to Night.copy(alpha = 0.85f), 1f to Color.Transparent))
                .statusBarsPadding()
                .height(HEADER)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack, IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onBackground))
            Text(
                city?.name ?: stringResource(R.string.near_title),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (now is PlanModel.Around.Found) {
                TextButton({ onCreate(city ?: City(here, null, now.center)) }) {
                    Text(stringResource(R.string.new_create), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** Buscando, o por qué no hay nada. */
@Composable
private fun Waiting(now: PlanModel.Around, retry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text = when (now) {
            PlanModel.Around.NoLocation -> R.string.new_no_location
            PlanModel.Around.Offline -> R.string.new_offline
            PlanModel.Around.Nothing -> R.string.near_none
            else -> R.string.near_looking
        }
        if (now == PlanModel.Around.Looking) CircularProgressIndicator()
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        if (now != PlanModel.Around.Looking) TextButton(retry) { Text(stringResource(R.string.settings_retry), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Found(found: PlanModel.Around.Found) {
    val places = found.places
    val pager = rememberPagerState { places.size }
    val scope = rememberCoroutineScope()
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + HEADER
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CARD_HEIGHT + 24.dp
    val me = found.center.takeIf { found.here }
    Box(Modifier.fillMaxSize()) {
        PlacesMap(
            found,
            selected = pager.targetPage.coerceIn(places.indices),
            top = with(density) { top.roundToPx() },
            bottom = with(density) { bottom.roundToPx() },
            onSelect = { index ->
                scope.launch {
                    // De lejos, directamente: no se pasan veinte fichas por delante.
                    if (abs(index - pager.currentPage) > 3) pager.scrollToPage(index) else pager.animateScrollToPage(index)
                }
            },
            // El mapa no se puede leer en voz alta; las fichas, sí.
            Modifier.fillMaxSize().clearAndSetSemantics {},
        )
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                stringResource(CarR.string.car_map_credit),
                Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 6.dp).background(Night.copy(alpha = 0.6f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp, key = { places[it].id }) { page ->
                PlaceCard(places[page], me) { opened = places[page].id }
            }
        }
    }
    places.firstOrNull { it.id == opened }?.let { PlaceSheet(it, me) { opened = null } }
}

/** La ficha de un lugar: su foto, a cuánto está y cómo empieza su historia. */
@Composable
private fun PlaceCard(place: Place, me: Coordinates?, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(CARD_HEIGHT)
            .clip(CARD_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.5.dp, Gold.copy(alpha = 0.6f), CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Photo(place, CARD_PX, Modifier.fillMaxHeight().aspectRatio(0.86f).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            me?.let { Text(distanceText(it.distanceTo(place.position)), style = MaterialTheme.typography.labelMedium, color = Gold) }
            Text(place.name.trim(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            place.summary?.takeIf { it.isNotBlank() }?.let {
                Text(it.trim(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceSheet(place: Place, me: Coordinates?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Photo(place, STAGE_PHOTO_PX, Modifier.fillMaxWidth().aspectRatio(1.6f).clip(CARD_SHAPE))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(place.name.trim(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                me?.let { Text(distanceText(it.distanceTo(place.position)), style = MaterialTheme.typography.titleSmall, color = Gold) }
            }
            place.summary?.takeIf { it.isNotBlank() }?.let { Text(it.trim(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            WikipediaCredit(place)
            Button({ directions(context, place) }, Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().heightIn(min = 50.dp)) {
                Text(stringResource(R.string.near_directions), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** En la app de mapas que tenga el teléfono. */
private fun directions(context: Context, place: Place) {
    val at = "${place.position.latitude},${place.position.longitude}"
    val uri = "geo:$at?q=$at(${android.net.Uri.encode(place.name.trim())})".toUri()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.openstreetmap.org/directions?to=$at".toUri()))
    }
}

// ---------------------------------------------------------------------- el mapa

@Composable
private fun PlacesMap(found: PlanModel.Around.Found, selected: Int, top: Int, bottom: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val select by rememberUpdatedState(onSelect)
    val pins = remember(found) { Pins(context, scope, found, top, bottom) { select(it) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(pins, lifecycle) {
        val view = pins.view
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
            pins.close()
        }
    }
    LaunchedEffect(pins, selected) { pins.select(selected) }
    AndroidView({ pins.view }, modifier)
}

/** El mapa de MapLibre y sus lugares. Todo en el hilo principal, que es como lo pide. */
private class Pins(
    private val context: Context,
    private val scope: CoroutineScope,
    private val found: PlanModel.Around.Found,
    private val top: Int,
    private val bottom: Int,
    private val onSelect: (Int) -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private val photos = HashMap<Int, Bitmap>()
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var selected = 0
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
                isAttributionEnabled = false // Va en letra, encima de la ficha.
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
            }
            ready.addOnMapClickListener(::tapped)
            frame(ready)
            ready.setStyle(Style.Builder().fromUri(OsmEndpoints.PUBLIC_STYLE_NIGHT)) { loaded ->
                if (closed) return@setStyle
                style = loaded
                NightMap.brighten(loaded)
                addLayers(loaded)
                draw()
                loadPhotos()
            }
        }
    }

    fun close() {
        closed = true
        map = null
        style = null
        view.onDestroy()
    }

    fun select(index: Int) {
        if (index == selected) return
        selected = index
        draw()
        val ready = map ?: return
        val at = found.places[index].position
        ready.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(at.latitude, at.longitude), ready.cameraPosition.zoom.coerceAtLeast(NEAR_ZOOM)), EASE_MS)
    }

    /** Lo más cercano y uno mismo, en lo que dejan libre el título y la ficha. */
    private fun frame(ready: MapLibreMap) {
        ready.setPadding(0, top, 0, bottom)
        val points = found.places.take(FRAMED).map { it.position } + listOfNotNull(found.center.takeIf { found.here })
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.latitude, it.longitude) }).build()
        ready.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, (40 * density).toInt()))
        if (ready.cameraPosition.zoom > MAX_ZOOM) ready.moveCamera(CameraUpdateFactory.zoomTo(MAX_ZOOM))
    }

    private fun addLayers(loaded: Style) {
        val me = if (found.here) listOf(Feature.fromGeometry(Point.fromLngLat(found.center.longitude, found.center.latitude))) else emptyList()
        loaded.addSource(GeoJsonSource(ME, FeatureCollection.fromFeatures(me)))
        loaded.addSource(GeoJsonSource(PLACES))
        loaded.addSource(GeoJsonSource(CHOSEN))
        loaded.addLayer(
            CircleLayer(ME, ME).withProperties(
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleColor(HERE.toArgb()),
                PropertyFactory.circleStrokeWidth(2.5f),
                PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
            ),
        )
        // Los que se taparían no se pintan: al acercarse van saliendo.
        loaded.addLayer(
            SymbolLayer(PLACES, PLACES).withProperties(
                PropertyFactory.iconImage(Expression.get(ICON)),
                PropertyFactory.iconPadding(0f),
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
        val features = found.places.mapIndexed { index, place ->
            val big = index == selected
            val photo = photos[index]
            val id = "$index-$big-${photo != null}"
            if (loaded.getImage(id) == null) loaded.addImage(id, marker(photo, big))
            Feature.fromGeometry(Point.fromLngLat(place.position.longitude, place.position.latitude)).apply {
                addStringProperty(ICON, id)
                addNumberProperty(INDEX, index)
            }
        }
        loaded.getSourceAs<GeoJsonSource>(PLACES)?.setGeoJson(FeatureCollection.fromFeatures(features.filterIndexed { i, _ -> i != selected }))
        loaded.getSourceAs<GeoJsonSource>(CHOSEN)?.setGeoJson(FeatureCollection.fromFeatures(listOf(features[selected])))
    }

    /** De cuatro en cuatro y del más cercano al más lejano: Wikimedia corta a quien pide todo de golpe. */
    private fun loadPhotos() {
        val language = VoiceLanguage.fromTag(Locale.getDefault().language) ?: VoiceLanguage.ENGLISH
        val turn = Semaphore(4)
        found.places.forEachIndexed { index, place ->
            scope.launch {
                val photo = turn.withPermit { runCatching { CarPhotos.get(context).load(place, language) }.getOrNull() } ?: return@launch
                photos[index] = photo
                draw()
            }
        }
    }

    private fun tapped(at: LatLng): Boolean {
        val ready = map ?: return false
        val point = ready.projection.toScreenLocation(at)
        val reach = 8 * density
        val hit = ready.queryRenderedFeatures(RectF(point.x - reach, point.y - reach, point.x + reach, point.y + reach), CHOSEN, PLACES).firstOrNull() ?: return false
        onSelect(hit.getNumberProperty(INDEX).toInt())
        return true
    }

    /** La foto en un círculo con borde dorado; el elegido, más grande. */
    private fun marker(photo: Bitmap?, big: Boolean): Bitmap {
        val radius = (if (big) 33f else 23f) * density
        val ring = (if (big) 3.5f else 2f) * density
        val side = (radius * 2 + 4 * density).toInt()
        val bitmap = createBitmap(side, side)
        bitmap.density = context.resources.displayMetrics.densityDpi
        val canvas = Canvas(bitmap)
        val c = side / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.argb(90, 0, 0, 0)
        canvas.drawCircle(c, c + density, radius, paint)
        paint.color = Gold.toArgb()
        canvas.drawCircle(c, c, radius, paint)
        val inner = radius - ring
        if (photo == null) {
            paint.color = Night.toArgb()
            canvas.drawCircle(c, c, inner, paint)
            paint.color = Gold.toArgb()
            canvas.drawCircle(c, c, inner * 0.3f, paint)
            return bitmap
        }
        val scale = inner * 2 / min(photo.width, photo.height)
        paint.color = android.graphics.Color.BLACK
        paint.shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(c - photo.width * scale / 2, c - photo.height * scale / 2)
                },
            )
        }
        canvas.drawCircle(c, c, inner, paint)
        return bitmap
    }

    private companion object {
        const val ME = "sw-yo"
        const val PLACES = "sw-lugares"
        const val CHOSEN = "sw-elegido"
        const val ICON = "icono"
        const val INDEX = "puesto"
        /** Los que se encuadran al llegar. */
        const val FRAMED = 8
        const val NEAR_ZOOM = 14.5
        const val MAX_ZOOM = 16.0
        const val EASE_MS = 500
        /** El azul de «estás aquí» de cualquier mapa. */
        val HERE = Color(0xFF3D9CFF)
    }
}

private val CARD_HEIGHT = 148.dp
private val CARD_SHAPE = RoundedCornerShape(18.dp)
private const val CARD_PX = 512
