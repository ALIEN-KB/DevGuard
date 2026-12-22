package com.example.data.repository

import com.example.data.db.HistoryDao
import com.example.data.db.HistoryEntity
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import kotlinx.coroutines.flow.Flow

interface HistoryLogger {
  fun observeHistory(): Flow<List<HistoryEntity>>
  suspend fun record(
    eventType: HistoryEventType,
    target: String,
    action: String,
    previousState: String? = null,
    newState: String? = null,
    result: HistoryResult,
    details: String? = null,
    timestampMillis: Long = System.currentTimeMillis(),
  )
  suspend fun clearAll()
  suspend fun count(): Int
}

class HistoryRepository(private val historyDao: HistoryDao) : HistoryLogger {
  override fun observeHistory(): Flow<List<HistoryEntity>> =
    historyDao.observeLatest(HistoryDao.MAX_HISTORY_ENTRIES)

  override suspend fun record(
    eventType: HistoryEventType,
    target: String,
    action: String,
    previousState: String?,
    newState: String?,
    result: HistoryResult,
    details: String?,
    timestampMillis: Long,
  ) {
    val entity = HistoryEntity(
      timestampMillis = timestampMillis,
      eventType = eventType.name,
      eventName = eventType.displayName,
      target = target,
      action = action,
      previousState = previousState,
      newState = newState,
      result = result.name,
      details = details,
    )
    historyDao.insertAndPrune(entity, HistoryDao.MAX_HISTORY_ENTRIES)
  }

  override suspend fun clearAll() {
    historyDao.clearAll()
  }

  override suspend fun count(): Int = historyDao.count()
}
