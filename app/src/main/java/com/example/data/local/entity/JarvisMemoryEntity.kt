package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persistent long-term memory records learned or saved by Project Jarvis.
 * Category values: "PREFERENCE", "GOAL", "ROUTINE", "ACADEMIC"
 */
@Entity(tableName = "jarvis_memories")
data class JarvisMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String = "PREFERENCE",
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
