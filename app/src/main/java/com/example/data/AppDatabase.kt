package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BoardEntity::class, BoardItemEntity::class, BoardLinkEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE board_links ADD COLUMN fromAnchorX REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE board_links ADD COLUMN fromAnchorY REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE board_links ADD COLUMN toAnchorX REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE board_links ADD COLUMN toAnchorY REAL NOT NULL DEFAULT -1.0")
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE boards ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "glass_whiteboard.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
