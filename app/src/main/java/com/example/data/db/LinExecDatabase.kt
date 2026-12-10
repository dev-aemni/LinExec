package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [SoftwareProfileEntity::class, ExecutionHistoryEntity::class, WineSettingsEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class LinExecDatabase : RoomDatabase() {
  abstract fun linExecDao(): LinExecDao

  companion object {
    @Volatile
    private var INSTANCE: LinExecDatabase? = null

    fun getInstance(context: Context): LinExecDatabase {
      return INSTANCE
        ?: synchronized(this) {
          INSTANCE
            ?: Room.databaseBuilder(
                context.applicationContext,
                LinExecDatabase::class.java,
                "linexec_runtime.db",
              )
              .build()
              .also { INSTANCE = it }
        }
    }
  }
}
