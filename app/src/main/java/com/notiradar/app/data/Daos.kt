package com.notiradar.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RawNotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(notifications: List<RawNotification>): List<Long>

    @Query("SELECT * FROM raw_notifications ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeLatest(limit: Int): Flow<List<RawNotification>>

    @Query("""
        SELECT * FROM raw_notifications
        WHERE instr(lower(content), lower(:term)) > 0
           OR instr(lower(conversation_title), lower(:term)) > 0
           OR instr(lower(sender_name), lower(:term)) > 0
        ORDER BY timestamp DESC, id DESC LIMIT :limit
    """)
    fun search(term: String, limit: Int): Flow<List<RawNotification>>

    @Query("SELECT * FROM raw_notifications ORDER BY timestamp DESC, id DESC LIMIT 3")
    suspend fun latestForDiagnostics(): List<RawNotification>

    @Query("DELETE FROM raw_notifications WHERE timestamp < :cutoff")
    suspend fun deleteBefore(cutoff: Long): Int

    @Query("DELETE FROM raw_notifications")
    suspend fun deleteAll()

    @Query("SELECT * FROM raw_notifications WHERE (is_at_me = 1 OR is_vip = 1) AND digest_excluded = 0 ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observePriority(limit: Int): Flow<List<RawNotification>>

    @Query("SELECT * FROM raw_notifications WHERE batch_id = :reportId ORDER BY timestamp DESC, id DESC")
    fun observeBatch(reportId: Long): Flow<List<RawNotification>>

    @Query("SELECT COUNT(*) FROM raw_notifications WHERE batch_id IS NULL AND digest_excluded = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM raw_notifications WHERE batch_id IS NULL AND digest_excluded = 0 ORDER BY id LIMIT :limit")
    suspend fun pending(limit: Int): List<RawNotification>

    @Query("UPDATE raw_notifications SET digest_excluded = 1 WHERE id IN (:ids) AND batch_id IS NULL")
    suspend fun excludeFromDigest(ids: List<Long>)

    @Query("UPDATE raw_notifications SET batch_id = :reportId WHERE id IN (:ids) AND batch_id IS NULL AND digest_excluded = 0")
    suspend fun assignBatch(ids: List<Long>, reportId: Long): Int
}

@Dao
interface DigestReportDao {
    @Insert
    suspend fun insert(report: DigestReport): Long

    @Query("SELECT * FROM digest_reports ORDER BY created_at DESC, id DESC")
    fun observeAll(): Flow<List<DigestReport>>

    @Query("SELECT * FROM digest_reports ORDER BY id DESC LIMIT 1")
    fun observeLatest(): Flow<DigestReport?>

    @Query("SELECT COALESCE(SUM(prompt_tokens), 0) AS prompt, COALESCE(SUM(completion_tokens), 0) AS completion FROM digest_reports")
    fun observeTokenUsage(): Flow<DigestTokenUsage>

    @Query("SELECT COALESCE(SUM(noise_filtered_count), 0) FROM digest_reports")
    suspend fun reportedNoise(): Long

    @Query("SELECT EXISTS(SELECT 1 FROM digest_reports WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("DELETE FROM digest_reports")
    suspend fun deleteAll()
}

@Dao
interface DdlItemDao {
    @Insert
    suspend fun insert(item: DdlItem): Long

    @Insert
    suspend fun insertAll(items: List<DdlItem>)

    @Update
    suspend fun update(item: DdlItem)

    @Query("SELECT * FROM ddl_items WHERE report_id = :reportId ORDER BY id")
    fun observeForReport(reportId: Long): Flow<List<DdlItem>>

    @Query("SELECT * FROM ddl_items ORDER BY status != 'PENDING', due_time_millis IS NULL, due_time_millis, id DESC")
    fun observeAll(): Flow<List<DdlItem>>

    @Query("UPDATE ddl_items SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("UPDATE ddl_items SET is_added_to_calendar = 1 WHERE id = :id")
    suspend fun markAddedToCalendar(id: Long)

    @Query("DELETE FROM ddl_items")
    suspend fun deleteAll()
}

data class DigestTokenUsage(val prompt: Long = 0, val completion: Long = 0)

@Dao
interface VipRuleDao {
    @Insert
    suspend fun insert(rule: VipRule): Long

    @Update
    suspend fun update(rule: VipRule)

    @Query("SELECT * FROM vip_rules WHERE enabled = 1 ORDER BY id")
    fun observeEnabled(): Flow<List<VipRule>>

    @Query("SELECT * FROM vip_rules WHERE enabled = 1 ORDER BY id")
    suspend fun enabled(): List<VipRule>

    @Query("SELECT * FROM vip_rules ORDER BY rule_type, id DESC")
    fun observeAll(): Flow<List<VipRule>>

    @Query("SELECT EXISTS(SELECT 1 FROM vip_rules WHERE rule_type = :type AND pattern = :pattern)")
    suspend fun exists(type: String, pattern: String): Boolean

    @Query("DELETE FROM vip_rules WHERE id = :id")
    suspend fun delete(id: Long)
}
