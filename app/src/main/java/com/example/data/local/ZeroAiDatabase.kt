package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ChatEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ZeroAiDatabase : RoomDatabase() {
    abstract fun zeroAiDao(): ZeroAiDao

    companion object {
        @Volatile
        private var INSTANCE: ZeroAiDatabase? = null

        fun getInstance(context: Context): ZeroAiDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ZeroAiDatabase::class.java,
                    "zero_ai_database"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
