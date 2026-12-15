package com.secretworld.auto.feature.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * La descarga de Gemma 4, que dura lo que duren 2,6 GB.
 *
 * Vive con el proceso, no con la pantalla: la actividad se rehace al cambiar
 * de idioma o de tema, y la descarga no debe empezar de nuevo por eso. Si el
 * proceso muere, el siguiente intento sigue donde se quedó (ver
 * [PackInstaller.installFile]).
 */
object Gemma4Download {

    sealed interface State {
        data object Missing : State
        data class Downloading(val percent: Int) : State
        /** [noSpace]: no cabe en el teléfono; insistir no sirve. */
        data class Failed(val reason: String, val noSpace: Boolean = false) : State
        data object Installed : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var flow: MutableStateFlow<State>? = null

    @Synchronized
    fun state(context: Context): StateFlow<State> = flow ?: MutableStateFlow(
        if (ModelStore(context.applicationContext).isAvailable(ModelCatalog.LLM_GEMMA4)) State.Installed else State.Missing,
    ).also { flow = it }

    /** Empieza a bajarlo, si no está ya bajando o instalado. */
    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        val state = state(app) as MutableStateFlow<State>
        if (state.value is State.Downloading || state.value == State.Installed) return
        state.value = State.Downloading(0)
        scope.launch {
            ModelStore(app).install(
                ModelCatalog.LLM_GEMMA4,
                onFraction = { f -> state.value = State.Downloading((f * 100).toInt().coerceIn(0, 99)) },
            )
                .onSuccess { state.value = State.Installed }
                .onFailure {
                    Log.e("SWVoice", "no se pudo bajar Gemma 4", it)
                    state.value = State.Failed(it.message ?: it.toString(), noSpace = it is NoSpaceException)
                }
        }
    }

    /** Lo que ocupa, para decirlo antes de bajarlo: "2,6". */
    fun sizeGb(locale: java.util.Locale): String = String.format(locale, "%.1f", ModelCatalog.LLM_GEMMA4.bytes / 1e9)
}
