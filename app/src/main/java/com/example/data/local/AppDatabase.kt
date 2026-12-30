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
        TimeCategoryEntity::class,
        JarvisMemoryEntity::class
    ],
    version = 13,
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
    abstract fun timeCategoryDao(): TimeCategoryDao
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

        private fun seedDefaultTimeCategoriesSql(db: SupportSQLiteDatabase) {
            val defaults = listOf(
                arrayOf("Self-Study", "PRODUCTIVE", "#22C55E", 1, 0, 0),
                arrayOf("Skills", "PRODUCTIVE", "#F59E0B", 1, 0, 1),
                arrayOf("Workout", "PRODUCTIVE", "#14B8A6", 1, 0, 2),
                arrayOf("Cooking", "ESSENTIAL", "#F97316", 1, 0, 3),
                arrayOf("Meals / Lunch", "ESSENTIAL", "#EAB308", 1, 0, 4),
                arrayOf("Commute", "ESSENTIAL", "#3B82F6", 1, 0, 5),
                arrayOf("Room", "ESSENTIAL", "#64748B", 1, 0, 6),
                arrayOf("Market / Outing", "ESSENTIAL", "#06B6D4", 1, 0, 7),
                arrayOf("Friends / Family", "ESSENTIAL", "#EC4899", 1, 0, 8),
                arrayOf("Night Sleep", "SLEEP", "#6366F1", 1, 0, 9),
                arrayOf("Afternoon Nap", "SLEEP", "#8B5CF6", 1, 0, 10),
                arrayOf("YouTube / Media", "RECHARGE", "#0EA5E9", 1, 0, 11),
                arrayOf("Walk / Relax", "RECHARGE", "#10B981", 1, 0, 12),
                arrayOf("Entertainment", "RECHARGE", "#38BDF8", 1, 0, 13),
                arrayOf("Timepass", "LEAK", "#EF4444", 1, 0, 14)
            )
            for (row in defaults) {
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `time_categories`
                    (`name`, `impactType`, `colorHex`, `isDefault`, `isHidden`, `sortOrder`)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    row
                )
            }
        }

        /**
         * Explicit non-destructive migration from v12 -> v13 (Caliper v2.4.2 "24-Hour Life Audit"):
         * - Creates `time_categories` table with unique index on `name` and seeds 12 default categories.
         * - Extends `time_blocks` with `categoryName`, `impactType`, `isOvernight`, `durationMinutes`, and `note`,
         *   cleanly backfilling all prior rows from their legacy `bucket` and start/end minutes.
         */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `time_categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `impactType` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `isHidden` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_time_categories_name`
                    ON `time_categories` (`name`)
                """.trimIndent())
                seedDefaultTimeCategoriesSql(db)

                db.execSQL("ALTER TABLE `time_blocks` ADD COLUMN `categoryName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `time_blocks` ADD COLUMN `impactType` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `time_blocks` ADD COLUMN `isOvernight` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `time_blocks` ADD COLUMN `durationMinutes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `time_blocks` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''")

                db.execSQL("""
                    UPDATE `time_blocks`
                    SET
                        `categoryName` = CASE `bucket`
                            WHEN 'SELF_STUDY' THEN 'Self-Study'
                            WHEN 'SKILLS' THEN 'Skills'
                            WHEN 'ROOM' THEN 'Room'
                            WHEN 'TIMEPASS' THEN 'Timepass'
                            ELSE 'Self-Study'
                        END,
                        `impactType` = CASE `bucket`
                            WHEN 'SELF_STUDY' THEN 'PRODUCTIVE'
                            WHEN 'SKILLS' THEN 'PRODUCTIVE'
                            WHEN 'ROOM' THEN 'ESSENTIAL'
                            WHEN 'TIMEPASS' THEN 'LEAK'
                            ELSE 'PRODUCTIVE'
                        END,
                        `durationMinutes` = CASE
                            WHEN `endMinute` > `startMinute` THEN (`endMinute` - `startMinute`)
                            ELSE 0
                        END
                    WHERE `categoryName` = ''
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
                seedDefaultTimeCategoriesSql(db)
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
                        MIGRATION_11_12,
                        MIGRATION_12_13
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
