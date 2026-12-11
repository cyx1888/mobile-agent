package com.notiradar.app.domain

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NotificationHashTest {
    private val message = CapturedNotification(
        source = NotificationSource.WECHAT,
        conversationTitle = "group",
        senderName = "Alice",
        content = "café ok",
        timestamp = 120_000L,
    )

    @Test
    fun matchesSha256OfDelimitedUtf8Key() {
        val key = "wechat|group|Alice|café ok|2"
        val expected = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        assertEquals(expected, NotificationHash.compute(message))
    }

    @Test
    fun normalizesUnicodeAndWhitespaceWithinTheSameMinute() {
        val repeated = message.copy(content = " cafe\u0301\t\u3000ok\n", timestamp = 179_999L)

        assertEquals(NotificationHash.compute(message), NotificationHash.compute(repeated))
    }

    @Test
    fun keepsDifferentMessagesAndMinuteBoundariesDistinct() {
        listOf(
            message.copy(source = NotificationSource.QQ),
            message.copy(conversationTitle = "another group"),
            message.copy(senderName = "Bob"),
            message.copy(content = "deadline"),
            message.copy(timestamp = 180_000L),
        ).forEach { different ->
            assertNotEquals(NotificationHash.compute(message), NotificationHash.compute(different))
        }
    }

    @Test
    fun floorsNegativeTimestamps() {
        val beforeEpoch = message.copy(timestamp = -1L)

        assertEquals(
            NotificationHash.compute(message.copy(timestamp = -60_000L)),
            NotificationHash.compute(beforeEpoch),
        )
        assertNotEquals(
            NotificationHash.compute(message.copy(timestamp = 0L)),
            NotificationHash.compute(beforeEpoch),
        )
    }
}
