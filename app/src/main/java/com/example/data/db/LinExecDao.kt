package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LinExecDao {
  @Query("SELECT * FROM software_profiles ORDER BY isBuiltIn DESC, addedAt DESC")
  fun observeProfiles(): Flow<List<SoftwareProfileEntity>>

  @Query("SELECT name FROM software_profiles")
  suspend fun getProfileNames(): List<String>

  @Query("SELECT COUNT(*) FROM software_profiles")
  suspend fun countProfiles(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertProfile(profile: SoftwareProfileEntity): Long

  @Update
  suspend fun updateProfile(profile: SoftwareProfileEntity)

  @Query("DELETE FROM software_profiles WHERE id = :id")
  suspend fun deleteProfileById(id: Long)

  @Query("SELECT * FROM execution_history ORDER BY timestamp DESC LIMIT 40")
  fun observeHistory(): Flow<List<ExecutionHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(entry: ExecutionHistoryEntity)

  @Query("DELETE FROM execution_history")
  suspend fun clearHistory()

  @Query("SELECT * FROM wine_settings WHERE id = 1")
  fun observeWineSettings(): Flow<WineSettingsEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWineSettings(settings: WineSettingsEntity)
}
