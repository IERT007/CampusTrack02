package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.JarvisMemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface JarvisMemoryDao {
    @Query("SELECT * FROM jarvis_memories ORDER BY updatedAt DESC, id DESC")
    fun getAllMemories(): Flow<List<JarvisMemoryEntity>>

    @Query("SELECT * FROM jarvis_memories ORDER BY updatedAt DESC, id DESC")
    suspend fun getAllMemoriesDirect(): List<JarvisMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: JarvisMemoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemories(memories: List<JarvisMemoryEntity>)

    @Update
    suspend fun updateMemory(memory: JarvisMemoryEntity)

    @Query("DELETE FROM jarvis_memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM jarvis_memories")
    suspend fun deleteAllMemories()
}
