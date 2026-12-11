package com.notiradar.app.service

import androidx.room.withTransaction
import com.notiradar.app.data.DdlItem
import com.notiradar.app.data.DigestReport
import com.notiradar.app.data.RadarDatabase
import com.notiradar.app.data.RawNotification
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.DigestEndpoint
import com.notiradar.app.domain.DigestInputMessage
import com.notiradar.app.domain.DigestPromptBuilder
import com.notiradar.app.domain.DigestSourceMatcher
import com.notiradar.app.domain.NoiseFilterEngine
import com.notiradar.app.domain.NotificationRule
import com.notiradar.app.domain.NotificationSource
import java.time.Clock
import java.time.DateTimeException
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface DigestOutcome {
    data class Saved(val reportId: Long, val ddlCount: Int) : DigestOutcome
    data object Empty : DigestOutcome
    data object Unconfigured : DigestOutcome
}

class DigestRunner(
    private val database: RadarDatabase,
    private val readEndpoint: suspend () -> DigestEndpoint?,
    private val totalFilteredNoise: suspend () -> Long,
    private val ai: DigestAiClient = DigestAiClient(),
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val mutex = Mutex()
    private val storageLock = Mutex()
    private var historyGeneration = 0L
    private val promptBuilder = DigestPromptBuilder()

    suspend fun run(slotType: String): DigestOutcome = mutex.withLock runDigest@{
        val rawDao = database.rawNotificationDao()
        val snapshot = storageLock.withLock {
            selectBatch().takeIf { it.isNotEmpty() }?.let {
                BatchSnapshot(it, historyGeneration, totalFilteredNoise())
            }
        } ?: return@runDigest DigestOutcome.Empty
        val endpoint = readEndpoint() ?: return@runDigest DigestOutcome.Unconfigured
        if (storageLock.withLock { snapshot.generation != historyGeneration }) return@runDigest DigestOutcome.Empty
        val now = ZonedDateTime.ofInstant(clock.instant(), zone())
        val input = snapshot.messages.map { it.message }
        val result = ai.summarize(endpoint, promptBuilder.build(input, now))
        val output = result.output

        val sources = DigestSourceMatcher(input)
        val deadlines = output.ddlItems.mapNotNull { ddl ->
            val evidence = sources.match(ddl.sourceGroup, ddl.sourceQuote) ?: return@mapNotNull null
            val dueTime = try {
                ddl.dueTimeMillis(now.zone)
            } catch (_: DateTimeException) {
                null
            } catch (_: ArithmeticException) {
                null
            }
            DdlItem(
                reportId = 0L, title = ddl.title, dueTimeMillis = dueTime,
                dueTimeText = ddl.dueTimeText, location = ddl.location, requirements = ddl.requirements,
                sourceGroup = evidence.group, sourceQuote = evidence.quote,
            )
        }
        val priorities = output.priorityInstructions.mapNotNull { priority ->
            val evidence = sources.match(priority.sourceGroup, priority.sourceQuote) ?: return@mapNotNull null
            priority.copy(sourceGroup = evidence.group, sourceQuote = evidence.quote)
        }
        val reportMarkdown = buildString {
            if (priorities.isNotEmpty()) {
                appendLine("## 高优指令")
                priorities.forEach {
                    appendLine("- ${it.sourceGroup} · ${it.instruction}（原文：${it.sourceQuote}）")
                }
                appendLine()
            }
            append(output.summary)
        }

        storageLock.withLock commit@{
            if (snapshot.generation != historyGeneration) return@commit DigestOutcome.Empty
            database.withTransaction {
                val reportDao = database.digestReportDao()
                val noiseCount = (snapshot.noise - reportDao.reportedNoise()).coerceIn(0, Int.MAX_VALUE.toLong())
                val reportId = reportDao.insert(
                    DigestReport(
                        slotType = slotType, createdAt = clock.millis(), summaryMarkdown = reportMarkdown,
                        rawCount = snapshot.messages.size, noiseFilteredCount = noiseCount.toInt(),
                        promptTokens = result.promptTokens, completionTokens = result.completionTokens,
                    ),
                )
                database.ddlItemDao().insertAll(deadlines.map { it.copy(reportId = reportId) })
                check(rawDao.assignBatch(snapshot.messages.map { it.id }, reportId) == snapshot.messages.size) {
                    "Pending notifications changed while creating a digest"
                }
                DigestOutcome.Saved(reportId, deadlines.size)
            }
        }
    }

    suspend fun clearHistory(afterClear: suspend () -> Unit = {}) = storageLock.withLock {
        database.withTransaction {
            database.rawNotificationDao().deleteAll()
            database.ddlItemDao().deleteAll()
            database.digestReportDao().deleteAll()
        }
        historyGeneration++
        afterClear()
    }

    // Wait for any active request so its selected raw rows remain available for the commit.
    suspend fun pruneHistory(cutoff: suspend () -> Long?): Int = mutex.withLock {
        storageLock.withLock {
            cutoff()?.let { database.rawNotificationDao().deleteBefore(it) } ?: 0
        }
    }

    internal suspend fun ifReportExists(reportId: Long, action: () -> Unit) = storageLock.withLock {
        if (database.digestReportDao().exists(reportId)) action()
    }

    private suspend fun selectBatch(): List<BatchMessage> {
        val rawDao = database.rawNotificationDao()
        val rules = database.vipRuleDao().enabled().map { NotificationRule(it.ruleType, it.pattern) }
        while (true) {
            val rows = rawDao.pending(BATCH_LIMIT)
            if (rows.isEmpty()) return emptyList()
            val excluded = mutableListOf<Long>()
            val included = rows.mapNotNull { row ->
                val message = digestMessage(row, rules)
                if (message == null) excluded.add(row.id)
                message?.let { BatchMessage(row.id, it) }
            }
            if (excluded.isNotEmpty()) rawDao.excludeFromDigest(excluded)
            if (included.isNotEmpty()) {
                var characters = 0L
                return included.takeWhile { row ->
                    val keep = characters == 0L || characters + row.message.content.length <= CHARACTER_BUDGET
                    characters += row.message.content.length
                    keep
                }
            }
        }
    }

    private fun digestMessage(row: RawNotification, rules: List<NotificationRule>): DigestInputMessage? {
        val source = NotificationSource.entries.firstOrNull { it.id == row.sourceApp } ?: return null
        val captured = CapturedNotification(source, row.conversationTitle, row.senderName, row.content, row.timestamp)
        val decision = NoiseFilterEngine.evaluate(captured, rules)
        if (!decision.keep) return null
        return DigestInputMessage(
            group = row.conversationTitle.ifBlank { row.senderName.ifBlank { source.displayName } },
            source = source.id, sender = row.senderName, content = row.content, timestamp = row.timestamp,
            isAtMe = decision.isAtMe, isVip = decision.isVip,
        )
    }

    private data class BatchMessage(val id: Long, val message: DigestInputMessage)
    private data class BatchSnapshot(val messages: List<BatchMessage>, val generation: Long, val noise: Long)

    private companion object {
        const val BATCH_LIMIT = 80
        const val CHARACTER_BUDGET = 24_000
    }
}
