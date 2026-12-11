package com.notiradar.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class RadarDatabaseMigrationTest {
    @Test
    fun migratesVersionOneAndPreservesPendingRows() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "stage1-test-${UUID.randomUUID()}.db"
        val schemaJson = requireNotNull(javaClass.getResource("/com.notiradar.app.data.RadarDatabase/1.json")).readText()
        val schema = Json.parseToJsonElement(schemaJson).jsonObject.getValue("database").jsonObject
        try {
            val callback = object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (value in schema.getValue("entities").jsonArray) {
                        val entity = value.jsonObject
                        val table = entity.getValue("tableName").jsonPrimitive.content
                        db.execSQL(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                        for (index in entity["indices"]?.jsonArray.orEmpty()) {
                            db.execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                        }
                    }
                    schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                    db.execSQL(
                        """
                        INSERT INTO raw_notifications
                        (source_app, conversation_title, sender_name, content, is_at_me, is_vip, content_hash, timestamp)
                        VALUES ('wechat', '课程群', '老师', '本周五交报告', 0, 0, 'stage1-hash', 1000)
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build(),
            )
            try {
                assertEquals(1, helper.writableDatabase.version)
            } finally {
                helper.close()
            }
            val database = Room.databaseBuilder(context, RadarDatabase::class.java, name)
                .addMigrations(RadarDatabase.MIGRATION_1_2)
                .build()
            try {
                val row = database.rawNotificationDao().pending(10).single()
                assertEquals("本周五交报告", row.content)
                assertEquals("stage1-hash", row.contentHash)
                assertFalse(row.digestExcluded)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }
}
