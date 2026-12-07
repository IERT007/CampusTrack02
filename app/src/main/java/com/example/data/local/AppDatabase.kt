package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.*
import com.example.data.local.entity.*

@Database(
    entities = [
        SemesterEntity::class,
        SubjectEntity::class,
        TimetableSlotEntity::class,
        AttendanceLogEntity::class,
        AssessmentEntity::class,
        DailyDayStatusEntity::class,
        MedicalLeaveEntity::class,
        HolidayRangeEntity::class,
        AcademicTaskEntity::class,
        QuickNoteEntity::class,
        TestRecordEntity::class,
        CustomActivityEntity::class,
        ExtraSlotEntity::class,
        RescheduleOverrideEntity::class,
        TodoTaskEntity::class,
        ExamEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
        TimeLogEntity::class,
        TimeBlockEntity::class,
        JarvisMemoryEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun semesterDao(): SemesterDao
    abstract fun subjectDao(): SubjectDao
    abstract fun timetableSlotDao(): TimetableSlotDao
    abstract fun attendanceLogDao(): AttendanceLogDao
    abstract fun assessmentDao(): AssessmentDao
    abstract fun dailyDayStatusDao(): DailyDayStatusDao
    abstract fun medicalLeaveDao(): MedicalLeaveDao
    abstract fun holidayRangeDao(): HolidayRangeDao
    fun holidayDao(): HolidayRangeDao = holidayRangeDao()
    abstract fun academicTaskDao(): AcademicTaskDao
    abstract fun quickNoteDao(): QuickNoteDao
    abstract fun testRecordDao(): TestRecordDao
    abstract fun customActivityDao(): CustomActivityDao
    abstract fun extraSlotDao(): ExtraSlotDao
    abstract fun rescheduleOverrideDao(): RescheduleOverrideDao
    abstract fun todoDao(): TodoDao
    abstract fun examDao(): ExamDao
    abstract fun habitDao(): HabitDao
    abstract fun habitLogDao(): HabitLogDao
    abstract fun timeLogDao(): TimeLogDao
    abstract fun timeBlockDao(): TimeBlockDao
    abstract fun jarvisMemoryDao(): JarvisMemoryDao
    fun scheduleDao(): ScheduleDao = extraSlotDao()

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `extra_slots` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT NOT NULL,
                        `roomNo` TEXT NOT NULL,
                        `tag` TEXT NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `reschedule_overrides` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `slotId` INTEGER NOT NULL,
                        `date` TEXT NOT NULL,
                        `newStartTime` TEXT NOT NULL,
                        `newEndTime` TEXT NOT NULL,
                        `newRoomNo` TEXT
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `todo_tasks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subjectId` INTEGER,
                        `dueDateTimeMillis` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        /**
         * Explicit non-destructive migration from v7 -> v8:
         * - Creates `semesters` table and seeds default Semester 3 profile (id = 1)
         * - Adds `semesterId INTEGER NOT NULL DEFAULT 1` to all 7 semester-scoped tables
         *   so 100% of existing 3rd Semester attendance data is preserved intact.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `semesters` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT OR IGNORE INTO `semesters` (`id`, `name`, `startDate`, `endDate`, `isActive`, `isArchived`)
                    VALUES (1, 'Semester 3 • Tool Engg', '2026-09-19', '2026-12-15', 1, 0)
                """.trimIndent())

                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `timetable_slots` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `attendance_logs` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `extra_slots` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `reschedule_overrides` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `assessments` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `todo_tasks` ADD COLUMN `semesterId` INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * Explicit non-destructive migration from v8 -> v9:
         * - Adds effective-date bounds (`effectiveFromDate`, `effectiveUntilDate`) to `timetable_slots`
         *   for non-retroactive "This Day Onward" substitutions.
         * - Creates `exams` table for Semester Exam Mode.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `timetable_slots` ADD COLUMN `effectiveFromDate` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `timetable_slots` ADD COLUMN `effectiveUntilDate` TEXT DEFAULT NULL")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exams` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `subjectName` TEXT NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT NOT NULL,
                        `room` TEXT NOT NULL,
                        `examType` TEXT NOT NULL,
                        `semesterId` INTEGER NOT NULL DEFAULT 1
                    )
                """.trimIndent())
            }
        }

        /**
         * Explicit non-destructive migration from v9 -> v10:
         * - Creates `habits`, `habit_logs` (unique on habitId+date), and `time_logs` (unique on date+bucket)
         * - Adds `category`, `scheduledDate`, and `completedAt` to `todo_tasks` for Focus To-Do history.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `habits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `daysOfWeekCsv` TEXT NOT NULL,
                        `isAlternateDay` INTEGER NOT NULL,
                        `anchorDate` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `habit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `habitId` INTEGER NOT NULL,
                        `date` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `completedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_habit_logs_habitId_date`
                    ON `habit_logs` (`habitId`, `date`)
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `time_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `bucket` TEXT NOT NULL,
                        `durationMinutes` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_time_logs_date_bucket`
                    ON `time_logs` (`date`, `bucket`)
                """.trimIndent())

                db.execSQL("ALTER TABLE `todo_tasks` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE `todo_tasks` ADD COLUMN `scheduledDate` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `todo_tasks` ADD COLUMN `completedAt` INTEGER DEFAULT NULL")
            }
        }

        /**
         * Explicit non-destructive migration from v10 -> v11 (Caliper v2.2.1):
         * - Creates `time_blocks` table for chronological hourly time-block logging
         * - Adds optional `subjectId` and `reminderTimeMinutes` to `habits`
         * - Adds `hasExplicitTime` flag to `todo_tasks`
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `time_blocks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `date` TEXT NOT NULL,
                        `startMinute` INTEGER NOT NULL,
                        `endMinute` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `bucket` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS `index_time_blocks_date`
                    ON `time_blocks` (`date`)
                """.trimIndent())

                db.execSQL("ALTER TABLE `habits` ADD COLUMN `subjectId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `reminderTimeMinutes` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `todo_tasks` ADD COLUMN `hasExplicitTime` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Explicit non-destructive migration from v11 -> v12 (Caliper v2.4.0 "Project Jarvis"):
         * - Creates `jarvis_memories` table for persistent AI preference/goal/routine/academic learning.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `jarvis_memories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `category` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val seedDefaultSemesterCallback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                db.execSQL("""
                    INSERT OR IGNORE INTO `semesters` (`id`, `name`, `startDate`, `endDate`, `isActive`, `isArchived`)
                    VALUES (1, 'Semester 3 • Tool Engg', '2026-09-19', '2026-12-15', 1, 0)
                """.trimIndent())
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "campustrack_iert.db"
                )
                    .addMigrations(
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12
                    )
                    .addCallback(seedDefaultSemesterCallback)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun getInstance(context: Context): AppDatabase = getDatabase(context)
    }
}
