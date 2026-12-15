package com.secretworld.auto.feature.car

import androidx.car.app.CarContext
import androidx.car.app.model.Action
import com.secretworld.auto.domain.Place
import com.secretworld.auto.feature.voice.NarrationController

/** La acción principal, resaltada, desde la API 4 del coche. */
internal const val PRIMARY_ACTION_API = 4

/** Botones desactivados, desde la API 5. */
private const val ENABLED_API = 5

/** Lo que hace la voz con un sitio: el botón de escucharlo cambia con ello. */
internal enum class Sound { NONE, PREPARING, PLAYING }

internal fun soundOf(state: NarrationController.State, place: Place): Sound = when (state) {
    is NarrationController.State.Synthesizing -> if (state.placeName == place.name) Sound.PREPARING else Sound.NONE
    is NarrationController.State.Playing -> if (state.placeName == place.name) Sound.PLAYING else Sound.NONE
    else -> Sound.NONE
}

/** «Escuchar», «Preparando…» o «Detener», según lo que suene. */
internal fun listenAction(carContext: CarContext, companion: CarCompanion, place: Place, primary: Boolean = false): Action {
    val listen = Action.Builder()
    when (soundOf(companion.narration.state.value, place)) {
        Sound.NONE -> listen.setTitle(carContext.getString(R.string.car_listen)).setOnClickListener { companion.listen(place) }
        // Mientras se prepara, el botón lo dice y no se puede volver a pulsar.
        Sound.PREPARING -> {
            listen.setTitle(carContext.getString(R.string.car_preparing)).setOnClickListener { }
            if (carContext.carAppApiLevel >= ENABLED_API) listen.setEnabled(false)
        }
        Sound.PLAYING -> listen.setTitle(carContext.getString(R.string.car_stop_listening)).setOnClickListener { companion.interrupt() }
    }
    if (primary && carContext.carAppApiLevel >= PRIMARY_ACTION_API) listen.setFlags(Action.FLAG_PRIMARY)
    return listen.build()
}
