package com.notiradar.app

import android.app.Application
import android.util.Log
import androidx.room.Room
import androidx.room.withTransaction
import com.notiradar.app.data.NotificationRepository
import com.notiradar.app.data.RadarDatabase
import com.notiradar.app.data.RadarPreferences
import com.notiradar.app.data.VipRule
import com.notiradar.app.domain.DigestSettings
import com.notiradar.app.domain.CampusDemo
import com.notiradar.app.domain.HistoryRetention
import com.notiradar.app.domain.NotificationRule
import com.notiradar.app.service.DigestRunner
import com.notiradar.app.service.DigestAiClient
import com.notiradar.app.service.DigestScheduler
import com.notiradar.app.service.DigestReadyNotifier
import com.notiradar.app.service.HistoryCleanupWorker
import com.notiradar.app.service.ListenerWatchWorker
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RadarApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, RadarDatabase::class.java, "notiradar.db")
            .addMigrations(RadarDatabase.MIGRATION_1_2)
            .build()
    }

    val notifications by lazy { NotificationRepository(database.rawNotificationDao()) { preferences.recordNoise(it) } }
    val preferences by lazy { RadarPreferences(this) }
    val digestScheduler by lazy { DigestScheduler(this, preferences) }
    private val digestAiClient by lazy { DigestAiClient() }
    val digestRunner by lazy { DigestRunner(database, preferences::readEndpoint, preferences::totalFilteredNoise, digestAiClient) }
    internal val digestReadyNotifier by lazy { DigestReadyNotifier(this) }
    val digestReports by lazy { database.digestReportDao().observeAll() }
    val deadlineItems by lazy { database.ddlItemDao().observeAll() }
    val priorityNotifications by lazy { database.rawNotificationDao().observePriority(30) }
    val pendingCount by lazy { database.rawNotificationDao().observePendingCount() }
    val tokenUsage by lazy { database.digestReportDao().observeTokenUsage() }
    val rules by lazy { database.vipRuleDao().observeAll() }
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        digestReadyNotifier.createChannel()
        ListenerWatchWorker.schedule(this)
        HistoryCleanupWorker.schedule(this)
        backgroundScope.launch {
            var previous: DigestSettings? = null
            preferences.digestSettings.distinctUntilChanged().collect { settings ->
                val old = previous
                if (old == null) {
                    refreshDigestSchedule()
                } else if (old.slots != settings.slots || old.hasApiKey != settings.hasApiKey) {
                    refreshDigestSchedule(replace = true)
                }
                previous = settings
            }
        }
    }

    suspend fun enabledNotificationRules(): List<NotificationRule> =
        database.vipRuleDao().enabled().map { NotificationRule(it.ruleType, it.pattern) }

    fun batchNotifications(reportId: Long) = database.rawNotificationDao().observeBatch(reportId)

    suspend fun setHistoryRetention(retention: HistoryRetention) {
        preferences.setHistoryRetention(retention)
        if (retention.days != null) HistoryCleanupWorker.cleanSoon(this)
    }

    suspend fun clearHistory() = withContext(NonCancellable) {
        notifications.resetHistory {
            digestRunner.clearHistory {
                digestReadyNotifier.cancelAll()
                preferences.resetNoiseCounts()
            }
        }
    }

    suspend fun injectCampusDemo() =
        notifications.save(CampusDemo.messages(System.currentTimeMillis()), enabledNotificationRules())

    internal suspend fun recentDiagnosticRows() = database.rawNotificationDao().latestForDiagnostics()

    suspend fun setTaskStatus(id: Long, status: String) = database.ddlItemDao().setStatus(id, status)

    suspend fun markAddedToCalendar(id: Long) = database.ddlItemDao().markAddedToCalendar(id)

    suspend fun addRule(type: String, value: String) {
        val pattern = value.trim()
        require(pattern.isNotEmpty()) { "请填写匹配文字。" }
        database.withTransaction {
            val dao = database.vipRuleDao()
            require(!dao.exists(type, pattern)) { "已经存在相同规则。" }
            dao.insert(VipRule(ruleType = type, pattern = pattern))
        }
    }

    suspend fun removeRule(id: Long) = database.vipRuleDao().delete(id)

    suspend fun testDigestConnection(settings: DigestSettings, apiKey: String, clearKey: Boolean) =
        digestAiClient.testConnection(preferences.previewEndpoint(settings, apiKey, clearKey))

    suspend fun refreshDigestSchedule(replace: Boolean = false) {
        try {
            if (replace) digestScheduler.reschedule() else digestScheduler.ensureScheduled()
        } catch (_: IOException) {
            Log.w("NotiRadar", "Could not read the digest schedule")
        } catch (_: IllegalStateException) {
            Log.w("NotiRadar", "Could not schedule the next digest")
        }
    }
}
