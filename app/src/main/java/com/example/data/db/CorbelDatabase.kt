package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProjectEntity::class,
        ProviderConfigEntity::class,
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        HistoryEntryEntity::class,
        GitFileSnapshotEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CorbelDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun providerConfigDao(): ProviderConfigDao
    abstract fun chatDao(): ChatDao
    abstract fun historyDao(): HistoryDao
    abstract fun gitSnapshotDao(): GitSnapshotDao

    companion object {
        @Volatile
        private var instance: CorbelDatabase? = null

        fun getInstance(context: Context): CorbelDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CorbelDatabase::class.java,
                    "corbel.db"
                ).build().also { instance = it }
            }
        }
    }
}
