package com.ikko.aura.data.releases

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Le passage quotidien de l'alerte de sortie, app ouverte ou non, quand il y a un réseau et assez de batterie. */
class ReleaseAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun alerts(): ReleaseAlerts }

    override suspend fun doWork(): Result {
        val done = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).alerts().check()
        // Sans réponse, encore deux essais, puis on attend le lendemain.
        return if (!done && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "wisp-sorties"
        private const val MAX_RETRIES = 2

        val CONSTRAINTS: Constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        fun apply(context: Context, on: Boolean) {
            runCatching {
                val work = WorkManager.getInstance(context)
                if (!on) { work.cancelUniqueWork(NAME); return }
                val request = PeriodicWorkRequestBuilder<ReleaseAlertWorker>(1, TimeUnit.DAYS)
                    .setConstraints(CONSTRAINTS)
                    .setInitialDelay(10, TimeUnit.MINUTES)
                    .build()
                work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }
        }
    }
}
