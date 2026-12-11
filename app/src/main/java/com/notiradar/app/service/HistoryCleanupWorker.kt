package com.notiradar.app.service

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.notiradar.app.RadarApplication
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

class HistoryCleanupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val radar = applicationContext as RadarApplication
        return try {
            radar.digestRunner.pruneHistory {
                radar.preferences.readHistoryRetention().cutoff(Instant.now())
            }
            Result.success()
        } catch (_: IOException) {
            retryOrFail()
        } catch (_: SQLiteException) {
            retryOrFail()
        }
    }

    private fun retryOrFail(): Result = if (runAttemptCount < 3) Result.retry() else Result.failure()

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "notiradar.history.retention", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<HistoryCleanupWorker>(1, TimeUnit.DAYS).build(),
            )
        }

        fun cleanSoon(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "notiradar.history.retention.now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<HistoryCleanupWorker>().build(),
            )
        }
    }
}
