package com.notiradar.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [RawNotification::class, DigestReport::class, DdlItem::class, VipRule::class],
    version = 2,
    exportSchema = true,
)
abstract class RadarDatabase : RoomDatabase() {
    abstract fun rawNotificationDao(): RawNotificationDao
    abstract fun digestReportDao(): DigestReportDao
    abstract fun ddlItemDao(): DdlItemDao
    abstract fun vipRuleDao(): VipRuleDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE raw_notifications ADD COLUMN digest_excluded INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
