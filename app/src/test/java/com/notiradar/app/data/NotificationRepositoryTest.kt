package com.notiradar.app.data

import androidx.room.Room
import com.notiradar.app.domain.CapturedNotification
import com.notiradar.app.domain.NotificationSource
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class NotificationRepositoryTest {
    @Test
    fun deduplicatesBatchesAndRepeatedPostsAfterDatabaseReopen() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "radar-test-${UUID.randomUUID()}.db"
        val message = CapturedNotification(NotificationSource.WECHAT, "课程群", "老师", "@所有人 作业", 121_000L)
        val repeat = message.copy(content = "@所有人  作业", timestamp = 123_000L)
        val later = message.copy(timestamp = 181_000L)

        try {
            withRepository(databaseName) { repository ->
                repository.save(listOf(message, repeat))
                repository.save(listOf(repeat))
                assertEquals(1, repository.latest.first().size)
            }
            withRepository(databaseName) { repository ->
                repository.save(listOf(repeat, later))
                val rows = repository.latest.first()
                assertEquals(listOf(later.timestamp, message.timestamp), rows.map(RawNotification::timestamp))
                assertTrue(rows.all(RawNotification::isAtMe))
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    private suspend fun withRepository(
        databaseName: String,
        block: suspend (NotificationRepository) -> Unit,
    ) {
        val context = RuntimeEnvironment.getApplication()
        val database = Room.databaseBuilder(context, RadarDatabase::class.java, databaseName).build()
        try {
            block(NotificationRepository(database.rawNotificationDao()))
        } finally {
            database.close()
        }
    }
}
