package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "exams")
data class ExamEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: String, // "YYYY-MM-DD"
    val subjectName: String,
    val startTime: String, // "09:30"
    val endTime: String, // "12:30"
    val room: String, // e.g. "Exam Hall A"
    val examType: String, // "End-Sem", "Mid-Sem", "Practical", "Viva"
    val semesterId: Long = 1L
)
