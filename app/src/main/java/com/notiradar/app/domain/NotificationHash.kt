package com.notiradar.app.domain

import java.security.MessageDigest
import java.text.Normalizer

object NotificationHash {
    private val whitespace = Regex("""[\s\p{Z}]+""")
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val HEX = "0123456789abcdef"

    fun compute(message: CapturedNotification): String {
        val normalizedContent = Normalizer.normalize(message.content, Normalizer.Form.NFC)
            .replace(whitespace, " ")
            .trim()
        val key = listOf(
            message.source.id,
            message.conversationTitle,
            message.senderName,
            normalizedContent,
            Math.floorDiv(message.timestamp, MILLIS_PER_MINUTE).toString(),
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xff
                append(HEX[value ushr 4])
                append(HEX[value and 0x0f])
            }
        }
    }
}
