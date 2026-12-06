package com.secretworld.auto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Mientras dura un itinerario, la app sigue sabiendo dónde está el coche aunque
 * el navegador esté delante.
 *
 * Android solo da la posición unas pocas veces por hora a una app en segundo
 * plano. Con Organic Maps o Google Maps a pantalla completa, Secret World queda
 * detrás y no se enteraba de que se había llegado a la parada: el itinerario se
 * quedaba en la primera. Un servicio en primer plano de tipo ubicación —lo que
 * hacen las apps de navegación— la mantiene llegando, con su aviso.
 *
 * No hace nada más: la posición sigue llegando a donde llegaba.
 */
class TripService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.trip_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.trip_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        // Sin permiso de ubicación Android no deja arrancarlo: entonces, como antes.
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(ID, notification)
            }
        }.onFailure {
            Log.w(TAG, "sin servicio de viaje", it)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "SWTrip"
        private const val CHANNEL = "trip"
        private const val ID = 7
        private const val NEXT_STOP_CHANNEL = "next_stop"
        private const val NEXT_STOP_ID = 8

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, TripService::class.java)) }
                .onSuccess { Log.i(TAG, "viaje en curso: la posición sigue llegando con la app detrás") }
                .onFailure { Log.w(TAG, "no se pudo empezar", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TripService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(NEXT_STOP_ID)
        }

        /**
         * La ruta a la siguiente parada, para abrirla en el navegador al tocar.
         *
         * Con el navegador delante, Android no deja a la app abrirlo ella misma
         * (bloquea los arranques desde segundo plano, también con este servicio
         * en marcha). Un aviso que el conductor toca sí puede.
         */
        fun offerRoute(context: Context, stopName: String, route: Intent) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(NEXT_STOP_CHANNEL, context.getString(R.string.next_stop_channel), NotificationManager.IMPORTANCE_HIGH),
            )
            val open = PendingIntent.getActivity(context, 1, route, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = Notification.Builder(context, NEXT_STOP_CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(context.getString(R.string.next_stop_notification, stopName))
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            runCatching { manager.notify(NEXT_STOP_ID, notification) }
                .onSuccess { Log.i(TAG, "siguiente parada en un aviso: $stopName (permiso: ${manager.areNotificationsEnabled()})") }
                .onFailure { Log.w(TAG, "sin aviso de la siguiente parada", it) }
        }
    }
}
