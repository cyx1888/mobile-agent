package com.notiradar.app.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.notiradar.app.data.RadarPreferences
import com.notiradar.app.domain.DigestSlot
import com.notiradar.app.domain.SlotSettings
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DigestScheduler(context: Context, private val preferences: RadarPreferences) {
    private val manager = WorkManager.getInstance(context)
    private val lock = Mutex()
    val manualWork = manager.getWorkInfosForUniqueWorkFlow(MANUAL_WORK)

    suspend fun ensureScheduled() = lock.withLock { scheduleAll() }

    suspend fun reschedule() = lock.withLock {
        manager.cancelAllWorkByTag(AUTOMATIC_TAG).await()
        scheduleAll()
    }

    suspend fun runDigestNow() {
        manager.enqueueUniqueWork(
            MANUAL_WORK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<DigestWorker>()
                .setInputData(workDataOf(KEY_SLOT to MANUAL))
                .setConstraints(network)
                .build(),
        ).await()
    }

    internal suspend fun scheduleSuccessor(slot: DigestSlot, scheduledAt: Long, signature: String): Boolean =
        lock.withLock {
            val settings = preferences.digestSettings.first()
            val config = settings.slots.getValue(slot)
            val now = ZonedDateTime.now()
            if (!settings.hasApiKey || !config.enabled || signature != signature(config, now)) {
                return@withLock false
            }
            val after = now.toInstant().toEpochMilli().coerceAtLeast(scheduledAt)
            enqueue(slot, config, ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(after), now.zone), now)
            true
        }

    private suspend fun scheduleAll() {
        val settings = preferences.digestSettings.first()
        if (!settings.hasApiKey) return
        val now = ZonedDateTime.now()
        settings.slots.forEach { (slot, config) ->
            if (config.enabled) enqueue(slot, config, now, now)
        }
    }

    private suspend fun enqueue(slot: DigestSlot, config: SlotSettings, after: ZonedDateTime, now: ZonedDateTime) {
        val next = nextOccurrence(config.time, after)
        val epoch = next.toInstant().toEpochMilli()
        val delay = Duration.between(now.toInstant(), next.toInstant()).toMillis().coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<DigestWorker>()
            .addTag(AUTOMATIC_TAG)
            .setInputData(workDataOf(
                KEY_SLOT to slot.name,
                KEY_SCHEDULED_AT to epoch,
                KEY_SIGNATURE to signature(config, now),
            ))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(network)
            .build()
        manager.enqueueUniqueWork("notiradar.digest.${slot.name}.$epoch", ExistingWorkPolicy.KEEP, request).await()
    }

    private fun signature(config: SlotSettings, now: ZonedDateTime): String = "${config.time}|${now.zone.id}"

    companion object {
        internal const val MANUAL = "MANUAL"
        internal const val KEY_SLOT = "slot"
        internal const val KEY_SCHEDULED_AT = "scheduled_at"
        internal const val KEY_SIGNATURE = "schedule_signature"
        private const val MANUAL_WORK = "notiradar.digest.manual"
        private const val AUTOMATIC_TAG = "notiradar.digest.automatic"
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        internal fun nextOccurrence(time: LocalTime, after: ZonedDateTime): ZonedDateTime {
            val date = after.toLocalDate()
            val today = date.atTime(time).atZone(after.zone)
            return if (today.isAfter(after)) today else date.plusDays(1).atTime(time).atZone(after.zone)
        }
    }
}
