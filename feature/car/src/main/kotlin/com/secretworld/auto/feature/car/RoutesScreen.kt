package com.secretworld.auto.feature.car

import android.content.Context
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.secretworld.auto.core.data.Proposals
import com.secretworld.auto.domain.Theme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Los recorridos que se proponen, para elegir uno: cada uno con su nombre, y en
 * el mapa el sitio del que salió. También se elige hablando («el segundo»,
 * «otros»). El elegido se abre encima: «atrás» vuelve aquí.
 */
internal class RoutesScreen(
    carContext: CarContext,
    private val companion: CarCompanion,
    private val images: CarImages,
    private val map: CarMap?,
) : Screen(carContext) {

    /** Si se fue porque ya se eligió: entonces no hay que avisar a nadie. */
    var closing = false

    init {
        lifecycleScope.launch { companion.routes.filterNotNull().collect { invalidate() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!closing) companion.closeRoutes()
            }
        })
        map?.let { own ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(companion.routes.filterNotNull(), companion.state, images.loaded) { routes, state, _ ->
                        CarMap.Scene(
                            pins = routes.all.mapIndexed { index, route -> CarMap.Pin(route.anchor, number = index + 1) },
                            me = state.position,
                            withMe = false,
                        )
                    }.collect(own::show)
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    own.onPinClick = { place ->
                        val index = companion.routes.value?.all.orEmpty().indexOfFirst { it.anchor.id == place.id }
                        if (index >= 0) companion.pickRoute(index)
                    }
                    try { awaitCancellation() } finally { own.onPinClick = null }
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val routes = companion.routes.value
        val content = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(carContext.getString(R.string.car_routes)).setStartHeaderAction(Action.BACK).build())
        if (routes == null || routes.searching) content.setLoading(true) else content.setSingleList(list(routes))
        return if (map == null) content.build() else MapWithContentTemplate.Builder().setContentTemplate(content.build()).build()
    }

    private fun list(routes: CarItineraries.Routes): ItemList {
        val list = ItemList.Builder()
        routes.all.forEachIndexed { index, route ->
            val plan = route.item.proposal
            list.addItem(
                Row.Builder()
                    .setTitle("${index + 1}. ${plan.name}")
                    .setImage(icon(R.drawable.ic_car_route))
                    .addText(
                        android.text.SpannableStringBuilder(carContext.resources.getQuantityString(R.plurals.car_stops, plan.stops.size, plan.stops.size))
                            .append(" · ").append(timeColored(shortDuration(plan.minutes))),
                    )
                    .setOnClickListener { companion.pickRoute(index) }
                    .build(),
            )
        }
        if (!routes.exhausted) {
            list.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_other_routes))
                    .setImage(icon(R.drawable.ic_car_suggested))
                    .setOnClickListener { companion.moreRoutes() }
                    .build(),
            )
        }
        return list.build()
    }

    private fun icon(res: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()
}

/**
 * Cómo se llama un recorrido, en el teléfono y en el coche. Cada idea tiene
 * varios títulos: la segunda vez no se llama igual. Los que nombran lo que no se
 * sabe, o no cabe, no valen.
 */
fun routeTitle(context: Context, route: Proposals.Route): String {
    val city = route.experience.proposal.city
    val anchor = route.experience.anchor.name.trim().takeIf { it.length <= SHORT_NAME }
    val all = context.resources.getStringArray(titlesOf(route.experience.theme)).filter { (city != null || "%1\$s" !in it) && (anchor != null || "%2\$s" !in it) }
    return all[route.turn % all.size].replace("%1\$s", city.orEmpty()).replace("%2\$s", anchor.orEmpty()).replaceFirstChar { it.titlecase() }
}

private fun titlesOf(theme: Theme): Int = when (theme) {
    Theme.ESSENTIAL -> R.array.theme_essential
    Theme.ICON -> R.array.theme_icon
    Theme.SECRET -> R.array.theme_secret
    Theme.QUARTER -> R.array.theme_quarter
    Theme.ART -> R.array.theme_art
    Theme.SACRED -> R.array.theme_sacred
    Theme.GREEN -> R.array.theme_green
    Theme.POWER -> R.array.theme_power
    Theme.MYSTERY -> R.array.theme_mystery
    Theme.LOCAL -> R.array.theme_local
}

/** Un nombre más largo no cabe en un título. */
private const val SHORT_NAME = 24
