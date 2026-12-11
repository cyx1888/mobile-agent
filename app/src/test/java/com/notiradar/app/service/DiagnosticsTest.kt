package com.notiradar.app.service

import com.notiradar.app.data.RawNotification
import com.notiradar.app.domain.CampusDemo
import com.notiradar.app.domain.NoiseFilterEngine
import com.notiradar.app.domain.NotificationSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class DiagnosticsTest {
    @Test
    fun demoExercisesNoisePriorityAndRecruiting() {
        val messages = CampusDemo.messages(1_000_000L)
        val results = messages.map { NoiseFilterEngine.evaluate(it, emptyList()) }
        assertEquals(10, messages.size)
        assertEquals(5, results.count { !it.keep })
        assertEquals(1, results.count { it.isAtMe })
        assertTrue(messages.any { it.source == NotificationSource.SMS && "面试" in it.content })
    }

    @Test
    fun diagnosticsDoNotIncludeMessageOrIdentityFields() {
        val row = RawNotification(
            sourceApp = "wechat", conversationTitle = "真实群名称", senderName = "真实发送人",
            content = "实际正文 123456", isAtMe = true, contentHash = "private-hash", timestamp = 500_000,
        )
        val result = redactedDiagnostics(true, false, true, listOf(row))
        assertTrue("source_app=wechat" in result)
        assertTrue("content=[已脱敏" in result)
        assertTrue("监听连接：未连接" in result)
        listOf(row.conversationTitle, row.senderName, row.content, row.contentHash, "500000").forEach {
            assertFalse(it in result)
        }
    }
}
