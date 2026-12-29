package com.ikko.aura.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** La sauvegarde de chaque jour, app ouverte ou non. Manquée (téléphone éteint, batterie faible), le système la fait dès que possible. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps { fun backup(): AppBackup }

    override suspend fun doWork(): Result {
        val backup = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).backup()
        val done = backup.backupNow()
        done.onFailure { android.util.Log.w("WispBackup", "sauvegarde automatique échouée", it) }
        return if (done.isSuccess) Result.success() else if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
    }

    companion object {
        private const val NAME = "wisp-sauvegarde"
        private const val MAX_RETRIES = 3

        val CONSTRAINTS: Constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(CONSTRAINTS)
                    .setInitialDelay(15, TimeUnit.MINUTES) // Jamais pendant les premières minutes d'usage après une installation.
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }
        }
    }
}
