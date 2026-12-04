package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.model.AlertEventEntity
import com.example.core.model.CallLogEntity
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.ContactEntity

@Database(
    entities = [
        ContactEntity::class,
        AlertEventEntity::class,
        ChatGroupEntity::class,
        ChatMessageEntity::class,
        CallLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun alertEventDao(): AlertEventDao
    abstract fun chatDao(): ChatDao
    abstract fun callLogDao(): CallLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hearthlink_lan.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
