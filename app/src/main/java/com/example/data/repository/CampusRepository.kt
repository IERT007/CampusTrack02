package com.example.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.cloud.CloudSyncWorker
import com.example.cloud.SupabaseSyncManager
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.sample.IertDefaultData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class CampusRepository(
    private val context: Context? = null,
    private val db: AppDatabase
) {

    constructor(db: AppDatabase) : this(null, db)

    companion object {
        private const val TAG = "CampusRepository"
        private val VALID_IMPACT_TYPES = setOf(
            "PRODUCTIVE",
            "ESSENTIAL",
            "RECHARGE",
            "SLEEP",
            "LEAK"
        )
    }

    val allSemesters: Flow<List<SemesterEntity>> = db.semesterDao().getAllSemesters()
    val activeSemester: Flow<SemesterEntity?> = db.semesterDao().getActiveSemester()
    val allSubjects: Flow<List<SubjectEntity>> = db.subjectDao().getAllSubjects()
    val allSlots: Flow<List<TimetableSlotEntity>> = db.timetableSlotDao().getAllSlots()
    val allLogs: Flow<List<AttendanceLogEntity>> = db.attendanceLogDao().getAllLogs()
    val allAssessments: Flow<List<AssessmentEntity>> = db.assessmentDao().getAllAssessments()
    val allDayStatuses: Flow<List<DailyDayStatusEntity>> = db.dailyDayStatusDao().getAllDayStatuses()
    val allMedicalLeaves: Flow<List<MedicalLeaveEntity>> = db.medicalLeaveDao().getAllMedicalLeaves()
    val allHolidayRanges: Flow<List<HolidayRangeEntity>> = db.holidayRangeDao().getAllHolidayRanges()
    val allTasks: Flow<List<AcademicTaskEntity>> = db.academicTaskDao().getAllTasks()
    val allNotes: Flow<List<QuickNoteEntity>> = db.quickNoteDao().getAllNotes()
    val allTestRecords: Flow<List<TestRecordEntity>> = db.testRecordDao().getAllTestRecords()
    val allExtraSlots: Flow<List<ExtraSlotEntity>> = db.extraSlotDao().getAllExtraSlots()
    val allOverrides: Flow<List<RescheduleOverrideEntity>> = db.rescheduleOverrideDao().getAllOverrides()
    val allTodoTasks: Flow<List<TodoTaskEntity>> = db.todoDao().getAllTodoTasks()
    val allExams: Flow<List<ExamEntity>> = db.examDao().getAllExams()
    val allHabits: Flow<List<HabitEntity>> = db.habitDao().getAllHabits()
    val allHabitLogs: Flow<List<HabitLogEntity>> = db.habitLogDao().getAllHabitLogs()
    val allTimeLogs: Flow<List<TimeLogEntity>> = db.timeLogDao().getAllTimeLogs()
    val allTimeBlocks: Flow<List<TimeBlockEntity>> = db.timeBlockDao().getAllTimeBlocks()
    val allTimeCategories: Flow<List<TimeCategoryEntity>> = db.timeCategoryDao().getAllCategories()
    val allJarvisMemories: Flow<List<JarvisMemoryEntity>> = db.jarvisMemoryDao().getAllMemories()

    // --- Multi-Semester Profile Operations ---
    private suspend fun ensureDefaultSemesterExistsInternal() {
        val existing = db.semesterDao().getAllSemestersDirect()
        if (existing.isEmpty()) {
            db.semesterDao().insertSemester(
                SemesterEntity(
                    id = 1L,
                    name = "Semester 3 • Tool Engg",
                    startDate = "2026-09-19",
                    endDate = "2026-12-15",
                    isActive = true,
                    isArchived = false
                )
            )
        } else if (existing.none { it.isActive }) {
            db.semesterDao().switchActiveSemester(existing.first().id)
        }
    }

    suspend fun ensureDefaultSemesterExists() = withContext(Dispatchers.IO) {
        ensureDefaultSemesterExistsInternal()
    }

    suspend fun createSemester(
        name: String,
        startDate: String,
        endDate: String,
        activate: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        val newId = db.semesterDao().insertSemester(
            SemesterEntity(
                name = name.trim(),
                startDate = startDate,
                endDate = endDate,
                isActive = false,
                isArchived = false
            )
        )
        if (activate) {
            db.semesterDao().switchActiveSemester(newId)
        }
        triggerSilentAutoBackup()
        newId
    }

    suspend fun switchActiveSemester(semesterId: Long) = withContext(Dispatchers.IO) {
        db.semesterDao().switchActiveSemester(semesterId)
        triggerSilentAutoBackup()
    }

    suspend fun setSemesterArchived(semesterId: Long, isArchived: Boolean) = withContext(Dispatchers.IO) {
        db.semesterDao().setSemesterArchived(semesterId, isArchived)
        triggerSilentAutoBackup()
    }

    suspend fun updateSemesterDates(semesterId: Long, startDate: String, endDate: String) = withContext(Dispatchers.IO) {
        db.semesterDao().updateSemesterDates(semesterId, startDate, endDate)
        triggerSilentAutoBackup()
    }

    fun getExtraSlotsForDate(date: String): Flow<List<ExtraSlotEntity>> = db.extraSlotDao().getExtraSlotsForDate(date)
    fun getOverridesForDate(date: String): Flow<List<RescheduleOverrideEntity>> = db.rescheduleOverrideDao().getOverridesForDate(date)

    fun getActivitiesForDate(date: String): Flow<List<CustomActivityEntity>> {
        return db.customActivityDao().getActivitiesForDate(date)
    }

    fun searchSubjects(query: String): Flow<List<SubjectEntity>> {
        return db.subjectDao().searchSubjects("%$query%")
    }

    fun getLogsForDate(date: String): Flow<List<AttendanceLogEntity>> {
        return db.attendanceLogDao().getLogsForDate(date)
    }

    fun getDayStatus(date: String): Flow<DailyDayStatusEntity?> {
        return db.dailyDayStatusDao().getDayStatus(date)
    }

    suspend fun setSlotAttendance(
        date: String,
        slotId: Long?,
        subjectId: Long,
        status: String,
        isProxy: Boolean = false,
        isExtraClass: Boolean = false,
        notes: String? = null,
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        if (slotId != null) {
            db.attendanceLogDao().deleteLogForSlot(date, slotId)
        }
        val entity = AttendanceLogEntity(
            date = date,
            slotId = slotId,
            subjectId = subjectId,
            status = status,
            isProxy = isProxy,
            isExtraClass = isExtraClass,
            notes = notes,
            timestamp = System.currentTimeMillis(),
            semesterId = semesterId
        )
        db.attendanceLogDao().insertLog(entity)
        triggerSilentAutoBackup()
    }

    suspend fun deleteSlotAttendance(date: String, slotId: Long) = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteLogForSlot(date, slotId)
        triggerSilentAutoBackup()
    }

    suspend fun deleteAttendanceLog(log: AttendanceLogEntity) = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteAttendanceLog(log)
        triggerSilentAutoBackup()
    }

    suspend fun deleteAttendanceLogById(logId: Long) = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteLogById(logId)
        triggerSilentAutoBackup()
    }

    suspend fun markWholeDayPresent(
        date: String,
        slots: List<TimetableSlotEntity>,
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        db.dailyDayStatusDao().insertOrUpdate(
            DailyDayStatusEntity(date = date, wentToCollege = true, leaveCategory = "none", notes = "Whole day marked present")
        )
        for (slot in slots) {
            db.attendanceLogDao().deleteLogForSlot(date, slot.id)
            db.attendanceLogDao().insertLog(
                AttendanceLogEntity(
                    date = date,
                    slotId = slot.id,
                    subjectId = slot.subjectId,
                    status = "attended",
                    isProxy = false,
                    isExtraClass = false,
                    notes = "Auto bulk mark",
                    timestamp = System.currentTimeMillis(),
                    semesterId = semesterId
                )
            )
        }
        triggerSilentAutoBackup()
    }

    suspend fun markMassBunkOrOff(
        date: String,
        slots: List<TimetableSlotEntity>,
        category: String, // "college_holiday", "mass_bunk", "strike"
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        val statusString = if (category == "mass_bunk") "bunked" else "college_off"
        db.dailyDayStatusDao().insertOrUpdate(
            DailyDayStatusEntity(
                date = date,
                wentToCollege = false,
                leaveCategory = category,
                notes = if (category == "mass_bunk") "Department Mass Bunk" else "Institutional Closure / Strike"
            )
        )
        for (slot in slots) {
            db.attendanceLogDao().deleteLogForSlot(date, slot.id)
            db.attendanceLogDao().insertLog(
                AttendanceLogEntity(
                    date = date,
                    slotId = slot.id,
                    subjectId = slot.subjectId,
                    status = statusString,
                    isProxy = false,
                    isExtraClass = false,
                    notes = category,
                    timestamp = System.currentTimeMillis(),
                    semesterId = semesterId
                )
            )
        }
        triggerSilentAutoBackup()
    }

    suspend fun logAdHocExtraClass(
        date: String,
        subjectId: Long,
        status: String,
        isProxy: Boolean,
        notes: String,
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        val entity = AttendanceLogEntity(
            date = date,
            slotId = null,
            subjectId = subjectId,
            status = status,
            isProxy = isProxy,
            isExtraClass = true,
            notes = notes,
            timestamp = System.currentTimeMillis(),
            semesterId = semesterId
        )
        db.attendanceLogDao().insertLog(entity)
        triggerSilentAutoBackup()
    }

    suspend fun reconcileSubject(
        subjectId: Long,
        officialAttended: Int,
        officialTotal: Int,
        currentAppAttended: Int,
        currentAppTotal: Int
    ) = withContext(Dispatchers.IO) {
        val attendedOffset = officialAttended - currentAppAttended
        val totalOffset = officialTotal - currentAppTotal
        db.subjectDao().updateOffsets(subjectId, attendedOffset, totalOffset)
        triggerSilentAutoBackup()
    }

    suspend fun addSubject(subject: SubjectEntity) = withContext(Dispatchers.IO) {
        db.subjectDao().insertSubject(subject)
        triggerSilentAutoBackup()
    }

    suspend fun updateSubject(subject: SubjectEntity) = withContext(Dispatchers.IO) {
        db.subjectDao().updateSubject(subject)
        triggerSilentAutoBackup()
    }

    suspend fun deleteSubject(subject: SubjectEntity) = withContext(Dispatchers.IO) {
        db.subjectDao().deleteSubject(subject)
        triggerSilentAutoBackup()
    }

    suspend fun deleteSubjectCascade(subject: SubjectEntity) = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteLogsForSubject(subject.id)
        db.timetableSlotDao().deleteSlotsForSubject(subject.id)
        db.testRecordDao().deleteTestRecordsForSubject(subject.id)
        db.subjectDao().deleteSubject(subject)
        triggerSilentAutoBackup()
    }

    suspend fun saveTestRecord(record: TestRecordEntity): Long = withContext(Dispatchers.IO) {
        val id = db.testRecordDao().insertTestRecord(record)
        triggerSilentAutoBackup()
        id
    }

    suspend fun deleteTestRecord(id: Long) = withContext(Dispatchers.IO) {
        db.testRecordDao().deleteTestRecordById(id)
        triggerSilentAutoBackup()
    }

    suspend fun updateTestRecordMarks(id: Long, marks: Double?) = withContext(Dispatchers.IO) {
        db.testRecordDao().updateMarksObtained(id, marks)
        triggerSilentAutoBackup()
    }

    suspend fun addExtraSlot(slot: ExtraSlotEntity): Long = withContext(Dispatchers.IO) {
        val id = db.extraSlotDao().insertExtraSlot(slot)
        triggerSilentAutoBackup()
        id
    }

    suspend fun deleteExtraSlot(id: Long) = withContext(Dispatchers.IO) {
        db.extraSlotDao().deleteExtraSlotById(id)
        triggerSilentAutoBackup()
    }

    /**
     * Clean 2-option Extra Class deletion:
     * - deleteAttendanceLog = true  -> removes ExtraSlotEntity AND its recorded AttendanceLogEntity
     * - deleteAttendanceLog = false -> removes ExtraSlotEntity ONLY, preserving the AttendanceLogEntity
     *   so it remains visible as an orphan extra log in both Home (Marked Periods) and Audit.
     */
    suspend fun deleteExtraSlotWithAttendanceOption(
        extraSlotId: Long,
        date: String,
        deleteAttendanceLog: Boolean
    ) = withContext(Dispatchers.IO) {
        val syntheticSlotId = -extraSlotId
        db.extraSlotDao().deleteExtraSlotById(extraSlotId)
        if (deleteAttendanceLog) {
            db.attendanceLogDao().deleteLogForSlot(date, syntheticSlotId)
            val dateLogs = db.attendanceLogDao().getLogsForDate(date).first()
            dateLogs.filter {
                it.slotId == syntheticSlotId ||
                    (it.isExtraClass && it.notes?.contains("extra_$syntheticSlotId") == true)
            }.forEach { log ->
                db.attendanceLogDao().deleteAttendanceLog(log)
            }
        }
        triggerSilentAutoBackup()
    }

    /**
     * Collects all AttendanceLogEntity rows for a given date where `isExtraClass == true`
     * that do NOT have a matching active ExtraSlotEntity (orphan logs from deleted slots
     * or legacy builds), ensuring Home (Today) and Audit always stay 100% synchronized.
     */
    fun findOrphanExtraLogsForDate(
        date: String,
        allLogs: List<AttendanceLogEntity>,
        dateExtraSlots: List<ExtraSlotEntity>,
        activeRegularSlotIds: Set<Long> = emptySet()
    ): List<AttendanceLogEntity> {
        val activeSyntheticIds = dateExtraSlots.map { -it.id }.toSet()
        return allLogs.filter { log ->
            if (log.date != date) return@filter false
            val isExtra = log.isExtraClass || (log.slotId != null && log.slotId < 0L)
            if (!isExtra) return@filter false

            val matchesActiveRegular = log.slotId != null && log.slotId > 0L && log.slotId in activeRegularSlotIds
            if (matchesActiveRegular) return@filter false

            val matchesActiveExtra = dateExtraSlots.any { extra ->
                val syntheticId = -extra.id
                log.slotId == syntheticId ||
                    (log.isExtraClass && log.subjectId == extra.subjectId && log.notes?.contains("extra_$syntheticId") == true)
            }
            val matchesSyntheticId = log.slotId != null && log.slotId in activeSyntheticIds

            !matchesActiveExtra && !matchesSyntheticId
        }.sortedByDescending { it.timestamp }
    }

    suspend fun saveRescheduleOverride(override: RescheduleOverrideEntity): Long = withContext(Dispatchers.IO) {
        val id = db.rescheduleOverrideDao().insertOverride(override)
        triggerSilentAutoBackup()
        id
    }

    suspend fun deleteRescheduleOverride(slotId: Long, date: String) = withContext(Dispatchers.IO) {
        db.rescheduleOverrideDao().deleteOverrideForSlot(slotId, date)
        triggerSilentAutoBackup()
    }

    suspend fun saveCustomActivity(activity: CustomActivityEntity): Long = withContext(Dispatchers.IO) {
        val id = db.customActivityDao().insertActivity(activity)
        triggerSilentAutoBackup()
        id
    }

    suspend fun deleteCustomActivity(id: Long) = withContext(Dispatchers.IO) {
        db.customActivityDao().deleteActivityById(id)
        triggerSilentAutoBackup()
    }

    suspend fun addAssessment(assessment: AssessmentEntity) = withContext(Dispatchers.IO) {
        db.assessmentDao().insertAssessment(assessment)
        triggerSilentAutoBackup()
    }

    suspend fun updateAssessment(assessment: AssessmentEntity) = withContext(Dispatchers.IO) {
        db.assessmentDao().updateAssessment(assessment)
        triggerSilentAutoBackup()
    }

    suspend fun deleteAssessment(id: Long) = withContext(Dispatchers.IO) {
        db.assessmentDao().deleteAssessmentById(id)
        triggerSilentAutoBackup()
    }

    suspend fun addMedicalLeave(leave: MedicalLeaveEntity) = withContext(Dispatchers.IO) {
        db.medicalLeaveDao().insertMedicalLeave(leave)
        triggerSilentAutoBackup()
    }

    suspend fun updateMedicalLeave(leave: MedicalLeaveEntity) = withContext(Dispatchers.IO) {
        db.medicalLeaveDao().updateMedicalLeave(leave)
        triggerSilentAutoBackup()
    }

    suspend fun deleteMedicalLeave(id: Long) = withContext(Dispatchers.IO) {
        db.medicalLeaveDao().deleteMedicalLeaveById(id)
        triggerSilentAutoBackup()
    }

    suspend fun addTimetableSlot(slot: TimetableSlotEntity) = withContext(Dispatchers.IO) {
        db.timetableSlotDao().insertSlot(slot)
        triggerSilentAutoBackup()
    }

    suspend fun updateTimetableSlot(slot: TimetableSlotEntity) = withContext(Dispatchers.IO) {
        db.timetableSlotDao().updateSlot(slot)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTimetableSlot(slot: TimetableSlotEntity) = withContext(Dispatchers.IO) {
        db.timetableSlotDao().deleteSlot(slot)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTimetableSlotById(id: Long) = withContext(Dispatchers.IO) {
        db.timetableSlotDao().deleteSlotById(id)
        triggerSilentAutoBackup()
    }

    suspend fun addHolidayRange(range: HolidayRangeEntity) = withContext(Dispatchers.IO) {
        db.holidayRangeDao().insertHolidayRange(range)
        triggerSilentAutoBackup()
    }

    suspend fun updateHolidayRange(range: HolidayRangeEntity) = withContext(Dispatchers.IO) {
        db.holidayRangeDao().updateHolidayRange(range)
        triggerSilentAutoBackup()
    }

    suspend fun deleteHolidayRange(id: Long) = withContext(Dispatchers.IO) {
        db.holidayRangeDao().deleteHolidayRangeById(id)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTimetableSlot(id: Long) = withContext(Dispatchers.IO) {
        db.timetableSlotDao().deleteSlotById(id)
        triggerSilentAutoBackup()
    }

    suspend fun addTask(task: AcademicTaskEntity) = withContext(Dispatchers.IO) {
        db.academicTaskDao().insertTask(task)
        triggerSilentAutoBackup()
    }

    suspend fun updateTask(task: AcademicTaskEntity) = withContext(Dispatchers.IO) {
        db.academicTaskDao().updateTask(task)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTask(id: Long) = withContext(Dispatchers.IO) {
        db.academicTaskDao().deleteTaskById(id)
        triggerSilentAutoBackup()
    }

    suspend fun toggleTaskCompleted(id: Long, completed: Boolean) = withContext(Dispatchers.IO) {
        db.academicTaskDao().updateTaskCompletion(id, completed)
        triggerSilentAutoBackup()
    }

    // --- Smart Auto-Prioritized To-Do CRUD ---
    suspend fun addTodoTask(task: TodoTaskEntity): Long = withContext(Dispatchers.IO) {
        val id = db.todoDao().insertTodoTask(task)
        triggerSilentAutoBackup()
        id
    }

    suspend fun updateTodoTask(task: TodoTaskEntity) = withContext(Dispatchers.IO) {
        db.todoDao().updateTodoTask(task)
        triggerSilentAutoBackup()
    }

    suspend fun toggleTodoTaskCompleted(id: Long, completed: Boolean) = withContext(Dispatchers.IO) {
        val completedAt = if (completed) System.currentTimeMillis() else null
        db.todoDao().updateTodoCompletion(id, completed, completedAt)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTodoTask(id: Long) = withContext(Dispatchers.IO) {
        db.todoDao().deleteTodoTaskById(id)
        triggerSilentAutoBackup()
    }

    // --- Focus Module: Habits, HabitLogs & 24-Hour TimeLog CRUD ---
    suspend fun addHabit(habit: HabitEntity): Long = withContext(Dispatchers.IO) {
        val id = db.habitDao().insertHabit(habit)
        triggerSilentAutoBackup()
        id
    }

    suspend fun updateHabit(habit: HabitEntity) = withContext(Dispatchers.IO) {
        db.habitDao().updateHabit(habit)
        triggerSilentAutoBackup()
    }

    suspend fun updateHabitAnchorDate(habitId: Long, newAnchorDate: String) = withContext(Dispatchers.IO) {
        db.habitDao().updateAnchorDate(habitId, newAnchorDate)
        triggerSilentAutoBackup()
    }

    suspend fun setHabitArchived(habitId: Long, archived: Boolean) = withContext(Dispatchers.IO) {
        db.habitDao().setArchived(habitId, archived)
        triggerSilentAutoBackup()
    }

    suspend fun deleteHabit(habitId: Long) = withContext(Dispatchers.IO) {
        db.habitLogDao().deleteLogsForHabit(habitId)
        db.habitDao().deleteHabitById(habitId)
        triggerSilentAutoBackup()
    }

    suspend fun setHabitCompletedForDate(
        habitId: Long,
        date: String,
        completed: Boolean,
        isBonus: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (completed) {
            db.habitLogDao().deleteHabitLog(habitId, date)
            db.habitLogDao().upsertHabitLog(
                HabitLogEntity(
                    habitId = habitId,
                    date = date,
                    status = if (isBonus) "BONUS_DONE" else "DONE",
                    completedAt = System.currentTimeMillis()
                )
            )
        } else {
            db.habitLogDao().deleteHabitLog(habitId, date)
        }
        triggerSilentAutoBackup()
    }

    suspend fun adjustTimeLogMinutes(
        date: String,
        bucket: String,
        deltaMinutes: Int,
        note: String? = null
    ) = withContext(Dispatchers.IO) {
        val existing = db.timeLogDao().getTimeLog(date, bucket)
        val currentMins = existing?.durationMinutes ?: 0
        val updatedMins = (currentMins + deltaMinutes).coerceIn(0, 24 * 60)
        if (updatedMins == 0) {
            db.timeLogDao().deleteTimeLog(date, bucket)
        } else {
            db.timeLogDao().upsertTimeLog(
                TimeLogEntity(
                    id = existing?.id ?: 0L,
                    date = date,
                    bucket = bucket,
                    durationMinutes = updatedMins,
                    note = note ?: existing?.note.orEmpty(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        triggerSilentAutoBackup()
    }

    suspend fun addTimeBlock(block: TimeBlockEntity): Long = withContext(Dispatchers.IO) {
        val id = db.timeBlockDao().insertTimeBlock(block)
        triggerSilentAutoBackup()
        id
    }

    suspend fun updateTimeBlock(block: TimeBlockEntity) = withContext(Dispatchers.IO) {
        db.timeBlockDao().updateTimeBlock(block)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTimeBlock(blockId: Long) = withContext(Dispatchers.IO) {
        db.timeBlockDao().deleteTimeBlockById(blockId)
        triggerSilentAutoBackup()
    }

    // --- 24-Hour Custom Time Categories CRUD (v2.4.2 / v2.4.3) ---
    private suspend fun ensureDefaultTimeCategoriesExistInternal() {
        val existing = db.timeCategoryDao().getAllCategoriesDirect()
        if (existing.isEmpty()) {
            db.timeCategoryDao().insertCategoriesIgnore(com.example.domain.FocusLogic.defaultTimeCategories())
        } else if (existing.none { it.impactType.equals(com.example.domain.TimeImpactType.RECHARGE.key, ignoreCase = true) }) {
            // Non-destructive upgrade seed for v2.4.3 Recharge / Leisure default tiles
            db.timeCategoryDao().insertCategoriesIgnore(com.example.domain.FocusLogic.defaultRechargeCategories())
        }
    }

    suspend fun ensureDefaultTimeCategoriesExist() = withContext(Dispatchers.IO) {
        ensureDefaultTimeCategoriesExistInternal()
    }

    suspend fun getAllTimeCategoriesDirect(): List<TimeCategoryEntity> = withContext(Dispatchers.IO) {
        ensureDefaultTimeCategoriesExist()
        db.timeCategoryDao().getAllCategoriesDirect()
    }

    suspend fun addTimeCategory(
        name: String,
        impactType: String,
        colorHex: String
    ): TimeCategoryEntity = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val existing = db.timeCategoryDao().getAllCategoriesDirect()
        val already = existing.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        if (already != null) {
            val updated = already.copy(
                impactType = impactType,
                colorHex = colorHex,
                isHidden = false
            )
            db.timeCategoryDao().updateCategory(updated)
            triggerSilentAutoBackup()
            return@withContext updated
        }
        val nextSort = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val entity = TimeCategoryEntity(
            name = cleanName,
            impactType = impactType,
            colorHex = colorHex,
            isDefault = false,
            isHidden = false,
            sortOrder = nextSort
        )
        val id = db.timeCategoryDao().insertCategory(entity)
        triggerSilentAutoBackup()
        entity.copy(id = id)
    }

    suspend fun updateTimeCategory(category: TimeCategoryEntity) = withContext(Dispatchers.IO) {
        db.timeCategoryDao().updateCategory(category)
        triggerSilentAutoBackup()
    }

    suspend fun setTimeCategoryHidden(categoryId: Long, hidden: Boolean) = withContext(Dispatchers.IO) {
        db.timeCategoryDao().setHidden(categoryId, hidden)
        triggerSilentAutoBackup()
    }

    suspend fun deleteTimeCategory(categoryId: Long) = withContext(Dispatchers.IO) {
        db.timeCategoryDao().deleteCategoryById(categoryId)
        triggerSilentAutoBackup()
    }

    // --- Project Jarvis Persistent Memories CRUD (Synced in Schema v2; API keys strictly excluded) ---
    suspend fun getAllJarvisMemoriesDirect(): List<JarvisMemoryEntity> = withContext(Dispatchers.IO) {
        db.jarvisMemoryDao().getAllMemoriesDirect()
    }

    suspend fun addJarvisMemory(category: String, content: String): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cleanCategory = category.trim().uppercase().let {
            if (it in listOf("PREFERENCE", "GOAL", "ROUTINE", "ACADEMIC")) it else "PREFERENCE"
        }
        val id = db.jarvisMemoryDao().insertMemory(
            JarvisMemoryEntity(
                category = cleanCategory,
                content = content.trim(),
                createdAt = now,
                updatedAt = now
            )
        )
        triggerSilentAutoBackup()
        id
    }

    suspend fun updateJarvisMemory(memory: JarvisMemoryEntity) = withContext(Dispatchers.IO) {
        val cleanCategory = memory.category.trim().uppercase().let {
            if (it in listOf("PREFERENCE", "GOAL", "ROUTINE", "ACADEMIC")) it else "PREFERENCE"
        }
        db.jarvisMemoryDao().updateMemory(
            memory.copy(
                category = cleanCategory,
                content = memory.content.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
        triggerSilentAutoBackup()
    }

    suspend fun deleteJarvisMemory(id: Long) = withContext(Dispatchers.IO) {
        db.jarvisMemoryDao().deleteMemoryById(id)
        triggerSilentAutoBackup()
    }

    // --- Semester Exam Mode CRUD ---
    suspend fun addExam(exam: ExamEntity): Long = withContext(Dispatchers.IO) {
        val id = db.examDao().insertExam(exam)
        triggerSilentAutoBackup()
        id
    }

    suspend fun updateExam(exam: ExamEntity) = withContext(Dispatchers.IO) {
        db.examDao().updateExam(exam)
        triggerSilentAutoBackup()
    }

    suspend fun deleteExam(id: Long) = withContext(Dispatchers.IO) {
        db.examDao().deleteExamById(id)
        triggerSilentAutoBackup()
    }

    // --- Effective-Dated Timetable & One-Tap Substitute ---
    /**
     * Scope 1 ("Only This Day"):
     * Marks original slot as `cancelled_by_faculty` with notes "Replaced by [Subject]" (zero penalty)
     * and inserts a date-locked ExtraSlotEntity for the replacement subject at the same time & room.
     */
    suspend fun substituteSlotOnlyThisDay(
        date: String,
        originalSlot: TimetableSlotEntity,
        replacementSubject: SubjectEntity,
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteLogForSlot(date, originalSlot.id)
        db.attendanceLogDao().insertLog(
            AttendanceLogEntity(
                date = date,
                slotId = originalSlot.id,
                subjectId = originalSlot.subjectId,
                status = "cancelled_by_faculty",
                isProxy = false,
                isExtraClass = false,
                notes = "Replaced by ${replacementSubject.name}",
                timestamp = System.currentTimeMillis(),
                semesterId = semesterId
            )
        )
        db.extraSlotDao().insertExtraSlot(
            ExtraSlotEntity(
                date = date,
                subjectId = replacementSubject.id,
                startTime = originalSlot.startTime,
                endTime = originalSlot.endTime,
                roomNo = originalSlot.roomNo,
                tag = "Substitute",
                semesterId = semesterId
            )
        )
        triggerSilentAutoBackup()
    }

    /**
     * Scope 2 ("This Day Onward"):
     * Closes the old TimetableSlotEntity on `effectiveDate - 1 day` and inserts a new recurring
     * TimetableSlotEntity for the replacement subject starting on `effectiveDate`.
     * Past dates remain 100% untouched.
     */
    suspend fun substituteSlotThisDayOnward(
        effectiveDate: String,
        originalSlot: TimetableSlotEntity,
        replacementSubject: SubjectEntity,
        semesterId: Long = 1L
    ) = withContext(Dispatchers.IO) {
        val dayBefore = try {
            java.time.LocalDate.parse(effectiveDate).minusDays(1).toString()
        } catch (_: Exception) {
            effectiveDate
        }
        // Preserve existing past dates by closing the old slot on the day prior
        if (originalSlot.effectiveFromDate != null && originalSlot.effectiveFromDate >= effectiveDate) {
            // If the slot only started today or in the future, replace it in-place cleanly
            db.timetableSlotDao().updateSlot(
                originalSlot.copy(
                    subjectId = replacementSubject.id,
                    effectiveFromDate = effectiveDate
                )
            )
        } else {
            db.timetableSlotDao().updateSlot(
                originalSlot.copy(effectiveUntilDate = dayBefore)
            )
            db.timetableSlotDao().insertSlot(
                TimetableSlotEntity(
                    id = 0,
                    dayOfWeek = originalSlot.dayOfWeek,
                    startTime = originalSlot.startTime,
                    endTime = originalSlot.endTime,
                    roomNo = originalSlot.roomNo,
                    subjectId = replacementSubject.id,
                    semesterId = semesterId,
                    effectiveFromDate = effectiveDate,
                    effectiveUntilDate = originalSlot.effectiveUntilDate
                )
            )
        }
        triggerSilentAutoBackup()
    }

    suspend fun addNote(note: QuickNoteEntity) = withContext(Dispatchers.IO) {
        db.quickNoteDao().insertNote(note)
        triggerSilentAutoBackup()
    }

    suspend fun updateNote(note: QuickNoteEntity) = withContext(Dispatchers.IO) {
        db.quickNoteDao().updateNote(note)
        triggerSilentAutoBackup()
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        db.quickNoteDao().deleteNoteById(id)
        triggerSilentAutoBackup()
    }

    suspend fun toggleNotePin(id: Long, pinned: Boolean) = withContext(Dispatchers.IO) {
        db.quickNoteDao().togglePin(id, pinned)
        triggerSilentAutoBackup()
    }

    suspend fun checkAndInitializeDefaultData() = withContext(Dispatchers.IO) {
        ensureDefaultSemesterExists()
        ensureDefaultTimeCategoriesExist()
    }

    suspend fun preloadDefaultIertData(semesterId: Long = 1L) = withContext(Dispatchers.IO) {
        ensureDefaultSemesterExists()
        clearAllData(preserveSemesters = true)
        ensureDefaultTimeCategoriesExist()

        db.subjectDao().insertSubjects(IertDefaultData.defaultSubjects.map { it.copy(semesterId = semesterId) })
        db.timetableSlotDao().insertSlots(IertDefaultData.createDefaultSlots().map { it.copy(semesterId = semesterId) })
        db.assessmentDao().insertAssessments(IertDefaultData.createDefaultAssessments().map { it.copy(semesterId = semesterId) })
        triggerSilentAutoBackup()
    }

    private suspend fun clearAllDataInternal(preserveSemesters: Boolean = false) {
        db.subjectDao().deleteAllSubjects()
        db.timetableSlotDao().deleteAllSlots()
        db.attendanceLogDao().deleteAllLogs()
        db.assessmentDao().deleteAllAssessments()
        db.dailyDayStatusDao().deleteAllDayStatuses()
        db.medicalLeaveDao().deleteAllMedicalLeaves()
        db.holidayRangeDao().deleteAllHolidayRanges()
        db.academicTaskDao().deleteAllTasks()
        db.quickNoteDao().deleteAllNotes()
        db.customActivityDao().deleteAllActivities()
        db.todoDao().deleteAllTodoTasks()
        db.extraSlotDao().deleteAllExtraSlots()
        db.rescheduleOverrideDao().deleteAllOverrides()
        db.testRecordDao().deleteAllTestRecords()
        db.examDao().deleteAllExams()
        db.habitLogDao().deleteAllHabitLogs()
        db.habitDao().deleteAllHabits()
        db.timeLogDao().deleteAllTimeLogs()
        db.timeBlockDao().deleteAllTimeBlocks()
        db.jarvisMemoryDao().deleteAllMemories()
        if (!preserveSemesters) {
            db.timeCategoryDao().deleteAllCategories()
            db.semesterDao().deleteAllSemesters()
        }
    }

    suspend fun clearAllData(preserveSemesters: Boolean = false) = withContext(Dispatchers.IO) {
        clearAllDataInternal(preserveSemesters)
    }

    // --- Silent Auto-Backup Engine (local vault + debounced Supabase WorkManager Cloud Sync) ---
    suspend fun triggerSilentAutoBackup(enqueueCloudSync: Boolean = true) = withContext(Dispatchers.IO) {
        val ctx = context ?: return@withContext
        val vaultFile = File(ctx.filesDir, "caliper_vault_snapshot.json")
        val tempFile = File(ctx.filesDir, "caliper_vault_snapshot.tmp")
        try {
            val jsonStr = exportToJson()
            tempFile.writeText(jsonStr)
            if (!tempFile.renameTo(vaultFile)) {
                Log.w(TAG, "Auto-vault temp rename failed; falling back to copy overwrite.")
                tempFile.copyTo(vaultFile, overwrite = true)
                if (!tempFile.delete()) {
                    Log.w(TAG, "Failed to remove temporary auto-vault file after copy fallback.")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Silent auto-vault backup failed", e)
            runCatching { tempFile.delete() }
        }

        if (enqueueCloudSync) {
            try {
                if (SupabaseSyncManager(ctx).isConfigured()) {
                    CloudSyncWorker.enqueueDebouncedSync(ctx)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to enqueue Supabase cloud sync", e)
            }
        }
    }

    suspend fun restoreFromAutoVault(): Boolean = withContext(Dispatchers.IO) {
        val ctx = context ?: return@withContext false
        try {
            var vaultFile = File(ctx.filesDir, "caliper_vault_snapshot.json")
            if (!vaultFile.exists() || vaultFile.length() == 0L) {
                vaultFile = File(ctx.filesDir, "CampusTrack_AutoVault.json")
            }
            if (!vaultFile.exists() || vaultFile.length() == 0L) return@withContext false
            val json = vaultFile.readText()
            importFromJson(json)
        } catch (_: Exception) {
            false
        }
    }

    fun hasAutoVault(): Boolean {
        val ctx = context ?: return false
        val vaultFile = File(ctx.filesDir, "caliper_vault_snapshot.json")
        val legacyVaultFile = File(ctx.filesDir, "CampusTrack_AutoVault.json")
        return (vaultFile.exists() && vaultFile.length() > 0) || (legacyVaultFile.exists() && legacyVaultFile.length() > 0)
    }

    // --- JSON Backup & Restore Engine (Unified Schema v2: Local Auto-Vault, SAF Export & Supabase Cloud Vault) ---
    suspend fun exportToJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("app", "Caliper")
        root.put("schemaVersion", 2)
        root.put("version", 8)
        root.put("timestamp", System.currentTimeMillis())

        // User Goals & Notification Preferences (Schema v2)
        val ctx = context
        if (ctx != null) {
            val ds = com.example.data.DataStoreManager(ctx)
            root.put("dailyStudyGoalMinutes", ds.getDailyStudyGoalMinutesDirect())
            root.put("dailyRechargeBudgetMinutes", ds.getDailyRechargeBudgetMinutesDirect())
            root.put("eodReminderEnabled", ds.getEodReminderEnabledDirect())
            root.put("eodReminderTime", ds.getEodReminderTimeDirect())
        } else {
            root.put("dailyStudyGoalMinutes", com.example.data.DataStoreManager.DEFAULT_DAILY_STUDY_GOAL_MINUTES)
            root.put("dailyRechargeBudgetMinutes", com.example.data.DataStoreManager.DEFAULT_DAILY_RECHARGE_BUDGET_MINUTES)
            root.put("eodReminderEnabled", com.example.data.DataStoreManager.DEFAULT_EOD_REMINDER_ENABLED)
            root.put("eodReminderTime", com.example.data.DataStoreManager.DEFAULT_EOD_REMINDER_TIME)
        }

        // 0. Semesters
        val semestersList = db.semesterDao().getAllSemestersDirect()
        val semestersArray = JSONArray()
        for (sem in semestersList) {
            val obj = JSONObject()
            obj.put("id", sem.id)
            obj.put("name", sem.name)
            obj.put("startDate", sem.startDate)
            obj.put("endDate", sem.endDate)
            obj.put("isActive", sem.isActive)
            obj.put("isArchived", sem.isArchived)
            semestersArray.put(obj)
        }
        root.put("semesters", semestersArray)

        // 1. Subjects
        val subjectsList = db.subjectDao().getAllSubjects().first()
        val subjectsArray = JSONArray()
        for (s in subjectsList) {
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("name", s.name)
            obj.put("code", s.code)
            obj.put("type", s.type)
            obj.put("facultyName", s.facultyName)
            obj.put("strictness", s.strictness)
            obj.put("colorHex", s.colorHex)
            obj.put("reconciledAttendedOffset", s.reconciledAttendedOffset)
            obj.put("reconciledTotalOffset", s.reconciledTotalOffset)
            obj.put("semesterId", s.semesterId)
            subjectsArray.put(obj)
        }
        root.put("subjects", subjectsArray)

        // 2. Timetable Slots
        val slotsList = db.timetableSlotDao().getAllSlots().first()
        val slotsArray = JSONArray()
        for (slot in slotsList) {
            val obj = JSONObject()
            obj.put("id", slot.id)
            obj.put("dayOfWeek", slot.dayOfWeek)
            obj.put("startTime", slot.startTime)
            obj.put("endTime", slot.endTime)
            obj.put("roomNo", slot.roomNo)
            obj.put("subjectId", slot.subjectId)
            obj.put("semesterId", slot.semesterId)
            obj.put("effectiveFromDate", slot.effectiveFromDate ?: JSONObject.NULL)
            obj.put("effectiveUntilDate", slot.effectiveUntilDate ?: JSONObject.NULL)
            slotsArray.put(obj)
        }
        root.put("timetable_slots", slotsArray)

        // 3. Attendance Logs
        val logsList = db.attendanceLogDao().getAllLogs().first()
        val logsArray = JSONArray()
        for (log in logsList) {
            val obj = JSONObject()
            obj.put("id", log.id)
            obj.put("date", log.date)
            obj.put("slotId", log.slotId ?: JSONObject.NULL)
            obj.put("subjectId", log.subjectId)
            obj.put("status", log.status)
            obj.put("isProxy", log.isProxy)
            obj.put("isExtraClass", log.isExtraClass)
            obj.put("notes", log.notes ?: JSONObject.NULL)
            obj.put("timestamp", log.timestamp)
            obj.put("semesterId", log.semesterId)
            logsArray.put(obj)
        }
        root.put("attendance_logs", logsArray)

        // 4. Assessments & Deadlines
        val assessmentsList = db.assessmentDao().getAllAssessments().first()
        val assessmentsArray = JSONArray()
        for (a in assessmentsList) {
            val obj = JSONObject()
            obj.put("id", a.id)
            obj.put("subjectId", a.subjectId)
            obj.put("type", a.type)
            obj.put("title", a.title)
            obj.put("maxMarks", a.maxMarks)
            obj.put("obtainedMarks", a.obtainedMarks ?: JSONObject.NULL)
            obj.put("status", a.status)
            obj.put("missedReason", a.missedReason ?: JSONObject.NULL)
            obj.put("dueDate", a.dueDate)
            obj.put("dueTime", a.dueTime)
            obj.put("syllabusCoveragePercent", a.syllabusCoveragePercent)
            obj.put("semesterId", a.semesterId)
            assessmentsArray.put(obj)
        }
        root.put("assessments", assessmentsArray)

        // 5. Daily Day Statuses
        val statusesList = db.dailyDayStatusDao().getAllDayStatuses().first()
        val statusesArray = JSONArray()
        for (st in statusesList) {
            val obj = JSONObject()
            obj.put("date", st.date)
            obj.put("wentToCollege", st.wentToCollege)
            obj.put("leaveCategory", st.leaveCategory)
            obj.put("notes", st.notes ?: JSONObject.NULL)
            statusesArray.put(obj)
        }
        root.put("daily_day_status", statusesArray)

        // 6. Holiday Ranges
        val holidaysList = db.holidayRangeDao().getAllHolidayRanges().first()
        val holidaysArray = JSONArray()
        for (h in holidaysList) {
            val obj = JSONObject()
            obj.put("id", h.id)
            obj.put("title", h.title)
            obj.put("startDate", h.startDate)
            obj.put("endDate", h.endDate)
            obj.put("type", h.type)
            obj.put("notes", h.notes ?: JSONObject.NULL)
            holidaysArray.put(obj)
        }
        root.put("holiday_ranges", holidaysArray)

        // 7. Medical Leaves
        val leavesList = db.medicalLeaveDao().getAllMedicalLeaves().first()
        val leavesArray = JSONArray()
        for (m in leavesList) {
            val obj = JSONObject()
            obj.put("id", m.id)
            obj.put("startDate", m.startDate)
            obj.put("endDate", m.endDate)
            obj.put("reason", m.reason)
            obj.put("doctorName", m.doctorName)
            obj.put("submittedTo", m.submittedTo)
            obj.put("status", m.status)
            obj.put("refNo", m.refNo)
            obj.put("notes", m.notes ?: JSONObject.NULL)
            obj.put("timestamp", m.timestamp)
            leavesArray.put(obj)
        }
        root.put("medical_leaves", leavesArray)

        // 8. Academic Tasks
        val tasksList = db.academicTaskDao().getAllTasks().first()
        val tasksArray = JSONArray()
        for (t in tasksList) {
            val obj = JSONObject()
            obj.put("id", t.id)
            obj.put("description", t.description)
            obj.put("priority", t.priority)
            obj.put("category", t.category)
            obj.put("dueDate", t.dueDate)
            obj.put("isCompleted", t.isCompleted)
            obj.put("subjectId", t.subjectId ?: JSONObject.NULL)
            obj.put("createdAt", t.createdAt)
            tasksArray.put(obj)
        }
        root.put("academic_tasks", tasksArray)

        // 9. Smart Auto-Prioritized To-Do Tasks
        val todoList = db.todoDao().getAllTodoTasks().first()
        val todoArray = JSONArray()
        for (todo in todoList) {
            val obj = JSONObject()
            obj.put("id", todo.id)
            obj.put("title", todo.title)
            obj.put("subjectId", todo.subjectId ?: JSONObject.NULL)
            obj.put("dueDateTimeMillis", todo.dueDateTimeMillis)
            obj.put("isCompleted", todo.isCompleted)
            obj.put("createdAt", todo.createdAt)
            obj.put("semesterId", todo.semesterId)
            obj.put("category", todo.category)
            obj.put("scheduledDate", todo.scheduledDate ?: JSONObject.NULL)
            obj.put("completedAt", todo.completedAt ?: JSONObject.NULL)
            obj.put("hasExplicitTime", todo.hasExplicitTime)
            todoArray.put(obj)
        }
        root.put("todo_tasks", todoArray)

        // 10. Date-Specific Extra Slots
        val extraSlotsList = db.extraSlotDao().getAllExtraSlots().first()
        val extraSlotsArray = JSONArray()
        for (ex in extraSlotsList) {
            val obj = JSONObject()
            obj.put("id", ex.id)
            obj.put("date", ex.date)
            obj.put("subjectId", ex.subjectId)
            obj.put("startTime", ex.startTime)
            obj.put("endTime", ex.endTime)
            obj.put("roomNo", ex.roomNo)
            obj.put("tag", ex.tag)
            obj.put("semesterId", ex.semesterId)
            extraSlotsArray.put(obj)
        }
        root.put("extra_slots", extraSlotsArray)

        // 11. Single-Day Reschedule Overrides
        val overridesList = db.rescheduleOverrideDao().getAllOverrides().first()
        val overridesArray = JSONArray()
        for (ov in overridesList) {
            val obj = JSONObject()
            obj.put("id", ov.id)
            obj.put("slotId", ov.slotId)
            obj.put("date", ov.date)
            obj.put("newStartTime", ov.newStartTime)
            obj.put("newEndTime", ov.newEndTime)
            obj.put("newRoomNo", ov.newRoomNo ?: JSONObject.NULL)
            obj.put("semesterId", ov.semesterId)
            overridesArray.put(obj)
        }
        root.put("reschedule_overrides", overridesArray)

        // 12. Test Records
        val testsList = db.testRecordDao().getAllTestRecords().first()
        val testsArray = JSONArray()
        for (tr in testsList) {
            val obj = JSONObject()
            obj.put("id", tr.id)
            obj.put("subjectId", tr.subjectId)
            obj.put("date", tr.date)
            obj.put("slotId", tr.slotId ?: JSONObject.NULL)
            obj.put("testName", tr.testName)
            obj.put("marksObtained", tr.marksObtained ?: JSONObject.NULL)
            obj.put("maxMarks", tr.maxMarks)
            obj.put("timestamp", tr.timestamp)
            testsArray.put(obj)
        }
        root.put("test_records", testsArray)

        // 13. Semester Exams
        val examsList = db.examDao().getAllExams().first()
        val examsArray = JSONArray()
        for (ex in examsList) {
            val obj = JSONObject()
            obj.put("id", ex.id)
            obj.put("date", ex.date)
            obj.put("subjectName", ex.subjectName)
            obj.put("startTime", ex.startTime)
            obj.put("endTime", ex.endTime)
            obj.put("room", ex.room)
            obj.put("examType", ex.examType)
            obj.put("semesterId", ex.semesterId)
            examsArray.put(obj)
        }
        root.put("exams", examsArray)

        // 14. Focus Habits
        val habitsList = db.habitDao().getAllHabitsDirect()
        val habitsArray = JSONArray()
        for (h in habitsList) {
            val obj = JSONObject()
            obj.put("id", h.id)
            obj.put("title", h.title)
            obj.put("category", h.category)
            obj.put("daysOfWeekCsv", h.daysOfWeekCsv)
            obj.put("isAlternateDay", h.isAlternateDay)
            obj.put("anchorDate", h.anchorDate)
            obj.put("createdAt", h.createdAt)
            obj.put("isArchived", h.isArchived)
            obj.put("subjectId", h.subjectId ?: JSONObject.NULL)
            obj.put("reminderTimeMinutes", h.reminderTimeMinutes ?: JSONObject.NULL)
            habitsArray.put(obj)
        }
        root.put("habits", habitsArray)

        // 15. Focus Habit Logs
        val habitLogsList = db.habitLogDao().getAllHabitLogsDirect()
        val habitLogsArray = JSONArray()
        for (hl in habitLogsList) {
            val obj = JSONObject()
            obj.put("id", hl.id)
            obj.put("habitId", hl.habitId)
            obj.put("date", hl.date)
            obj.put("status", hl.status)
            obj.put("completedAt", hl.completedAt)
            habitLogsArray.put(obj)
        }
        root.put("habitLogs", habitLogsArray)

        // 16. Daily 24-Hour Time Logs (legacy v2.2.0)
        val timeLogsList = db.timeLogDao().getAllTimeLogsDirect()
        val timeLogsArray = JSONArray()
        for (tl in timeLogsList) {
            val obj = JSONObject()
            obj.put("id", tl.id)
            obj.put("date", tl.date)
            obj.put("bucket", tl.bucket)
            obj.put("durationMinutes", tl.durationMinutes)
            obj.put("note", tl.note)
            obj.put("updatedAt", tl.updatedAt)
            timeLogsArray.put(obj)
        }
        root.put("timeLogs", timeLogsArray)

        // 17. Chronological 24-Hour Time Blocks (v2.2.1 -> v2.4.2)
        val timeBlocksList = db.timeBlockDao().getAllTimeBlocksDirect()
        val timeBlocksArray = JSONArray()
        for (tb in timeBlocksList) {
            val obj = JSONObject()
            obj.put("id", tb.id)
            obj.put("date", tb.date)
            obj.put("startMinute", tb.startMinute)
            obj.put("endMinute", tb.endMinute)
            obj.put("title", tb.title)
            obj.put("bucket", tb.bucket)
            obj.put("createdAt", tb.createdAt)
            obj.put("categoryName", com.example.domain.FocusLogic.resolveCategoryName(tb))
            obj.put("impactType", com.example.domain.FocusLogic.resolveImpactType(tb).key)
            obj.put("isOvernight", tb.isOvernight)
            obj.put("durationMinutes", com.example.domain.FocusLogic.resolveDurationMinutes(tb))
            obj.put("note", tb.note)
            timeBlocksArray.put(obj)
        }
        root.put("timeBlocks", timeBlocksArray)

        // 17B. Unlimited Custom Time Categories (v2.4.2)
        val timeCategoriesList = db.timeCategoryDao().getAllCategoriesDirect()
        val timeCategoriesArray = JSONArray()
        for (tc in timeCategoriesList) {
            val obj = JSONObject()
            obj.put("id", tc.id)
            obj.put("name", tc.name)
            obj.put("impactType", tc.impactType)
            obj.put("colorHex", tc.colorHex)
            obj.put("isDefault", tc.isDefault)
            obj.put("isHidden", tc.isHidden)
            obj.put("sortOrder", tc.sortOrder)
            timeCategoriesArray.put(obj)
        }
        root.put("timeCategories", timeCategoriesArray)

        // 18. Project Jarvis Memories (v2.4.0 — strictly NO API keys ever exported)
        val jarvisMemoriesList = db.jarvisMemoryDao().getAllMemoriesDirect()
        val jarvisMemoriesArray = JSONArray()
        for (jm in jarvisMemoriesList) {
            val obj = JSONObject()
            obj.put("id", jm.id)
            obj.put("category", jm.category)
            obj.put("content", jm.content)
            obj.put("createdAt", jm.createdAt)
            obj.put("updatedAt", jm.updatedAt)
            jarvisMemoriesArray.put(obj)
        }
        root.put("jarvisMemories", jarvisMemoriesArray)

        // 19. Quick Notes
        val notesList = db.quickNoteDao().getAllNotes().first()
        val notesArray = JSONArray()
        for (n in notesList) {
            val obj = JSONObject()
            obj.put("id", n.id)
            obj.put("title", n.title)
            obj.put("content", n.content)
            obj.put("category", n.category)
            obj.put("subjectCode", n.subjectCode ?: JSONObject.NULL)
            obj.put("isPinned", n.isPinned)
            obj.put("timestamp", n.timestamp)
            notesArray.put(obj)
        }
        root.put("quick_notes", notesArray)

        // 20. Custom Activities
        val activitiesList = db.customActivityDao().getAllActivities().first()
        val activitiesArray = JSONArray()
        for (act in activitiesList) {
            val obj = JSONObject()
            obj.put("id", act.id)
            obj.put("date", act.date)
            obj.put("title", act.title)
            obj.put("startTime", act.startTime)
            obj.put("endTime", act.endTime)
            obj.put("location", act.location)
            obj.put("status", act.status)
            obj.put("countsTowardsAttendance", act.countsTowardsAttendance)
            obj.put("timestamp", act.timestamp)
            activitiesArray.put(obj)
        }
        root.put("custom_activities", activitiesArray)

        root.toString(2)
    }

    suspend fun importFromJson(
        jsonString: String,
        triggerCloudSync: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(jsonString)
            if (!root.has("subjects") && !root.has("timetable_slots") && !root.has("semesters")) {
                return@withContext false
            }

            // Parse and validate the entire payload in memory BEFORE mutating Room.
            val semestersToInsert = mutableListOf<SemesterEntity>()
            if (root.has("semesters")) {
                val array = root.getJSONArray("semesters")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    semestersToInsert.add(
                        SemesterEntity(
                            id = obj.optLong("id", 0L),
                            name = obj.optString("name", "Semester 3 • Tool Engg"),
                            startDate = obj.optString("startDate", "2026-09-19"),
                            endDate = obj.optString("endDate", "2026-12-15"),
                            isActive = obj.optBoolean("isActive", i == 0),
                            isArchived = obj.optBoolean("isArchived", false)
                        )
                    )
                }
            }

            val subjectsToInsert = mutableListOf<SubjectEntity>()
            if (root.has("subjects")) {
                val array = root.getJSONArray("subjects")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    subjectsToInsert.add(
                        SubjectEntity(
                            id = obj.optLong("id", 0L),
                            name = obj.getString("name"),
                            code = obj.getString("code"),
                            type = obj.optString("type", "theory"),
                            facultyName = obj.optString("facultyName", "Faculty"),
                            strictness = obj.optString("strictness", "moderate"),
                            colorHex = obj.optString("colorHex", "#00E5FF"),
                            reconciledAttendedOffset = obj.optInt("reconciledAttendedOffset", 0),
                            reconciledTotalOffset = obj.optInt("reconciledTotalOffset", 0),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val slotsToInsert = mutableListOf<TimetableSlotEntity>()
            if (root.has("timetable_slots")) {
                val array = root.getJSONArray("timetable_slots")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    slotsToInsert.add(
                        TimetableSlotEntity(
                            id = obj.optLong("id", 0L),
                            dayOfWeek = obj.getInt("dayOfWeek"),
                            startTime = obj.getString("startTime"),
                            endTime = obj.getString("endTime"),
                            roomNo = obj.getString("roomNo"),
                            subjectId = obj.getLong("subjectId"),
                            semesterId = obj.optLong("semesterId", 1L),
                            effectiveFromDate = if (obj.isNull("effectiveFromDate")) null else obj.optString("effectiveFromDate").ifBlank { null },
                            effectiveUntilDate = if (obj.isNull("effectiveUntilDate")) null else obj.optString("effectiveUntilDate").ifBlank { null }
                        )
                    )
                }
            }

            val logsToInsert = mutableListOf<AttendanceLogEntity>()
            if (root.has("attendance_logs")) {
                val array = root.getJSONArray("attendance_logs")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    logsToInsert.add(
                        AttendanceLogEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            slotId = if (obj.isNull("slotId")) null else obj.optLong("slotId"),
                            subjectId = obj.getLong("subjectId"),
                            status = obj.getString("status"),
                            isProxy = obj.optBoolean("isProxy", false),
                            isExtraClass = obj.optBoolean("isExtraClass", false),
                            notes = if (obj.isNull("notes")) null else obj.optString("notes"),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val assessmentsToInsert = mutableListOf<AssessmentEntity>()
            if (root.has("assessments")) {
                val array = root.getJSONArray("assessments")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    assessmentsToInsert.add(
                        AssessmentEntity(
                            id = obj.optLong("id", 0L),
                            subjectId = obj.getLong("subjectId"),
                            type = obj.getString("type"),
                            title = obj.getString("title"),
                            maxMarks = obj.getDouble("maxMarks"),
                            obtainedMarks = if (obj.isNull("obtainedMarks")) null else obj.optDouble("obtainedMarks"),
                            status = obj.optString("status", "pending"),
                            missedReason = if (obj.isNull("missedReason")) null else obj.optString("missedReason"),
                            dueDate = obj.getString("dueDate"),
                            dueTime = obj.optString("dueTime", "17:00"),
                            syllabusCoveragePercent = obj.optInt("syllabusCoveragePercent", 0),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val statusesToInsert = mutableListOf<DailyDayStatusEntity>()
            if (root.has("daily_day_status")) {
                val array = root.getJSONArray("daily_day_status")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    statusesToInsert.add(
                        DailyDayStatusEntity(
                            date = obj.getString("date"),
                            wentToCollege = obj.optBoolean("wentToCollege", true),
                            leaveCategory = obj.optString("leaveCategory", "none"),
                            notes = if (obj.isNull("notes")) null else obj.optString("notes")
                        )
                    )
                }
            }

            val holidaysToInsert = mutableListOf<HolidayRangeEntity>()
            if (root.has("holiday_ranges")) {
                val array = root.getJSONArray("holiday_ranges")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    holidaysToInsert.add(
                        HolidayRangeEntity(
                            id = obj.optLong("id", 0L),
                            title = obj.getString("title"),
                            startDate = obj.getString("startDate"),
                            endDate = obj.getString("endDate"),
                            type = obj.optString("type", "holiday"),
                            notes = if (obj.isNull("notes")) null else obj.optString("notes")
                        )
                    )
                }
            }

            val leavesToInsert = mutableListOf<MedicalLeaveEntity>()
            if (root.has("medical_leaves")) {
                val array = root.getJSONArray("medical_leaves")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    leavesToInsert.add(
                        MedicalLeaveEntity(
                            id = obj.optLong("id", 0L),
                            startDate = obj.getString("startDate"),
                            endDate = obj.getString("endDate"),
                            reason = obj.getString("reason"),
                            doctorName = obj.optString("doctorName", ""),
                            submittedTo = obj.optString("submittedTo", "HOD Mechanical Engineering"),
                            status = obj.optString("status", "submitted"),
                            refNo = obj.optString("refNo", "MED-001"),
                            notes = if (obj.isNull("notes")) null else obj.optString("notes"),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            val tasksToInsert = mutableListOf<AcademicTaskEntity>()
            if (root.has("academic_tasks")) {
                val array = root.getJSONArray("academic_tasks")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    tasksToInsert.add(
                        AcademicTaskEntity(
                            id = obj.optLong("id", 0L),
                            description = obj.getString("description"),
                            priority = obj.optString("priority", "Medium"),
                            category = obj.optString("category", "Assignment"),
                            dueDate = obj.getString("dueDate"),
                            isCompleted = obj.optBoolean("isCompleted", false),
                            subjectId = if (obj.isNull("subjectId")) null else obj.optLong("subjectId"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val todosToInsert = mutableListOf<TodoTaskEntity>()
            if (root.has("todo_tasks")) {
                val array = root.getJSONArray("todo_tasks")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    todosToInsert.add(
                        TodoTaskEntity(
                            id = obj.optLong("id", 0L),
                            title = obj.getString("title"),
                            subjectId = if (obj.isNull("subjectId")) null else obj.optLong("subjectId"),
                            dueDateTimeMillis = obj.optLong("dueDateTimeMillis", System.currentTimeMillis()),
                            isCompleted = obj.optBoolean("isCompleted", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            semesterId = obj.optLong("semesterId", 1L),
                            category = obj.optString("category", "GENERAL").ifBlank { "GENERAL" },
                            scheduledDate = if (obj.isNull("scheduledDate")) null else obj.optString("scheduledDate").ifBlank { null },
                            completedAt = if (obj.isNull("completedAt")) null else obj.optLong("completedAt"),
                            hasExplicitTime = obj.optBoolean("hasExplicitTime", false)
                        )
                    )
                }
            }

            val extraSlotsToInsert = mutableListOf<ExtraSlotEntity>()
            if (root.has("extra_slots")) {
                val array = root.getJSONArray("extra_slots")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    extraSlotsToInsert.add(
                        ExtraSlotEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            subjectId = obj.getLong("subjectId"),
                            startTime = obj.getString("startTime"),
                            endTime = obj.getString("endTime"),
                            roomNo = obj.optString("roomNo", "Room"),
                            tag = obj.optString("tag", "Extra Class"),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val overridesToInsert = mutableListOf<RescheduleOverrideEntity>()
            if (root.has("reschedule_overrides")) {
                val array = root.getJSONArray("reschedule_overrides")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    overridesToInsert.add(
                        RescheduleOverrideEntity(
                            id = obj.optLong("id", 0L),
                            slotId = obj.getLong("slotId"),
                            date = obj.getString("date"),
                            newStartTime = obj.getString("newStartTime"),
                            newEndTime = obj.getString("newEndTime"),
                            newRoomNo = if (obj.isNull("newRoomNo")) null else obj.optString("newRoomNo"),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val testsToInsert = mutableListOf<TestRecordEntity>()
            if (root.has("test_records")) {
                val array = root.getJSONArray("test_records")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    testsToInsert.add(
                        TestRecordEntity(
                            id = obj.optLong("id", 0L),
                            subjectId = obj.getLong("subjectId"),
                            date = obj.getString("date"),
                            slotId = if (obj.isNull("slotId")) null else obj.optLong("slotId"),
                            testName = obj.optString("testName", "Class Test"),
                            marksObtained = if (obj.isNull("marksObtained")) null else obj.optDouble("marksObtained"),
                            maxMarks = obj.optDouble("maxMarks", 20.0),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            val examsToInsert = mutableListOf<ExamEntity>()
            if (root.has("exams")) {
                val array = root.getJSONArray("exams")
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    examsToInsert.add(
                        ExamEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            subjectName = obj.getString("subjectName"),
                            startTime = obj.optString("startTime", "09:30"),
                            endTime = obj.optString("endTime", "12:30"),
                            room = obj.optString("room", "Exam Hall"),
                            examType = obj.optString("examType", "End-Sem"),
                            semesterId = obj.optLong("semesterId", 1L)
                        )
                    )
                }
            }

            val habitsToInsert = mutableListOf<HabitEntity>()
            if (root.has("habits")) {
                val array = root.getJSONArray("habits")
                val fallbackDate = java.time.LocalDate.now().toString()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    habitsToInsert.add(
                        HabitEntity(
                            id = obj.optLong("id", 0L),
                            title = obj.getString("title"),
                            category = obj.optString("category", "GENERAL"),
                            daysOfWeekCsv = obj.optString("daysOfWeekCsv", "1,2,3,4,5,6,7"),
                            isAlternateDay = obj.optBoolean("isAlternateDay", false),
                            anchorDate = obj.optString("anchorDate", fallbackDate).ifBlank { fallbackDate },
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            isArchived = obj.optBoolean("isArchived", false),
                            subjectId = if (obj.isNull("subjectId")) null else obj.optLong("subjectId"),
                            reminderTimeMinutes = if (obj.isNull("reminderTimeMinutes")) null else obj.optInt("reminderTimeMinutes")
                        )
                    )
                }
            }

            val habitLogsToInsert = mutableListOf<HabitLogEntity>()
            val habitLogsKey = when {
                root.has("habitLogs") -> "habitLogs"
                root.has("habit_logs") -> "habit_logs"
                else -> null
            }
            if (habitLogsKey != null) {
                val array = root.getJSONArray(habitLogsKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    habitLogsToInsert.add(
                        HabitLogEntity(
                            id = obj.optLong("id", 0L),
                            habitId = obj.getLong("habitId"),
                            date = obj.getString("date"),
                            status = obj.optString("status", "DONE"),
                            completedAt = obj.optLong("completedAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val timeLogsToInsert = mutableListOf<TimeLogEntity>()
            val timeLogsKey = when {
                root.has("timeLogs") -> "timeLogs"
                root.has("time_logs") -> "time_logs"
                else -> null
            }
            if (timeLogsKey != null) {
                val array = root.getJSONArray(timeLogsKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    timeLogsToInsert.add(
                        TimeLogEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            bucket = obj.getString("bucket"),
                            durationMinutes = obj.optInt("durationMinutes", 0),
                            note = obj.optString("note", ""),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val timeBlocksToInsert = mutableListOf<TimeBlockEntity>()
            val timeBlocksKey = when {
                root.has("timeBlocks") -> "timeBlocks"
                root.has("time_blocks") -> "time_blocks"
                else -> null
            }
            if (timeBlocksKey != null) {
                val array = root.getJSONArray(timeBlocksKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val isOvernight = obj.optBoolean("isOvernight", false)
                    val sMin = obj.optInt("startMinute", 0).coerceIn(0, 1439)
                    val rawEnd = obj.optInt("endMinute", (sMin + 30).coerceAtMost(1440))
                    val eMin = if (isOvernight) {
                        rawEnd.coerceIn(0, 1440)
                    } else {
                        rawEnd.coerceIn(sMin + 1, 1440)
                    }
                    val bucket = obj.optString("bucket", "SELF_STUDY").ifBlank { "SELF_STUDY" }
                    val rawCat = obj.optString("categoryName", "").trim()
                    val resolvedCat = rawCat.ifBlank {
                        when (bucket.uppercase()) {
                            "SELF_STUDY" -> "Self-Study"
                            "SKILLS" -> "Skills"
                            "ROOM" -> "Room"
                            "TIMEPASS" -> "Timepass"
                            else -> "Self-Study"
                        }
                    }
                    val rawImpact = obj.optString("impactType", "").trim().uppercase()
                    val resolvedImpact = if (rawImpact in VALID_IMPACT_TYPES) {
                        rawImpact
                    } else {
                        when (bucket.uppercase()) {
                            "SELF_STUDY", "SKILLS" -> "PRODUCTIVE"
                            "ROOM" -> "ESSENTIAL"
                            "TIMEPASS" -> "LEAK"
                            else -> "PRODUCTIVE"
                        }
                    }
                    val explicitDur = obj.optInt("durationMinutes", 0)
                    val resolvedDur = if (explicitDur > 0) {
                        explicitDur
                    } else {
                        com.example.domain.FocusLogic.computeDurationMinutes(sMin, eMin, isOvernight)
                    }
                    timeBlocksToInsert.add(
                        TimeBlockEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            startMinute = sMin,
                            endMinute = eMin,
                            title = obj.optString("title", "Focus Block").ifBlank { "Focus Block" },
                            bucket = bucket,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            categoryName = resolvedCat,
                            impactType = resolvedImpact,
                            isOvernight = isOvernight,
                            durationMinutes = resolvedDur,
                            note = obj.optString("note", "")
                        )
                    )
                }
            }

            val timeCategoriesToInsert = mutableListOf<TimeCategoryEntity>()
            val timeCategoriesKey = when {
                root.has("timeCategories") -> "timeCategories"
                root.has("time_categories") -> "time_categories"
                else -> null
            }
            if (timeCategoriesKey != null) {
                val array = root.getJSONArray(timeCategoriesKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val catName = obj.optString("name", "").trim()
                    if (catName.isNotEmpty()) {
                        val impact = obj.optString("impactType", "ESSENTIAL").uppercase().let {
                            if (it in VALID_IMPACT_TYPES) it else "ESSENTIAL"
                        }
                        timeCategoriesToInsert.add(
                            TimeCategoryEntity(
                                id = obj.optLong("id", 0L),
                                name = catName,
                                impactType = impact,
                                colorHex = obj.optString("colorHex", "#3B82F6").ifBlank { "#3B82F6" },
                                isDefault = obj.optBoolean("isDefault", false),
                                isHidden = obj.optBoolean("isHidden", false),
                                sortOrder = obj.optInt("sortOrder", i)
                            )
                        )
                    }
                }
            }

            val jarvisMemoriesToInsert = mutableListOf<JarvisMemoryEntity>()
            val jarvisMemoriesKey = when {
                root.has("jarvisMemories") -> "jarvisMemories"
                root.has("jarvis_memories") -> "jarvis_memories"
                else -> null
            }
            if (jarvisMemoriesKey != null) {
                val array = root.getJSONArray(jarvisMemoriesKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val text = obj.optString("content", "").trim()
                    if (text.isNotEmpty()) {
                        jarvisMemoriesToInsert.add(
                            JarvisMemoryEntity(
                                id = obj.optLong("id", 0L),
                                category = obj.optString("category", "PREFERENCE").ifBlank { "PREFERENCE" },
                                content = text,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }

            // 19. Quick Notes (backward-compatible: missing in older snapshots defaults to empty)
            val quickNotesToInsert = mutableListOf<QuickNoteEntity>()
            val quickNotesKey = when {
                root.has("quick_notes") -> "quick_notes"
                root.has("quickNotes") -> "quickNotes"
                else -> null
            }
            if (quickNotesKey != null) {
                val array = root.getJSONArray(quickNotesKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    quickNotesToInsert.add(
                        QuickNoteEntity(
                            id = obj.optLong("id", 0L),
                            title = obj.optString("title", ""),
                            content = obj.optString("content", ""),
                            category = obj.optString("category", "General").ifBlank { "General" },
                            subjectCode = if (obj.isNull("subjectCode")) null else obj.optString("subjectCode").ifBlank { null },
                            isPinned = obj.optBoolean("isPinned", false),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            // 20. Custom Activities (backward-compatible: missing in older snapshots defaults to empty)
            val customActivitiesToInsert = mutableListOf<CustomActivityEntity>()
            val customActivitiesKey = when {
                root.has("custom_activities") -> "custom_activities"
                root.has("customActivities") -> "customActivities"
                else -> null
            }
            if (customActivitiesKey != null) {
                val array = root.getJSONArray(customActivitiesKey)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    customActivitiesToInsert.add(
                        CustomActivityEntity(
                            id = obj.optLong("id", 0L),
                            date = obj.getString("date"),
                            title = obj.getString("title"),
                            startTime = obj.optString("startTime", ""),
                            endTime = obj.optString("endTime", ""),
                            location = obj.optString("location", ""),
                            status = obj.optString("status", "attended").ifBlank { "attended" },
                            countsTowardsAttendance = obj.optBoolean("countsTowardsAttendance", false),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            // Read optional Schema v2 preferences before DB transaction
            val parsedStudyGoal = if (root.has("dailyStudyGoalMinutes") && !root.isNull("dailyStudyGoalMinutes")) {
                root.optInt("dailyStudyGoalMinutes", com.example.data.DataStoreManager.DEFAULT_DAILY_STUDY_GOAL_MINUTES)
            } else null
            val parsedRechargeBudget = if (root.has("dailyRechargeBudgetMinutes") && !root.isNull("dailyRechargeBudgetMinutes")) {
                root.optInt("dailyRechargeBudgetMinutes", com.example.data.DataStoreManager.DEFAULT_DAILY_RECHARGE_BUDGET_MINUTES)
            } else {
                com.example.data.DataStoreManager.DEFAULT_DAILY_RECHARGE_BUDGET_MINUTES
            }
            val parsedEodEnabled = if (root.has("eodReminderEnabled") && !root.isNull("eodReminderEnabled")) {
                root.optBoolean("eodReminderEnabled", com.example.data.DataStoreManager.DEFAULT_EOD_REMINDER_ENABLED)
            } else null
            val parsedEodTime = if (root.has("eodReminderTime") && !root.isNull("eodReminderTime")) {
                root.optString("eodReminderTime", com.example.data.DataStoreManager.DEFAULT_EOD_REMINDER_TIME)
            } else null

            // Atomically replace all Room tables inside a single transaction.
            db.withTransaction {
                clearAllDataInternal(preserveSemesters = false)

                if (semestersToInsert.isNotEmpty()) db.semesterDao().insertSemesters(semestersToInsert)
                ensureDefaultSemesterExistsInternal()

                if (subjectsToInsert.isNotEmpty()) db.subjectDao().insertSubjects(subjectsToInsert)
                if (slotsToInsert.isNotEmpty()) db.timetableSlotDao().insertSlots(slotsToInsert)
                if (logsToInsert.isNotEmpty()) db.attendanceLogDao().insertLogs(logsToInsert)
                if (assessmentsToInsert.isNotEmpty()) db.assessmentDao().insertAssessments(assessmentsToInsert)
                statusesToInsert.forEach { db.dailyDayStatusDao().insertOrUpdate(it) }
                if (holidaysToInsert.isNotEmpty()) db.holidayRangeDao().insertHolidayRanges(holidaysToInsert)
                leavesToInsert.forEach { db.medicalLeaveDao().insertMedicalLeave(it) }
                if (tasksToInsert.isNotEmpty()) db.academicTaskDao().insertTasks(tasksToInsert)
                if (todosToInsert.isNotEmpty()) db.todoDao().insertTodoTasks(todosToInsert)
                if (extraSlotsToInsert.isNotEmpty()) db.extraSlotDao().insertExtraSlots(extraSlotsToInsert)
                if (overridesToInsert.isNotEmpty()) db.rescheduleOverrideDao().insertOverrides(overridesToInsert)
                if (testsToInsert.isNotEmpty()) db.testRecordDao().insertTestRecords(testsToInsert)
                if (examsToInsert.isNotEmpty()) db.examDao().insertExams(examsToInsert)
                if (habitsToInsert.isNotEmpty()) db.habitDao().insertHabits(habitsToInsert)
                if (habitLogsToInsert.isNotEmpty()) db.habitLogDao().insertHabitLogs(habitLogsToInsert)
                if (timeLogsToInsert.isNotEmpty()) db.timeLogDao().insertTimeLogs(timeLogsToInsert)
                if (timeBlocksToInsert.isNotEmpty()) db.timeBlockDao().insertTimeBlocks(timeBlocksToInsert)
                if (timeCategoriesToInsert.isNotEmpty()) db.timeCategoryDao().insertCategories(timeCategoriesToInsert)
                ensureDefaultTimeCategoriesExistInternal()
                if (jarvisMemoriesToInsert.isNotEmpty()) db.jarvisMemoryDao().insertMemories(jarvisMemoriesToInsert)
                if (quickNotesToInsert.isNotEmpty()) db.quickNoteDao().insertNotes(quickNotesToInsert)
                if (customActivitiesToInsert.isNotEmpty()) db.customActivityDao().insertActivities(customActivitiesToInsert)
            }

            // Apply Schema v2 preferences only after the Room transaction succeeds.
            val ctx = context
            if (ctx != null) {
                val ds = com.example.data.DataStoreManager(ctx)
                if (parsedStudyGoal != null) ds.setDailyStudyGoalMinutes(parsedStudyGoal)
                ds.setDailyRechargeBudgetMinutes(parsedRechargeBudget)
                if (parsedEodEnabled != null) ds.setEodReminderEnabled(parsedEodEnabled)
                if (parsedEodTime != null) ds.setEodReminderTime(parsedEodTime)

                val restoredEnabled = ds.getEodReminderEnabledDirect()
                val restoredTime = ds.getEodReminderTimeDirect()
                if (restoredEnabled) {
                    com.example.notification.NotificationHelper.scheduleDailyEodCheckIn(ctx, restoredTime)
                } else {
                    com.example.notification.NotificationHelper.cancelDailyEodCheckIn(ctx)
                }
            }

            triggerSilentAutoBackup(enqueueCloudSync = triggerCloudSync)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Backup import failed; database unchanged", e)
            false
        }
    }

    suspend fun getDailyRechargeBudgetMinutesDirect(): Int = withContext(Dispatchers.IO) {
        val ctx = context
        if (ctx != null) {
            com.example.data.DataStoreManager(ctx).getDailyRechargeBudgetMinutesDirect()
        } else {
            com.example.data.DataStoreManager.DEFAULT_DAILY_RECHARGE_BUDGET_MINUTES
        }
    }

    suspend fun clearAttendanceLogs() = withContext(Dispatchers.IO) {
        db.attendanceLogDao().deleteAllLogs()
        db.dailyDayStatusDao().deleteAllDayStatuses()
        triggerSilentAutoBackup()
    }
}
