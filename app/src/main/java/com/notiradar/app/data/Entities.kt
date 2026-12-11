package com.notiradar.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "raw_notifications",
    indices = [Index(value = ["content_hash"], unique = true), Index(value = ["timestamp"])],
)
data class RawNotification(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "source_app") val sourceApp: String,
    @ColumnInfo(name = "conversation_title") val conversationTitle: String,
    @ColumnInfo(name = "sender_name") val senderName: String,
    val content: String,
    @ColumnInfo(name = "is_at_me") val isAtMe: Boolean,
    @ColumnInfo(name = "is_vip") val isVip: Boolean = false,
    @ColumnInfo(name = "content_hash") val contentHash: String,
    val timestamp: Long,
    @ColumnInfo(name = "batch_id") val batchId: Long? = null,
    @ColumnInfo(name = "digest_excluded", defaultValue = "0") val digestExcluded: Boolean = false,
)

@Entity(tableName = "digest_reports")
data class DigestReport(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "slot_type") val slotType: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "summary_markdown") val summaryMarkdown: String,
    @ColumnInfo(name = "raw_count") val rawCount: Int,
    @ColumnInfo(name = "noise_filtered_count") val noiseFilteredCount: Int,
    @ColumnInfo(name = "prompt_tokens") val promptTokens: Int,
    @ColumnInfo(name = "completion_tokens") val completionTokens: Int,
)

@Entity(
    tableName = "ddl_items",
    foreignKeys = [
        ForeignKey(
            entity = DigestReport::class,
            parentColumns = ["id"],
            childColumns = ["report_id"],
        ),
    ],
    indices = [Index(value = ["report_id"])],
)
data class DdlItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "report_id") val reportId: Long,
    val title: String,
    @ColumnInfo(name = "due_time_millis") val dueTimeMillis: Long?,
    @ColumnInfo(name = "due_time_text") val dueTimeText: String,
    val location: String?,
    val requirements: String?,
    @ColumnInfo(name = "source_group") val sourceGroup: String,
    @ColumnInfo(name = "source_quote") val sourceQuote: String,
    @ColumnInfo(name = "is_added_to_calendar") val isAddedToCalendar: Boolean = false,
    val status: String = "PENDING",
)

@Entity(tableName = "vip_rules")
data class VipRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "rule_type") val ruleType: String,
    val pattern: String,
    val enabled: Boolean = true,
)
