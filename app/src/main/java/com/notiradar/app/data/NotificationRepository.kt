package com.notiradar.app.data

import android.util.LruCache
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.FilterDecision
import com.notiradar.app.domain.NoiseFilterEngine
import com.notiradar.app.domain.NotificationHash
import com.notiradar.app.domain.NotificationRule
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class IntakeResult(val savedCount: Int, val filteredCount: Int)

class NotificationRepository(
    private val dao: RawNotificationDao,
    private val recordFiltered: suspend (Int) -> Unit = {},
) {
    private val recentHashes = LruCache<String, Boolean>(1024)
    private val insertLock = Mutex()

    val latest = dao.observeLatest(limit = 200)

    fun search(term: String) = dao.search(term.trim(), limit = 200)

    suspend fun resetHistory(clear: suspend () -> Unit) = insertLock.withLock {
        try {
            clear()
        } finally {
            recentHashes.evictAll()
        }
    }

    suspend fun save(
        messages: List<CapturedNotification>,
        rules: List<NotificationRule> = emptyList(),
    ): IntakeResult = insertLock.withLock {
        val unseen = messages.map { NotificationHash.compute(it) to it }
            .distinctBy { it.first }
            .mapNotNull { (hash, message) ->
                val previous = recentHashes.get(hash)
                if (previous == true) return@mapNotNull null
                val decision = NoiseFilterEngine.evaluate(message, rules)
                if (previous == false && !decision.keep) null else EvaluatedNotification(hash, message, decision)
            }
        val rows = unseen.mapNotNull { (hash, message, decision) ->
            if (!decision.keep) return@mapNotNull null
            RawNotification(
                sourceApp = message.source.id,
                conversationTitle = message.conversationTitle,
                senderName = message.senderName,
                content = message.content,
                isAtMe = decision.isAtMe,
                isVip = decision.isVip,
                contentHash = hash,
                timestamp = message.timestamp,
            )
        }
        val saved = if (rows.isEmpty()) 0 else dao.insertAll(rows).count { it != -1L }
        // Re-evaluate rejected messages when they recur so new VIP rules can admit them.
        unseen.forEach { recentHashes.put(it.hash, it.decision.keep) }
        val filtered = unseen.size - rows.size
        if (filtered > 0) recordFiltered(filtered)
        IntakeResult(saved, filtered)
    }

    private data class EvaluatedNotification(
        val hash: String,
        val message: CapturedNotification,
        val decision: FilterDecision,
    )
}
