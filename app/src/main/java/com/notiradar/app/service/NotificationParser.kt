package com.notiradar.app.service

import android.app.Notification
import androidx.core.app.NotificationCompat
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.NotificationSource

object NotificationParser {
    fun parse(
        packageName: String,
        notification: Notification,
        postTime: Long,
    ): List<CapturedNotification> {
        val source = NotificationSource.fromPackage(packageName) ?: return emptyList()
        val extras = notification.extras
        val style = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(notification)
        val conversation = style?.conversationTitle?.toString()?.trim().orEmpty()
            .ifEmpty { extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty() }
        val notificationTime = notification.`when`.takeIf { it > 0 } ?: postTime

        val messages = style?.messages.orEmpty().mapNotNull { message ->
            val text = message.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            CapturedNotification(
                source = source,
                conversationTitle = conversation,
                senderName = message.person?.name?.toString()?.trim().orEmpty(),
                content = text,
                timestamp = message.timestamp,
            )
        }
        if (messages.isNotEmpty()) return messages

        val content = sequenceOf(Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT)
            .mapNotNull { extras?.getCharSequence(it)?.toString()?.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return emptyList()

        return listOf(
            CapturedNotification(
                source = source,
                conversationTitle = conversation,
                senderName = "",
                content = content,
                timestamp = notificationTime,
            ),
        )
    }
}
