package com.notiradar.app.service

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.notiradar.app.RadarApplication
import com.notiradar.app.domain.DigestSlot
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.DateTimeException

class DigestWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val radar = applicationContext as RadarApplication
        val slotType = inputData.getString(DigestScheduler.KEY_SLOT) ?: return Result.failure()
        return try {
            val slot = if (slotType == DigestScheduler.MANUAL) null else DigestSlot.valueOf(slotType)
            if (slot != null) {
                val signature = inputData.getString(DigestScheduler.KEY_SIGNATURE) ?: return Result.failure()
                val scheduledAt = inputData.getLong(DigestScheduler.KEY_SCHEDULED_AT, 0)
                if (!radar.digestScheduler.scheduleSuccessor(slot, scheduledAt, signature)) return Result.success()
            }
            when (val outcome = radar.digestRunner.run(slotType)) {
                is DigestOutcome.Saved -> {
                    if (slot != null) {
                        try {
                            radar.digestRunner.ifReportExists(outcome.reportId) {
                                radar.digestReadyNotifier.post(slot, outcome)
                            }
                        } catch (_: SQLiteException) {
                            Log.w("DigestWorker", "Could not confirm the saved digest for notification")
                        }
                    }
                    Result.success(workDataOf("status" to "saved"))
                }
                DigestOutcome.Empty -> Result.success(workDataOf("status" to "empty"))
                DigestOutcome.Unconfigured -> failed("unconfigured")
            }
        } catch (error: DigestHttpException) {
            if (error.retryable && runAttemptCount < 3) Result.retry() else failed("http")
        } catch (_: IOException) {
            if (runAttemptCount < 3) Result.retry() else failed("network")
        } catch (_: GeneralSecurityException) {
            failed("unconfigured")
        } catch (_: DateTimeException) {
            failed("response")
        } catch (_: IllegalArgumentException) {
            failed("response")
        } catch (_: SQLiteException) {
            failed("storage")
        } catch (_: IllegalStateException) {
            failed("storage")
        }
    }

    private fun failed(status: String): Result = Result.failure(workDataOf("status" to status))
}
