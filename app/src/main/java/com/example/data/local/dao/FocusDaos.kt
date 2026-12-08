package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimeCategoryEntity
import com.example.data.local.entity.TimeLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY isArchived ASC, createdAt ASC")
    fun getAllHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY createdAt ASC")
    suspend fun getAllHabitsDirect(): List<HabitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabits(habits: List<HabitEntity>)

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Query("UPDATE habits SET anchorDate = :newAnchorDate WHERE id = :habitId")
    suspend fun updateAnchorDate(habitId: Long, newAnchorDate: String)

    @Query("UPDATE habits SET isArchived = :archived WHERE id = :habitId")
    suspend fun setArchived(habitId: Long, archived: Boolean)

    @Query("DELETE FROM habits WHERE id = :habitId")
    suspend fun deleteHabitById(habitId: Long)

    @Query("DELETE FROM habits")
    suspend fun deleteAllHabits()
}

@Dao
interface HabitLogDao {
    @Query("SELECT * FROM habit_logs ORDER BY date DESC")
    fun getAllHabitLogs(): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs ORDER BY date DESC")
    suspend fun getAllHabitLogsDirect(): List<HabitLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabitLog(log: HabitLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabitLogs(logs: List<HabitLogEntity>)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND date = :date")
    suspend fun deleteHabitLog(habitId: Long, date: String)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId")
    suspend fun deleteLogsForHabit(habitId: Long)

    @Query("DELETE FROM habit_logs")
    suspend fun deleteAllHabitLogs()
}

@Dao
interface TimeLogDao {
    @Query("SELECT * FROM time_logs ORDER BY date DESC, bucket ASC")
    fun getAllTimeLogs(): Flow<List<TimeLogEntity>>

    @Query("SELECT * FROM time_logs ORDER BY date DESC, bucket ASC")
    suspend fun getAllTimeLogsDirect(): List<TimeLogEntity>

    @Query("SELECT * FROM time_logs WHERE date = :date AND bucket = :bucket LIMIT 1")
    suspend fun getTimeLog(date: String, bucket: String): TimeLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTimeLog(log: TimeLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimeLogs(logs: List<TimeLogEntity>)

    @Query("DELETE FROM time_logs WHERE date = :date AND bucket = :bucket")
    suspend fun deleteTimeLog(date: String, bucket: String)

    @Query("DELETE FROM time_logs")
    suspend fun deleteAllTimeLogs()
}

@Dao
interface TimeBlockDao {
    @Query("SELECT * FROM time_blocks ORDER BY date DESC, startMinute ASC, createdAt ASC")
    fun getAllTimeBlocks(): Flow<List<TimeBlockEntity>>

    @Query("SELECT * FROM time_blocks ORDER BY date DESC, startMinute ASC, createdAt ASC")
    suspend fun getAllTimeBlocksDirect(): List<TimeBlockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimeBlock(block: TimeBlockEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimeBlocks(blocks: List<TimeBlockEntity>)

    @Update
    suspend fun updateTimeBlock(block: TimeBlockEntity)

    @Query("DELETE FROM time_blocks WHERE id = :blockId")
    suspend fun deleteTimeBlockById(blockId: Long)

    @Query("DELETE FROM time_blocks")
    suspend fun deleteAllTimeBlocks()
}

@Dao
interface TimeCategoryDao {
    @Query("SELECT * FROM time_categories ORDER BY sortOrder ASC, id ASC")
    fun getAllCategories(): Flow<List<TimeCategoryEntity>>

    @Query("SELECT * FROM time_categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllCategoriesDirect(): List<TimeCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: TimeCategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategoriesIgnore(categories: List<TimeCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<TimeCategoryEntity>)

    @Update
    suspend fun updateCategory(category: TimeCategoryEntity)

    @Query("UPDATE time_categories SET isHidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    @Query("DELETE FROM time_categories WHERE id = :id")
    suspend fun deleteCategoryById(id: Long)

    @Query("DELETE FROM time_categories")
    suspend fun deleteAllCategories()
}
