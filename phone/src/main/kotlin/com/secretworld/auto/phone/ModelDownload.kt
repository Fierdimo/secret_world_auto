package com.secretworld.auto.phone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.secretworld.auto.feature.voice.Gemma4Download
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformWhile
import java.util.concurrent.TimeUnit

/**
 * La descarga de Gemma 4 en el móvil. Son 2,6 GB: el teléfono se guarda en el
 * bolsillo, se apaga la pantalla o se sale de casa a mitad. Por eso la lleva el
 * sistema (WorkManager): sigue con la app cerrada, espera al wifi y, si se
 * corta, continúa donde se quedó ([Gemma4Download]).
 */
internal object ModelDownload {

    enum class Kind { MISSING, DOWNLOADING, WAITING, NO_SPACE, FAILED, INSTALLED }

    data class State(val kind: Kind, val percent: Int = 0)

    fun state(context: Context): Flow<State> = combine(
        Gemma4Download.state(context),
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK),
    ) { download, works ->
        val queued = works.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }
        of(download, queued)
    }.distinctUntilChanged()

    private fun of(download: Gemma4Download.State, queued: Boolean): State = when (download) {
        Gemma4Download.State.Installed -> State(Kind.INSTALLED)
        is Gemma4Download.State.Downloading -> State(Kind.DOWNLOADING, download.percent)
        is Gemma4Download.State.Failed -> State(if (download.noSpace) Kind.NO_SPACE else if (queued) Kind.WAITING else Kind.FAILED)
        Gemma4Download.State.Missing -> State(if (queued) Kind.WAITING else Kind.MISSING)
    }

    /** Empieza, o espera al wifi. Con [anyNetwork], también con los datos del móvil: lo decide quien los paga. */
    fun start(context: Context, anyNetwork: Boolean = false) {
        val work = OneTimeWorkRequestBuilder<Worker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (anyNetwork) NetworkType.CONNECTED else NetworkType.UNMETERED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, work)
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

        override suspend fun doWork(): Result {
            show(0)
            Gemma4Download.start(applicationContext)
            var last: Gemma4Download.State = Gemma4Download.State.Missing
            Gemma4Download.state(applicationContext)
                .transformWhile { emit(it); it is Gemma4Download.State.Downloading }
                .conflate()
                .collect {
                    last = it
                    if (it is Gemma4Download.State.Downloading) show(it.percent)
                }
            val ended = last
            return when {
                ended == Gemma4Download.State.Installed -> Result.success()
                ended is Gemma4Download.State.Failed && ended.noSpace -> Result.failure()
                runAttemptCount >= MAX_TRIES -> Result.failure()
                else -> Result.retry()
            }
        }

        /** El aviso con la barra, que es lo que deja seguir con la app cerrada. */
        private suspend fun show(percent: Int) {
            // Reintentando en segundo plano, Android puede no dejar ponerlo: se sigue sin él.
            runCatching { setForeground(info(percent)) }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Log.w(TAG, "descarga sin aviso: $it")
                }
        }

        override suspend fun getForegroundInfo(): ForegroundInfo = info(0)

        private fun info(percent: Int): ForegroundInfo {
            val app = applicationContext
            app.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, app.getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW),
            )
            val open = PendingIntent.getActivity(app, 0, Intent(app, PhoneActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val note = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(app.getString(R.string.download_title))
                .setProgress(100, percent, percent == 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .build()
            return ForegroundInfo(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }
    }

    private const val TAG = "SWDownload"
    private const val WORK = "gemma4"
    private const val CHANNEL = "download"
    private const val NOTE = 1
    private const val MAX_TRIES = 10
}
