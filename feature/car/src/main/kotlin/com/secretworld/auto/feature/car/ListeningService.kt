package com.secretworld.auto.feature.car

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Lo que permite seguir oyendo «Sícret» con el navegador delante.
 *
 * Android solo deja usar el micrófono a una app que no está en pantalla si
 * tiene un servicio en primer plano de tipo micrófono, con su notificación. No
 * hace nada más: la escucha la lleva [CarVoice]; esto solo la hace legítima
 * mientras Secret World está detrás de Google Maps.
 *
 * Se arranca al conectar con el coche, cuando la app está en pantalla —Android
 * no deja arrancarlo después, desde detrás—, y se para al desconectar.
 */
class ListeningService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.car_listening_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_car_mic)
            .setContentTitle(getString(R.string.car_title))
            .setContentText(getString(R.string.car_listening_note))
            .setOngoing(true)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID, notification)
            }
            running = true
            Log.i(TAG, "escucha en segundo plano: activa")
        }.onFailure {
            Log.w(TAG, "escucha en segundo plano no permitida: $it")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SWCarVoice"
        private const val CHANNEL = "listening"
        private const val ID = 11

        /** Si el servicio está en primer plano: sin él, detrás no se escucha. */
        @Volatile
        var running: Boolean = false
            private set

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, ListeningService::class.java)) }
                .onFailure { Log.w(TAG, "no se pudo arrancar la escucha en segundo plano: $it") }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ListeningService::class.java))
        }
    }
}
