package com.secretworld.auto.feature.car

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.secretworld.auto.feature.voice.NarrationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * El viaje, aparte de las pantallas del coche: lo que se oye y se dice, el
 * recorrido, las llegadas y los avisos al pasar. Las pantallas solo lo enseñan.
 *
 * Se probó a cerrar la app al pasarle la ruta al navegador, para dejarlo solo
 * en el panel grande: Android Auto pone entonces su lanzador de apps y el
 * navegador sigue en el panel pequeño. Así que la app se queda en pantalla y el
 * viaje dura lo que la sesión, o hasta desconectar del coche.
 */
internal class CarTrip private constructor(context: Context) {

    private val app = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val companion = CarCompanion(app, scope)
    val voice = CarVoice(app, companion.language, scope)

    /** Si hay una pantalla del coche enganchada. */
    var onScreen = false
        private set

    private val connection = CarConnection(app).type
    private val disconnected = Observer<Int> { type ->
        if (type == CarConnection.CONNECTION_TYPE_NOT_CONNECTED && !onScreen) {
            Log.i(TAG, "coche desconectado: se acaba el viaje")
            end()
        }
    }
    private var debugReceiver: BroadcastReceiver? = null

    init {
        voice.onHeard = { readings ->
            companion.interrupt()
            if (readings.isEmpty()) companion.wake() else scope.launch { companion.hear(readings) }
        }
        scope.launch {
            companion.narration.state.collect { voice.speaking(it !is NarrationController.State.Idle) }
        }
        if (voice.hasPermission) voice.prepare()
        connection.observeForever(disconnected)
        listenToDebugPhrases()
    }

    /** Una pantalla del coche se engancha al viaje. */
    fun attach() {
        onScreen = true
    }

    /** Se fue la pantalla: el viaje se acaba con ella. */
    fun detach() {
        onScreen = false
        end()
    }

    private fun end() {
        if (current === this) current = null
        connection.removeObserver(disconnected)
        debugReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        debugReceiver = null
        CarLaunch.connected = false
        voice.release()
        companion.release()
        scope.cancel()
    }

    /**
     * Solo en compilaciones de pruebas: una frase escrita por adb llega como si se
     * hubiera dicho, con la app en pantalla o cerrada en el coche:
     * `adb shell am broadcast -a com.secretworld.auto.DEBUG_HEAR -p <paquete> --es text "…"`.
     */
    private fun listenToDebugPhrases() {
        if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val text = intent.getStringExtra("text")?.takeIf { it.isNotBlank() } ?: return
                Log.i(TAG, "frase de prueba: $text")
                companion.interrupt()
                scope.launch { companion.hear(listOf(text)) }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(DEBUG_HEAR), ContextCompat.RECEIVER_EXPORTED)
        debugReceiver = receiver
    }

    companion object {
        private const val TAG = "SWCar"
        private const val DEBUG_HEAR = "com.secretworld.auto.DEBUG_HEAR"

        private var current: CarTrip? = null

        /** El viaje en curso, o uno nuevo si no lo hay. */
        fun obtain(context: Context): CarTrip = current ?: CarTrip(context).also { current = it }
    }
}
