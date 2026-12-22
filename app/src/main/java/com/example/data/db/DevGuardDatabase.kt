package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [HistoryEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class DevGuardDatabase : RoomDatabase() {
  abstract fun historyDao(): HistoryDao

  companion object {
    @Volatile
    private var instance: DevGuardDatabase? = null

    fun getInstance(context: Context): DevGuardDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          DevGuardDatabase::class.java,
          "devguard_local.db",
        ).build().also { instance = it }
      }
    }
  }
}
