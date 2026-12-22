package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
  @Query("SELECT * FROM history_events ORDER BY timestampMillis DESC, id DESC LIMIT :limit")
  fun observeLatest(limit: Int = MAX_HISTORY_ENTRIES): Flow<List<HistoryEntity>>

  @Query("SELECT * FROM history_events ORDER BY timestampMillis DESC, id DESC LIMIT :limit")
  suspend fun getLatest(limit: Int = MAX_HISTORY_ENTRIES): List<HistoryEntity>

  @Query("SELECT COUNT(*) FROM history_events")
  suspend fun count(): Int

  @Insert
  suspend fun insert(entry: HistoryEntity): Long

  @Query(
    """
    DELETE FROM history_events
    WHERE id NOT IN (
      SELECT id FROM history_events
      ORDER BY timestampMillis DESC, id DESC
      LIMIT :limit
    )
    """
  )
  suspend fun pruneOldest(limit: Int = MAX_HISTORY_ENTRIES)

  @Transaction
  suspend fun insertAndPrune(entry: HistoryEntity, limit: Int = MAX_HISTORY_ENTRIES) {
    insert(entry)
    pruneOldest(limit)
  }

  @Query("DELETE FROM history_events")
  suspend fun clearAll()

  companion object {
    const val MAX_HISTORY_ENTRIES = 500
  }
}
