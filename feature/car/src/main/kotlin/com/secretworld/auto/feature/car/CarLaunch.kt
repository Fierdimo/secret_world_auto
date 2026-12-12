package com.secretworld.auto.feature.car

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.car.app.notification.CarPendingIntent

/**
 * Traer Secret World a la pantalla del coche desde el teléfono.
 *
 * «Hey Google, abre Secret World» con Android Auto conectado abre la actividad
 * del **teléfono**: es lo que el asistente sabe abrir. Esa actividad llama a
 * esto y la app pasa al coche, que es donde se quería.
 */
object CarLaunch {

    /** Si hay una sesión con el coche ahora mismo. */
    @Volatile
    var connected: Boolean = false
        internal set

    /** @return si se pidió al coche que la abriera. */
    fun bringToCar(context: Context): Boolean {
        if (!connected) return false
        val intent = Intent(Intent.ACTION_VIEW)
            .setComponent(ComponentName(context, SecretWorldCarAppService::class.java))
            .putExtra(EXTRA_LISTEN, true)
        return runCatching {
            CarPendingIntent.getCarApp(context, REQUEST, intent, 0).send()
        }.onFailure { Log.w("SWCar", "no se pudo traer la app al coche: $it") }.isSuccess
    }

    /** Se abre para hablarle: escucha ya. */
    internal const val EXTRA_LISTEN = "com.secretworld.auto.LISTEN"
    private const val REQUEST = 7
}
