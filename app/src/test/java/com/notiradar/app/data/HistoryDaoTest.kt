package com.notiradar.app.data

import androidx.room.Room
import com.notiradar.app.domain.HistoryRetention
import com.notiradar.app.service.DigestRunner
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class HistoryDaoTest {
    @Test
    fun matchesContentGroupAndSenderInNewestFirstOrder() = runBlocking {
        withDatabase { database ->
            val dao = database.rawNotificationDao()
            dao.insertAll(listOf(
                notification("content", 1, content = "请提交 Lab 报告"),
                notification("group", 2, group = "LAB 课程群"),
                notification("sender", 3, sender = "Lab 助教"),
                notification("percent", 4, content = "完成 50%_"),
                notification("unrelated", 5, content = "完成 50XY"),
            ))
            assertEquals(listOf("sender", "group", "content"), dao.search("lab", 10).first().map { it.contentHash })
            assertEquals(listOf("percent"), dao.search("%_", 10).first().map { it.contentHash })
            assertEquals(listOf("sender"), dao.search("lab", 1).first().map { it.contentHash })
            assertEquals(emptyList<RawNotification>(), dao.search("找不到", 10).first())
        }
    }

    @Test
    fun retentionPrunesOnlyOlderRawRowsAndKeepsDigest() = runBlocking {
        withDatabase { database ->
            val runner = DigestRunner(database, { null }, { 0L })
            val now = Instant.parse("2026-12-11T10:00:00Z")
            assertEquals(HistoryRetention.THIRTY_DAYS, HistoryRetention.fromSetting(null))
            val cutoff = requireNotNull(HistoryRetention.SEVEN_DAYS.cutoff(now))
            assertEquals(Instant.parse("2026-12-04T10:00:00Z").toEpochMilli(), cutoff)
            assertNull(HistoryRetention.FOREVER.cutoff(now))
            val reportId = database.digestReportDao().insert(report())
            database.rawNotificationDao().insertAll(listOf(
                notification("expired", cutoff - 1).copy(batchId = reportId),
                notification("boundary", cutoff),
                notification("recent", cutoff + 1),
            ))
            assertEquals(0, runner.pruneHistory { HistoryRetention.FOREVER.cutoff(now) })
            assertEquals(1, runner.pruneHistory { cutoff })
            assertEquals(listOf("recent", "boundary"), database.rawNotificationDao().observeLatest(10).first().map { it.contentHash })
            assertEquals(reportId, database.digestReportDao().observeLatest().first()?.id)
            assertEquals(emptyList<RawNotification>(), database.rawNotificationDao().observeBatch(reportId).first())
        }
    }

    @Test
    fun clearHistoryRemovesDependentTasksButKeepsRules() = runBlocking {
        withDatabase { database ->
            val reportId = database.digestReportDao().insert(report())
            database.ddlItemDao().insert(DdlItem(
                reportId = reportId, title = "作业", dueTimeMillis = null, dueTimeText = "周五",
                location = null, requirements = null, sourceGroup = "课程", sourceQuote = "周五交作业",
            ))
            database.rawNotificationDao().insertAll(listOf(notification("raw", 10).copy(batchId = reportId)))
            database.vipRuleDao().insert(VipRule(ruleType = "VIP_SENDER", pattern = "老师"))
            DigestRunner(database, { null }, { 0L }).clearHistory()
            assertEquals(emptyList<RawNotification>(), database.rawNotificationDao().observeLatest(10).first())
            assertEquals(emptyList<DdlItem>(), database.ddlItemDao().observeAll().first())
            assertNull(database.digestReportDao().observeLatest().first())
            assertEquals("老师", database.vipRuleDao().observeAll().first().single().pattern)
        }
    }

    private suspend fun withDatabase(test: suspend (RadarDatabase) -> Unit) {
        val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RadarDatabase::class.java).build()
        try {
            test(database)
        } finally {
            database.close()
        }
    }

    private fun notification(
        key: String, time: Long, group: String = "课程", sender: String = "同学", content: String = "普通消息",
    ) = RawNotification(
        sourceApp = "wechat", conversationTitle = group, senderName = sender, content = content,
        isAtMe = false, contentHash = key, timestamp = time,
    )

    private fun report() = DigestReport(
        slotType = "NOON", createdAt = 100, summaryMarkdown = "日报", rawCount = 1,
        noiseFilteredCount = 0, promptTokens = 200, completionTokens = 10,
    )
}
