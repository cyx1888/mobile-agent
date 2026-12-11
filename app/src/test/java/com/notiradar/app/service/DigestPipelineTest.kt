package com.notiradar.app.service

import androidx.room.Room
import com.notiradar.app.data.NotificationRepository
import com.notiradar.app.data.RadarDatabase
import com.notiradar.app.data.RadarPreferences
import com.notiradar.app.data.RawNotification
import com.notiradar.app.data.VipRule
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.DigestEndpoint
import com.notiradar.app.domain.NotificationRule
import com.notiradar.app.domain.NotificationSource
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class DigestPipelineTest {
    @Test
    fun clearingHistoryDiscardsAnInFlightResponseWithoutRemovingNewNotifications() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RadarDatabase::class.java).build()
        val release = CountDownLatch(1)
        try {
            MockWebServer().use { server ->
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        if (release.await(5, TimeUnit.SECONDS)) response("明天 17:00 前提交")
                        else MockResponse().setResponseCode(503)
                }
                val dao = database.rawNotificationDao()
                val old = RawNotification(
                    sourceApp = "wechat", conversationTitle = "操作系统课程群", senderName = "陈老师",
                    content = "明天 17:00 前提交", isAtMe = false, contentHash = "old", timestamp = 1,
                )
                dao.insertAll(listOf(old))
                val endpoint = DigestEndpoint(server.url("/").toString(), "test-model", "test-key")
                val runner = DigestRunner(database, { endpoint }, { 0L })
                val running = async { runner.run("MANUAL") }
                try {
                    assertNotNull(withContext(Dispatchers.IO) { server.takeRequest(4, TimeUnit.SECONDS) })
                    runner.clearHistory()
                    dao.insertAll(listOf(old.copy(content = "新会话消息", contentHash = "new", timestamp = 2)))
                } finally {
                    release.countDown()
                }
                assertEquals(DigestOutcome.Empty, running.await())
                assertNull(database.digestReportDao().observeLatest().first())
                assertEquals("new", dao.pending(10).single().contentHash)
            }
        } finally {
            release.countDown()
            database.close()
        }
    }

    @Test
    fun filtersFifteenNotificationsAndCommitsTheReportDespiteUnsupportedItems() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val database = Room.inMemoryDatabaseBuilder(context, RadarDatabase::class.java).build()
        try {
            MockWebServer().use { server ->
                val prefs = RadarPreferences(context)
                val rawDao = database.rawNotificationDao()
                val repository = NotificationRepository(rawDao)
                val rules = listOf(
                    VipRule(ruleType = "VIP_SENDER", pattern = "梁导师"),
                    VipRule(ruleType = "VIP_KEYWORD", pattern = "阅卷安排"),
                    VipRule(ruleType = "GROUP_BLACKLIST", pattern = "课程闲聊群"),
                    VipRule(ruleType = "GROUP_BLACKLIST", pattern = "实验群", enabled = false),
                )
                rules.forEach { database.vipRuleDao().insert(it) }

                val sample = requireNotNull(javaClass.getResource("/sample_notifications.json")).readText(Charsets.UTF_8)
                val messages = Json.decodeFromString<List<SampleNotification>>(sample).map { it.toCaptured() }
                assertEquals(15, messages.size)
                val activeRules = database.vipRuleDao().enabled().map { NotificationRule(it.ruleType, it.pattern) }
                val intake = repository.save(messages, activeRules)
                assertEquals(8, intake.filteredCount)
                assertEquals(7, intake.savedCount)
                prefs.recordNoise(intake.filteredCount)
                assertEquals(8, prefs.noiseToday.first())
                assertEquals(0, repository.save(messages, activeRules).filteredCount)
                assertEquals(7, rawDao.pending(80).size)

                // Upgrade scenario: a sensitive notification was already captured by Stage 1.
                rawDao.insertAll(listOf(RawNotification(
                    sourceApp = "sms", conversationTitle = "旧短信", senderName = "", content = "旧验证码 661199",
                    isAtMe = false, contentHash = "legacy-test-row", timestamp = 1L,
                )))

                val endpoint = DigestEndpoint(server.url("/").toString(), "test-model", "test-key")
                val runner = DigestRunner(
                    database, { endpoint }, prefs::totalFilteredNoise,
                    clock = Clock.fixed(Instant.parse("2026-12-11T10:30:42Z"), ZoneOffset.UTC),
                    zone = { ZoneId.of("Asia/Shanghai") },
                )
                val originalQuote = messages.first().content
                server.enqueue(response(ddlQuote = "明天，１７：００前提交！"))
                val saved = runner.run("EVENING") as DigestOutcome.Saved
                assertEquals(1, saved.ddlCount)
                assertEquals(DigestOutcome.Empty, runner.run("MANUAL"))
                assertEquals(1, server.requestCount)

                run {
                    val request = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
                    assertEquals("/v1/chat/completions", request.path)
                    assertEquals("Bearer test-key", request.getHeader("Authorization"))
                    val payload = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    val prompts = payload.getValue("messages").jsonArray
                    val system = prompts[0].jsonObject.getValue("content").jsonPrimitive.content
                    assertTrue(system.contains("2026-12-11T18:30:42+08:00 星期五"))
                    val user = prompts[1].jsonObject.getValue("content").jsonPrimitive.content
                    assertEquals(7, Json.parseToJsonElement(user).jsonArray.size)
                    for (forbidden in listOf("428016", "572914", "661199", "今晚聚餐", "谢谢老师")) {
                        assertFalse(forbidden in user)
                    }
                    assertTrue("取件码 1168" in user)
                }

                val report = requireNotNull(database.digestReportDao().observeLatest().first())
                assertEquals(saved.reportId, report.id)
                assertEquals("EVENING", report.slotType)
                assertEquals(7, report.rawCount)
                assertEquals(8, report.noiseFilteredCount)
                assertEquals(219, report.promptTokens)
                assertEquals(75, report.completionTokens)
                assertTrue(report.summaryMarkdown.contains("高优指令"))
                assertFalse(report.summaryMarkdown.contains("不存在的通知"))
                val ddl = database.ddlItemDao().observeForReport(report.id).first().single()
                assertEquals(originalQuote, ddl.sourceQuote)
                assertEquals(Instant.parse("2026-12-12T09:00:00Z").toEpochMilli(), ddl.dueTimeMillis)
                val rows = repository.latest.first()
                assertEquals(7, rows.count { it.batchId == report.id })
                assertTrue(rows.single { it.content.startsWith("@所有人") }.isAtMe)
                assertTrue(rows.single { it.senderName == "梁导师" }.isVip)
                assertTrue(rows.single { it.content.contains("旧验证码") }.digestExcluded)
                assertNotNull(rows.single { it.content.contains("取件码") }.batchId)
            }
        } finally {
            database.close()
        }
    }

    private fun response(ddlQuote: String): MockResponse {
        val content = buildJsonObject {
            put("ddl_items", buildJsonArray {
                add(buildJsonObject {
                    put("title", "提交操作系统实验报告")
                    put("due_time_iso", "2026-12-12T17:00:00+08:00")
                    put("due_time_text", "明天 17:00")
                    put("location", kotlinx.serialization.json.JsonNull)
                    put("requirements", "学号-姓名.pdf")
                    put("source_group", "操作系统课程群")
                    put("source_quote", ddlQuote)
                })
                add(buildJsonObject {
                    put("title", "不存在的额外考试")
                    put("due_time_iso", "2026-12-12T08:00:00+08:00")
                    put("due_time_text", "明早")
                    put("location", "未知教室")
                    put("requirements", "纸笔")
                    put("source_group", "操作系统课程群")
                    put("source_quote", "明早八点有考试")
                })
            })
            put("priority_instructions", buildJsonArray {
                add(buildJsonObject {
                    put("instruction", "早上在实验楼领取设备")
                    put("source_group", "智能系统实验群")
                    put("source_quote", "明早 9:00 在实验楼 B305 集合领取设备")
                })
                add(buildJsonObject {
                    put("instruction", "不存在的通知")
                    put("source_group", "智能系统实验群")
                    put("source_quote", "活动已经取消")
                })
            })
            put("cross_group_summary", "操作系统实验报告明天截止，实验课改到教三 201。")
        }
        val envelope = buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("finish_reason", "stop")
                    put("message", buildJsonObject { put("content", "```json\n$content\n```") })
                })
            })
            put("usage", buildJsonObject {
                put("prompt_tokens", 219)
                put("completion_tokens", 75)
            })
        }
        return MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(envelope.toString())
    }

    @Serializable
    private data class SampleNotification(
        val source: String, val group: String, val sender: String, val content: String, val timestamp: Long,
    ) {
        fun toCaptured() = CapturedNotification(
            NotificationSource.entries.single { it.id == source }, group, sender, content, timestamp,
        )
    }
}
