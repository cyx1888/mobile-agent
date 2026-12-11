package com.notiradar.app.service

import android.app.Notification
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.NotificationSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class NotificationParserTest {
    @Test
    fun wechatMessagingStyleKeepsEachSenderAndTimestamp() {
        val user = Person.Builder().setName("我").build()
        val style = NotificationCompat.MessagingStyle(user)
            .setConversationTitle("操作系统课程群")
            .setGroupConversation(true)
            .addMessage("报告周五提交", 60_050L, Person.Builder().setName("王老师").build())
            .addMessage("收到", 61_000L, Person.Builder().setName("张三").build())
        val notification = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "chat")
            .setContentTitle("折叠标题")
            .setContentText("[2条] 张三：收到")
            .setStyle(style)
            .build()

        assertEquals(
            listOf(
                CapturedNotification(NotificationSource.WECHAT, "操作系统课程群", "王老师", "报告周五提交", 60_050L),
                CapturedNotification(NotificationSource.WECHAT, "操作系统课程群", "张三", "收到", 61_000L),
            ),
            NotificationParser.parse("com.tencent.mm", notification, 62_000L),
        )
    }

    @Test
    fun qqPrefersExpandedTextAndUsesNotificationTime() {
        val notification = plainNotification(bigText = "明天到教三 201", text = "折叠内容", time = 75_000L)

        val message = NotificationParser.parse("com.tencent.mobileqq", notification, 80_000L).single()

        assertEquals(CapturedNotification(NotificationSource.QQ, "测试会话", "", "明天到教三 201", 75_000L), message)
    }

    @Test
    fun dingtalkEmptyMessagingStyleUsesExtras() {
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("我").build())
            .setConversationTitle("实验室")
            .setGroupConversation(true)
        val notification = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "chat")
            .setStyle(style)
            .build()
        notification.extras.putCharSequence(Notification.EXTRA_TEXT, "实验安排已更新")

        val message = NotificationParser.parse("com.alibaba.android.rimet", notification, 80_000L).single()

        assertEquals(NotificationSource.DINGTALK, message.source)
        assertEquals("实验室", message.conversationTitle)
        assertEquals("实验安排已更新", message.content)
    }

    @Test
    fun weworkAndSmsUseShortTextAndFallBackToPostTime() {
        val notification = plainNotification(bigText = "  ", text = "通知正文")

        listOf(
            "com.tencent.wework" to NotificationSource.WEWORK,
            "com.vendor.MmS.client" to NotificationSource.SMS,
        ).forEach { (packageName, source) ->
            assertEquals(
                CapturedNotification(source, "测试会话", "", "通知正文", 80_000L),
                NotificationParser.parse(packageName, notification, 80_000L).single(),
            )
        }
    }

    @Test
    fun rejectsUnsupportedPackagesAndBlankBodies() {
        assertTrue(
            NotificationParser.parse("com.tencent.mm.other", plainNotification(text = "正文"), 1L).isEmpty(),
        )
        assertTrue(NotificationParser.parse("com.tencent.mm", plainNotification(text = "  "), 1L).isEmpty())
    }

    private fun plainNotification(
        bigText: String? = null,
        text: String,
        time: Long = 0L,
    ): Notification = Notification().apply {
        `when` = time
        extras = Bundle().apply {
            putCharSequence(Notification.EXTRA_TITLE, "测试会话")
            putCharSequence(Notification.EXTRA_BIG_TEXT, bigText)
            putCharSequence(Notification.EXTRA_TEXT, text)
        }
    }
}
