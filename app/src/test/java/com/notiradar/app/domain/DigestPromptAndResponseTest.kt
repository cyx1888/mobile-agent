package com.notiradar.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestPromptAndResponseTest {
    private val now = ZonedDateTime.parse("2026-12-11T18:30:42+08:00[Asia/Shanghai]")
    private val valid = """
        {"ddl_items":[{"title":"提交报告","due_time_iso":"2026-12-12T17:00:00+08:00",
        "due_time_text":"明天 17:00","location":null,"requirements":"PDF","source_group":"课程群",
        "source_quote":"明天 17:00 前交报告"}],"priority_instructions":[],
        "cross_group_summary":"报告明天截止。"}
    """.trimIndent()

    @Test
    fun injectsLocalTimeWeekdayAndEscapesMessageData() {
        val message = DigestInputMessage("课程群", "wechat", "助教", "明天交报告\n\"PDF\"", now.toInstant().toEpochMilli(), true, false)
        val (system, user) = DigestPromptBuilder().build(listOf(message), now)

        assertEquals("system", system.role)
        assertTrue(system.content.contains("2026-12-11T18:30:42+08:00 星期五"))
        assertTrue(system.content.contains("Asia/Shanghai"))
        listOf("ddl_items", "priority_instructions", "cross_group_summary", "source_quote")
            .forEach { field -> assertTrue(system.content.contains(field)) }
        val body = Json.parseToJsonElement(user.content).jsonArray.single().jsonObject
        assertEquals(message.content, body.getValue("content").jsonPrimitive.content)
        assertTrue(body.getValue("message_time").jsonPrimitive.content.endsWith("+08:00"))
    }

    @Test
    fun parsesPlainAndFencedJson() {
        val plain = DigestResponseParser.parseContent(valid)
        val fenced = DigestResponseParser.parseContent("  ```JSON\r\n$valid\r\n```  ")

        assertEquals(plain, fenced)
        val ddl = plain.ddlItems.single()
        assertNull(ddl.location)
        assertEquals("明天 17:00 前交报告", ddl.sourceQuote)
        assertEquals(Instant.parse("2026-12-12T09:00:00Z").toEpochMilli(), ddl.dueTimeMillis(now.zone))
        assertEquals(ddl.dueTimeMillis(now.zone), ddl.copy(dueTimeIso = "2026-12-12T17:00").dueTimeMillis(ZoneId.of("Asia/Shanghai")))
    }

    @Test
    fun rejectsMalformedMissingOrBlankFields() {
        assertThrows(SerializationException::class.java) { DigestResponseParser.parseContent("{garbled}") }
        assertTrue(DigestResponseParser.parseContent(valid.replace("\"location\":null,", "")).ddlItems.isEmpty())
        assertTrue(DigestResponseParser.parseContent(valid.replace("明天 17:00 前交报告", " ")).ddlItems.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            DigestResponseParser.parseResponse("""{"choices":[{"message":{"content":"{}"},"finish_reason":"length"}]}""")
        }
    }
}
