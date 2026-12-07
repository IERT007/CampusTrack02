package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * HabitEntity — Recurring routine tracked in Caliper Focus (v2.2.0 / v2.2.1).
 * Supports specific days of week (ISO 1..7) OR 1-on/1-off alternate-day cycling via anchorDate,
 * plus optional Subject link and optional reminder time of day (minutes 0..1439).
 */
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val category: String = "GENERAL", // "STUDY", "COLLEGE", "ROOM", "HEALTH", "GENERAL"
    val daysOfWeekCsv: String = "1,2,3,4,5,6,7", // ISO 1=Mon .. 7=Sun
    val isAlternateDay: Boolean = false,
    val anchorDate: String, // "yyyy-MM-dd"
    val createdAt: Long = System.currentTimeMillis(),
    val isArchived: Boolean = false,
    val subjectId: Long? = null,
    val reminderTimeMinutes: Int? = null // 0..1439 or null when unset
)

/**
 * HabitLogEntity — Date-keyed completion record for a HabitEntity.
 * Unique index on (habitId, date) guarantees automatic daily midnight reset with zero cron jobs.
 */
@Entity(
    tableName = "habit_logs",
    indices = [Index(value = ["habitId", "date"], unique = true)]
)
data class HabitLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val habitId: Long,
    val date: String, // "yyyy-MM-dd"
    val status: String = "DONE", // "DONE", "BONUS_DONE"
    val completedAt: Long = System.currentTimeMillis()
)

/**
 * TimeLogEntity — Legacy v2.2.0 aggregated bucket table retained for non-destructive migration compatibility.
 */
@Entity(
    tableName = "time_logs",
    indices = [Index(value = ["date", "bucket"], unique = true)]
)
data class TimeLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val date: String, // "yyyy-MM-dd"
    val bucket: String, // "SELF_STUDY", "SKILLS", "ROOM", "TIMEPASS"
    val durationMinutes: Int = 0,
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * TimeBlockEntity — Chronological Hourly Time-Block Log entry (v2.2.1).
 * Tracks exact startMinute (0..1439) to endMinute (1..1440), activity title, and category bucket.
 */
@Entity(
    tableName = "time_blocks",
    indices = [Index(value = ["date"])]
)
data class TimeBlockEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val date: String, // "yyyy-MM-dd"
    val startMinute: Int, // 0..1439 (e.g. 840 = 2:00 PM)
    val endMinute: Int, // 1..1440 (> startMinute)
    val title: String,
    val bucket: String, // "SELF_STUDY", "SKILLS", "ROOM", "TIMEPASS"
    val createdAt: Long = System.currentTimeMillis()
)
