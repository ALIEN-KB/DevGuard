package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "history_events",
  indices = [Index(value = ["timestampMillis"])],
)
data class HistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val timestampMillis: Long,
  val eventType: String,
  val eventName: String,
  val target: String,
  val action: String,
  val previousState: String? = null,
  val newState: String? = null,
  val result: String,
  val details: String? = null,
)
