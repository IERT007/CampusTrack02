package com.example.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cloud.SupabaseSyncManager
import com.example.data.DataStoreManager
import com.example.data.SupabaseSession
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.CampusRepository
import com.example.jarvis.*
import com.example.update.OtaCheckResult
import com.example.update.OtaUpdateManager
import com.example.update.ReleaseInfo
import java.util.UUID
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

data class SubjectAttendanceStats(
    val subject: SubjectEntity,
    val attended: Int,
    val totalConducted: Int,
    val facultyCancelled: Int,
    val collegeOff: Int,
    val proxyCount: Int,
    val percentage: Double,
    val bunksAvailable: Int,
    val classesNeeded: Int,
    val bunked: Int = max(0, totalConducted - attended)
)

data class GlobalAttendanceSummary(
    val totalAttended: Int,
    val totalConducted: Int,
    val totalFacultyCancelled: Int,
    val totalCollegeOff: Int,
    val totalProxy: Int,
    val overallPercentage: Double,
    val atRiskSubjectCount: Int,
    val criticalSubjectCount: Int
)

data class SlotDisplayItem(
    val slot: TimetableSlotEntity,
    val subject: SubjectEntity?,
    val currentLog: AttendanceLogEntity?,
    val isOngoing: Boolean,
    val isRescheduled: Boolean = false,
    val originalTime: String? = null,
    val isDateSpecificExtra: Boolean = false,
    val extraSlotId: Long? = null
)

data class CiaAssessmentBreakdown(
    val attendanceScore: Double, // max 10
    val sessionalsScore: Double, // max 20
    val classTestsScore: Double, // max 10
    val practicalWorkshopScore: Double, // max 10
    val totalInternalScore: Double // max 50
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: CampusRepository
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val prefs = application.getSharedPreferences("caliper_settings", android.content.Context.MODE_PRIVATE)
    private val dataStoreManager = DataStoreManager(application)
    private val supabaseSyncManager = SupabaseSyncManager(application, dataStoreManager)
    private val otaUpdateManager = OtaUpdateManager(application, dataStoreManager)
    private val jarvisVaultStore = JarvisVaultStore(application)
    private val jarvisLlmClient = JarvisLlmClient()
    private val jarvisVoiceEngine = JarvisVoiceEngine(application)
    private val jarvisAgentRepository: JarvisAgentRepository

    private val _selectedDate = MutableStateFlow(LocalDate.now().format(dateFormatter))
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    private val _hasAutoVault = MutableStateFlow(false)
    val hasAutoVault: StateFlow<Boolean> = _hasAutoVault.asStateFlow()

    private val _isAudioEnabled = MutableStateFlow(prefs.getBoolean("audio_effects_enabled", true))
    val isAudioEnabled: StateFlow<Boolean> = _isAudioEnabled.asStateFlow()

    private val _isHapticsEnabled = MutableStateFlow(prefs.getBoolean("haptic_feedback_enabled", true))
    val isHapticsEnabled: StateFlow<Boolean> = _isHapticsEnabled.asStateFlow()

    private val _is24HourFormat = MutableStateFlow(prefs.getBoolean("time_format_24h", false))
    val is24HourFormat: StateFlow<Boolean> = _is24HourFormat.asStateFlow()

    private val _isMonochromeMode = MutableStateFlow(prefs.getBoolean("is_monochrome_mode", false))
    val isMonochromeMode: StateFlow<Boolean> = _isMonochromeMode.asStateFlow()

    private val _selectedTheme = MutableStateFlow(prefs.getString("selected_theme", "Normal") ?: "Normal")
    val selectedTheme: StateFlow<String> = _selectedTheme.asStateFlow()

    private val _themePreset = MutableStateFlow(
        prefs.getString("theme_preset_key", DataStoreManager.DEFAULT_THEME_PRESET)
            ?: DataStoreManager.DEFAULT_THEME_PRESET
    )
    val themePreset: StateFlow<String> = _themePreset.asStateFlow()

    private val _themeMode = MutableStateFlow(
        prefs.getString("theme_mode_key", DataStoreManager.DEFAULT_THEME_MODE)
            ?: DataStoreManager.DEFAULT_THEME_MODE
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    // --- v2.3.0 / v2.4.3 Daily Study Goal, Daily Recharge Budget & End-of-Day Check-In StateFlows ---
    val dailyStudyGoalMinutes: StateFlow<Int> = dataStoreManager.dailyStudyGoalMinutesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataStoreManager.DEFAULT_DAILY_STUDY_GOAL_MINUTES)

    val dailyRechargeBudgetMinutes: StateFlow<Int> = dataStoreManager.dailyRechargeBudgetMinutesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataStoreManager.DEFAULT_DAILY_RECHARGE_BUDGET_MINUTES)

    val eodReminderEnabled: StateFlow<Boolean> = dataStoreManager.eodReminderEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataStoreManager.DEFAULT_EOD_REMINDER_ENABLED)

    val eodReminderTime: StateFlow<String> = dataStoreManager.eodReminderTimeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataStoreManager.DEFAULT_EOD_REMINDER_TIME)

    // --- Supabase Cloud Sync UI State ---
    val isSupabaseConfigured: Boolean = supabaseSyncManager.isConfigured()

    val supabaseSession: StateFlow<SupabaseSession?> = dataStoreManager.supabaseSessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val cloudLastSyncedAt: StateFlow<String> = dataStoreManager.supabaseLastSyncedAtFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _cloudSyncBusy = MutableStateFlow(false)
    val cloudSyncBusy: StateFlow<Boolean> = _cloudSyncBusy.asStateFlow()

    private val _cloudSyncStatusMessage = MutableStateFlow<String?>(null)
    val cloudSyncStatusMessage: StateFlow<String?> = _cloudSyncStatusMessage.asStateFlow()

    // --- GitHub Releases OTA Updater UI State ---
    private val _availableUpdate = MutableStateFlow<ReleaseInfo?>(null)
    val availableUpdate: StateFlow<ReleaseInfo?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    private val _updateDownloadProgress = MutableStateFlow(0f)
    val updateDownloadProgress: StateFlow<Float> = _updateDownloadProgress.asStateFlow()

    private val _updateStatusMessage = MutableStateFlow<String?>(null)
    val updateStatusMessage: StateFlow<String?> = _updateStatusMessage.asStateFlow()

    private val _semesterStartDate = MutableStateFlow(prefs.getString("semester_start_date", DataStoreManager.DEFAULT_START_DATE) ?: DataStoreManager.DEFAULT_START_DATE)
    val semesterStartDate: StateFlow<String> = _semesterStartDate.asStateFlow()

    private val _semesterEndDate = MutableStateFlow(prefs.getString("semester_end_date", DataStoreManager.DEFAULT_END_DATE) ?: DataStoreManager.DEFAULT_END_DATE)
    val semesterEndDate: StateFlow<String> = _semesterEndDate.asStateFlow()

    init {
        val db = AppDatabase.getDatabase(application)
        repository = CampusRepository(application, db)
        jarvisAgentRepository = JarvisAgentRepository(db, repository, jarvisLlmClient)
        _hasAutoVault.value = repository.hasAutoVault()
        com.example.audio.CaliperSoundManager.init(application)
        com.example.audio.CaliperSoundManager.isAudioEnabled = _isAudioEnabled.value
        com.example.audio.CaliperHapticManager.isHapticsEnabled = _isHapticsEnabled.value
        com.example.notification.NotificationHelper.createNotificationChannels(application)
        com.example.notification.NotificationHelper.scheduleDailyMorningBriefing(application)

        viewModelScope.launch {
            repository.checkAndInitializeDefaultData()
        }
        viewModelScope.launch {
            repository.activeSemester.collect { activeSem ->
                if (activeSem != null) {
                    if (_semesterStartDate.value != activeSem.startDate) {
                        _semesterStartDate.value = activeSem.startDate
                    }
                    if (_semesterEndDate.value != activeSem.endDate) {
                        _semesterEndDate.value = activeSem.endDate
                    }
                }
            }
        }
        viewModelScope.launch {
            dataStoreManager.themePresetFlow.collect { presetKey ->
                if (_themePreset.value != presetKey) {
                    _themePreset.value = presetKey
                    prefs.edit().putString("theme_preset_key", presetKey).apply()
                    _isMonochromeMode.value = (presetKey == "pure_monochrome")
                }
            }
        }
        viewModelScope.launch {
            dataStoreManager.themeModeFlow.collect { modeKey ->
                if (_themeMode.value != modeKey) {
                    _themeMode.value = modeKey
                    prefs.edit().putString("theme_mode_key", modeKey).apply()
                }
            }
        }
        // Sync End-of-Day Check-In alarm with persisted preference
        viewModelScope.launch {
            val enabled = dataStoreManager.getEodReminderEnabledDirect()
            val time = dataStoreManager.getEodReminderTimeDirect()
            if (enabled) {
                com.example.notification.NotificationHelper.scheduleDailyEodCheckIn(application, time)
            } else {
                com.example.notification.NotificationHelper.cancelDailyEodCheckIn(application)
            }
        }
        // Throttled 12-hour OTA update check on app launch
        checkForUpdates(force = false)
    }

    // --- Multi-Semester StateFlows ---
    val semesters: StateFlow<List<SemesterEntity>> = repository.allSemesters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeSemester: StateFlow<SemesterEntity?> = repository.activeSemester
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeSemesterId: StateFlow<Long> = activeSemester
        .map { it?.id ?: 1L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1L)

    val isActiveSemesterArchived: StateFlow<Boolean> = activeSemester
        .map { it?.isArchived == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // --- Semester-Scoped Core Flows (Today, Safe-Zone, Audit, To-Do automatically scope to active semester) ---
    val subjects: StateFlow<List<SubjectEntity>> = combine(
        repository.allSubjects,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val slots: StateFlow<List<TimetableSlotEntity>> = combine(
        repository.allSlots,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val extraSlots: StateFlow<List<ExtraSlotEntity>> = combine(
        repository.allExtraSlots,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rescheduleOverrides: StateFlow<List<RescheduleOverrideEntity>> = combine(
        repository.allOverrides,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<AttendanceLogEntity>> = combine(
        repository.allLogs,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val assessments: StateFlow<List<AssessmentEntity>> = combine(
        repository.allAssessments,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todoTasks: StateFlow<List<TodoTaskEntity>> = combine(
        repository.allTodoTasks,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exams: StateFlow<List<ExamEntity>> = combine(
        repository.allExams,
        activeSemesterId
    ) { list, semId ->
        list.filter { it.semesterId == semId }.sortedWith(compareBy({ it.date }, { it.startTime }))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentDayExams: StateFlow<List<ExamEntity>> = combine(
        selectedDate,
        exams
    ) { dateStr, examList ->
        examList.filter { it.date == dateStr }.sortedBy { it.startTime }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dayStatuses: StateFlow<List<DailyDayStatusEntity>> = repository.allDayStatuses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val medicalLeaves: StateFlow<List<MedicalLeaveEntity>> = repository.allMedicalLeaves
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val holidayRanges: StateFlow<List<HolidayRangeEntity>> = repository.allHolidayRanges
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<AcademicTaskEntity>> = repository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<QuickNoteEntity>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habits: StateFlow<List<HabitEntity>> = repository.allHabits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habitLogs: StateFlow<List<HabitLogEntity>> = repository.allHabitLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timeLogs: StateFlow<List<TimeLogEntity>> = repository.allTimeLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timeBlocks: StateFlow<List<TimeBlockEntity>> = repository.allTimeBlocks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timeCategories: StateFlow<List<TimeCategoryEntity>> = repository.allTimeCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.domain.FocusLogic.defaultTimeCategories())

    val selectedDateTimeSummary: StateFlow<com.example.domain.DailyTimeSummary> = combine(
        combine(selectedDate, logs, slots) { d, l, s -> Triple(d, l, s) },
        combine(extraSlots, rescheduleOverrides, timeBlocks) { e, o, tb -> Triple(e, o, tb) },
        dailyRechargeBudgetMinutes
    ) { first, second, rechargeBudget ->
        val (dateStr, logList, slotList) = first
        val (extraList, overrideList, blockList) = second
        com.example.domain.FocusLogic.buildDailyTimeSummaryFromBlocks(
            dateStr = dateStr,
            logs = logList,
            regularSlots = slotList,
            extraSlots = extraList,
            overrides = overrideList,
            timeBlocks = blockList,
            dailyRechargeBudgetMinutes = rechargeBudget
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.domain.DailyTimeSummary(
            date = LocalDate.now().format(dateFormatter),
            collegeMinutes = 0,
            selfStudyMinutes = 0,
            skillsMinutes = 0,
            roomMinutes = 0,
            timepassMinutes = 0
        )
    )

    private fun guardWritable(): Boolean {
        if (isActiveSemesterArchived.value) {
            Toast.makeText(
                getApplication(),
                "Archived semester is Read-Only. Unarchive in Settings to edit.",
                Toast.LENGTH_SHORT
            ).show()
            com.example.audio.CaliperSoundManager.playAlert()
            return false
        }
        return true
    }

    // --- Multi-Semester Profile Actions ---
    fun createSemester(name: String, startDate: String, endDate: String, activate: Boolean = true) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createSemester(name = name, startDate = startDate, endDate = endDate, activate = activate)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun switchActiveSemester(semesterId: Long) {
        viewModelScope.launch {
            repository.switchActiveSemester(semesterId)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setSemesterArchived(semesterId: Long, isArchived: Boolean) {
        viewModelScope.launch {
            repository.setSemesterArchived(semesterId, isArchived)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setSemesterDates(startDate: String, endDate: String) {
        if (!guardWritable()) return
        _semesterStartDate.value = startDate
        _semesterEndDate.value = endDate
        prefs.edit()
            .putString("semester_start_date", startDate)
            .putString("semester_end_date", endDate)
            .apply()
        viewModelScope.launch {
            dataStoreManager.setSemesterDates(startDate, endDate)
            repository.updateSemesterDates(activeSemesterId.value, startDate, endDate)
        }
    }

    // --- Supabase Cloud Sync Actions ---
    fun signInCloud(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _cloudSyncBusy.value = true
            _cloudSyncStatusMessage.value = "Signing in..."
            val result = supabaseSyncManager.signIn(email, password)
            _cloudSyncBusy.value = false
            result.fold(
                onSuccess = { msg ->
                    _cloudSyncStatusMessage.value = msg
                    onResult(true, msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Sign in failed"
                    _cloudSyncStatusMessage.value = msg
                    onResult(false, msg)
                }
            )
        }
    }

    fun signUpCloud(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _cloudSyncBusy.value = true
            _cloudSyncStatusMessage.value = "Creating account..."
            val result = supabaseSyncManager.signUp(email, password)
            _cloudSyncBusy.value = false
            result.fold(
                onSuccess = { msg ->
                    _cloudSyncStatusMessage.value = msg
                    onResult(true, msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Sign up failed"
                    _cloudSyncStatusMessage.value = msg
                    onResult(false, msg)
                }
            )
        }
    }

    fun signOutCloud(onResult: () -> Unit = {}) {
        viewModelScope.launch {
            _cloudSyncBusy.value = true
            supabaseSyncManager.signOut()
            _cloudSyncBusy.value = false
            _cloudSyncStatusMessage.value = "Signed out from Supabase Cloud"
            onResult()
        }
    }

    fun syncNowCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _cloudSyncBusy.value = true
            _cloudSyncStatusMessage.value = "Uploading backup..."
            val result = supabaseSyncManager.pushBackupToCloud(repository)
            _cloudSyncBusy.value = false
            result.fold(
                onSuccess = {
                    val msg = "Synced to cloud"
                    _cloudSyncStatusMessage.value = msg
                    onResult(true, msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Sync failed"
                    _cloudSyncStatusMessage.value = msg
                    onResult(false, msg)
                }
            )
        }
    }

    fun restoreFromCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _cloudSyncBusy.value = true
            _cloudSyncStatusMessage.value = "Downloading backup..."
            val result = supabaseSyncManager.restoreBackupFromCloud(repository)
            _cloudSyncBusy.value = false
            result.fold(
                onSuccess = {
                    val msg = "Restored from cloud"
                    _cloudSyncStatusMessage.value = msg
                    onResult(true, msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Restore failed"
                    _cloudSyncStatusMessage.value = msg
                    onResult(false, msg)
                }
            )
        }
    }

    // --- GitHub Releases OTA Updater Actions ---
    fun checkForUpdates(force: Boolean = false, onFeedback: ((String) -> Unit)? = null) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            if (force) _updateStatusMessage.value = "Checking GitHub Releases..."
            when (val result = otaUpdateManager.checkForUpdate(force = force)) {
                is OtaCheckResult.UpdateAvailable -> {
                    _availableUpdate.value = result.release
                    val msg = "Update v${result.release.versionName} is available!"
                    _updateStatusMessage.value = msg
                    onFeedback?.invoke(msg)
                }
                is OtaCheckResult.UpToDate -> {
                    if (force) {
                        val msg = "You're up to date (v${result.currentVersion})"
                        _updateStatusMessage.value = msg
                        onFeedback?.invoke(msg)
                    }
                }
                is OtaCheckResult.Throttled -> {
                    // Silent skip during 12-hour window
                }
                is OtaCheckResult.Error -> {
                    if (force) {
                        _updateStatusMessage.value = result.message
                        onFeedback?.invoke(result.message)
                    }
                }
            }
            _isCheckingUpdate.value = false
        }
    }

    fun downloadAndInstallUpdate(onError: (String) -> Unit = {}) {
        val release = _availableUpdate.value ?: return
        if (_isDownloadingUpdate.value) return
        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            _updateDownloadProgress.value = 0f
            _updateStatusMessage.value = "Downloading v${release.versionName}..."
            val downloadResult = otaUpdateManager.downloadApk(release.apkDownloadUrl) { progress ->
                _updateDownloadProgress.value = progress
            }
            _isDownloadingUpdate.value = false

            downloadResult.fold(
                onSuccess = { apkFile ->
                    _updateStatusMessage.value = "Launching Android installer..."
                    val installResult = otaUpdateManager.launchApkInstaller(apkFile)
                    installResult.onFailure { err ->
                        val msg = err.message ?: "Unable to open installer"
                        _updateStatusMessage.value = msg
                        onError(msg)
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: "APK download failed"
                    _updateStatusMessage.value = msg
                    onError(msg)
                }
            )
        }
    }

    fun dismissUpdateDialog() {
        if (!_isDownloadingUpdate.value) {
            _availableUpdate.value = null
        }
    }

    val testRecords: StateFlow<List<TestRecordEntity>> = repository.allTestRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val currentDayActivities: StateFlow<List<CustomActivityEntity>> = selectedDate.flatMapLatest { dateStr ->
        repository.getActivitiesForDate(dateStr)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Current holiday if selected date falls into a declared holiday / institutional off range
    val currentHoliday: StateFlow<HolidayRangeEntity?> = combine(
        selectedDate,
        holidayRanges
    ) { dateStr, holidays ->
        holidays.find { dateStr >= it.startDate && dateStr <= it.endDate }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Per-subject detailed attendance statistics with the strict mathematical formulas
    val subjectStats: StateFlow<List<SubjectAttendanceStats>> = combine(
        subjects,
        logs
    ) { subjectList, logList ->
        subjectList.map { subject ->
            val subLogs = logList.filter { it.subjectId == subject.id }

            // Logs marked attended (including proxies)
            val logAttended = subLogs.count { it.status == "attended" }
            val proxyCount = subLogs.count { it.status == "attended" && it.isProxy }
            val logBunked = subLogs.count { it.status == "bunked" }
            val facultyCancelled = subLogs.count { it.status == "cancelled_by_faculty" }
            val collegeOff = subLogs.count { it.status == "college_off" }

            // Conducted classes = attended + bunked (strictly excluded: faculty cancelled & college off)
            val baseConducted = logAttended + logBunked

            // Total official = app logs + reconciled offsets
            val totalConducted = max(0, baseConducted + subject.reconciledTotalOffset)
            val attended = max(0, logAttended + subject.reconciledAttendedOffset)

            val percentage = if (totalConducted > 0) {
                (attended.toDouble() / totalConducted.toDouble()) * 100.0
            } else {
                100.0
            }

            // Predictive bunk / catch-up calculation per engineering specification:
            // If % >= 75: Bunks Available = floor((Attended - (0.75 * Total)) / 0.75)
            // If % < 75: Classes Needed = ceil(((0.75 * Total) - Attended) / 0.25)
            val bunksAvailable = if (percentage >= 75.0) {
                val safe = floor((attended.toDouble() - (0.75 * totalConducted.toDouble())) / 0.75).toInt()
                max(0, safe)
            } else {
                0
            }

            val classesNeeded = if (percentage < 75.0) {
                val needed = ceil(((0.75 * totalConducted.toDouble()) - attended.toDouble()) / 0.25).toInt()
                max(1, needed)
            } else {
                0
            }

            SubjectAttendanceStats(
                subject = subject,
                attended = attended,
                totalConducted = totalConducted,
                facultyCancelled = facultyCancelled,
                collegeOff = collegeOff,
                proxyCount = proxyCount,
                percentage = percentage,
                bunksAvailable = bunksAvailable,
                classesNeeded = classesNeeded
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Global summary across all subjects
    val globalSummary: StateFlow<GlobalAttendanceSummary> = subjectStats.map { statsList ->
        var totalAtt = 0
        var totalCond = 0
        var totalCan = 0
        var totalOff = 0
        var totalProxy = 0
        var atRisk = 0
        var critical = 0

        for (stat in statsList) {
            totalAtt += stat.attended
            totalCond += stat.totalConducted
            totalCan += stat.facultyCancelled
            totalOff += stat.collegeOff
            totalProxy += stat.proxyCount
            if (stat.percentage < 65.0) {
                critical++
            } else if (stat.percentage < 75.0) {
                atRisk++
            }
        }

        val overallPct = if (totalCond > 0) {
            (totalAtt.toDouble() / totalCond.toDouble()) * 100.0
        } else {
            100.0
        }

        GlobalAttendanceSummary(
            totalAttended = totalAtt,
            totalConducted = totalCond,
            totalFacultyCancelled = totalCan,
            totalCollegeOff = totalOff,
            totalProxy = totalProxy,
            overallPercentage = overallPct,
            atRiskSubjectCount = atRisk,
            criticalSubjectCount = critical
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        GlobalAttendanceSummary(0, 0, 0, 0, 0, 100.0, 0, 0)
    )

    // Consecutive collegiate attendance days streak (days attended without bunks)
    val collegeStreak: StateFlow<Int> = combine(
        logs,
        dayStatuses,
        slots,
        holidayRanges
    ) { logList, statusList, slotList, holidayList ->
        calculateAttendanceStreak(logList, statusList, slotList, holidayList)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private fun calculateAttendanceStreak(
        logList: List<AttendanceLogEntity>,
        statusList: List<DailyDayStatusEntity>,
        slotList: List<TimetableSlotEntity>,
        holidayList: List<HolidayRangeEntity>
    ): Int {
        val today = LocalDate.now()
        var streak = 0
        var checkDate = today
        val todayStr = today.format(dateFormatter)
        val todayLogs = logList.filter { it.date == todayStr }

        if (todayLogs.any { it.status == "bunked" }) {
            return 0
        }
        if (todayLogs.any { it.status == "attended" } && !todayLogs.any { it.status == "bunked" }) {
            streak++
            checkDate = checkDate.minusDays(1)
        } else {
            checkDate = checkDate.minusDays(1)
        }

        for (i in 1..90) {
            val dateStr = checkDate.format(dateFormatter)
            val dayOfWeek = checkDate.dayOfWeek.value // 1=Mon..7=Sun

            val isSunday = (dayOfWeek == 7)
            val isHoliday = holidayList.any { h -> dateStr >= h.startDate && dateStr <= h.endDate }
            val dayStatus = statusList.find { it.date == dateStr }
            val isExplicitOff = (dayStatus?.leaveCategory in listOf("college_holiday", "strike"))

            if (isSunday || isHoliday || isExplicitOff) {
                checkDate = checkDate.minusDays(1)
                continue
            }

            val dayLogs = logList.filter { it.date == dateStr }
            val daySlots = slotList.filter { it.dayOfWeek == dayOfWeek && it.isEffectiveOn(dateStr) }

            if (daySlots.isEmpty() && dayLogs.isEmpty()) {
                checkDate = checkDate.minusDays(1)
                continue
            }

            if (dayLogs.isEmpty()) {
                break
            }

            val hasBunks = dayLogs.any { it.status == "bunked" } || (dayStatus?.leaveCategory == "mass_bunk")
            val hasAttended = dayLogs.any { it.status == "attended" }

            if (hasBunks) {
                break
            } else if (hasAttended) {
                streak++
                checkDate = checkDate.minusDays(1)
            } else {
                val allCancelled = dayLogs.all { it.status == "cancelled_by_faculty" || it.status == "college_off" }
                if (allCancelled) {
                    checkDate = checkDate.minusDays(1)
                    continue
                } else {
                    break
                }
            }
        }
        return streak
    }

    private val extraAndOverrides = combine(
        extraSlots,
        rescheduleOverrides,
        semesterStartDate,
        semesterEndDate,
        exams
    ) { extras, overrides, semStart, semEnd, examList ->
        Quintuple(extras, overrides, semStart, semEnd, examList)
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    // Today's display slots with strict semester bounds, Exam Day suppression, effective-dated filtering, live ongoing indicator, date-specific extra classes, and time shifts
    val currentDaySlots: StateFlow<List<SlotDisplayItem>> = combine(
        selectedDate,
        slots,
        subjects,
        logs,
        extraAndOverrides
    ) { dateStr, slotList, subList, logList, meta ->
        val (extraList, overrideList, semStart, semEnd, examList) = meta
        val localDate = try {
            LocalDate.parse(dateStr, dateFormatter)
        } catch (_: Exception) {
            LocalDate.now()
        }
        val dayOfWeek = localDate.dayOfWeek.value // 1..7

        val isToday = (dateStr == LocalDate.now().format(dateFormatter))
        val nowTime = LocalTime.now()
        val isOutsideSemester = (dateStr < semStart || dateStr > semEnd)
        val hasExamOnDate = examList.any { it.date == dateStr }

        val dayLogs = logList.filter { it.date == dateStr }

        // 1. Regular weekly slots (suppressed outside semester boundaries OR on scheduled Exam Days; filtered by effective date range)
        val regularItems = if (isOutsideSemester || hasExamOnDate) {
            emptyList()
        } else {
            slotList.filter { it.dayOfWeek == dayOfWeek && it.isEffectiveOn(dateStr) }.map { slot ->
                val sub = subList.find { it.id == slot.subjectId }
                val log = dayLogs.find { it.slotId == slot.id }

                val override = overrideList.find { it.slotId == slot.id && it.date == dateStr }
                val activeSlot = if (override != null) {
                    slot.copy(
                        startTime = override.newStartTime,
                        endTime = override.newEndTime,
                        roomNo = override.newRoomNo ?: slot.roomNo
                    )
                } else {
                    slot
                }

                var isOngoing = false
                if (isToday) {
                    try {
                        val sTime = LocalTime.parse(activeSlot.startTime)
                        val eTime = LocalTime.parse(activeSlot.endTime)
                        isOngoing = (nowTime.isAfter(sTime) || nowTime == sTime) && nowTime.isBefore(eTime)
                    } catch (_: Exception) {}
                }

                SlotDisplayItem(
                    slot = activeSlot,
                    subject = sub,
                    currentLog = log,
                    isOngoing = isOngoing,
                    isRescheduled = (override != null),
                    originalTime = if (override != null) "${slot.startTime} - ${slot.endTime}" else null,
                    isDateSpecificExtra = false,
                    extraSlotId = null
                )
            }
        }

        // 2. Strict Date-Locked Extra Classes for this exact ISO date
        val dateExtraItems = extraList.filter { it.date == dateStr }.map { extra ->
            val sub = subList.find { it.id == extra.subjectId }
            val syntheticSlotId = -extra.id
            val log = dayLogs.find { it.slotId == syntheticSlotId || (it.isExtraClass && it.subjectId == extra.subjectId && it.notes?.contains("extra_$syntheticSlotId") == true) }

            val syntheticSlot = TimetableSlotEntity(
                id = syntheticSlotId,
                dayOfWeek = dayOfWeek,
                startTime = extra.startTime,
                endTime = extra.endTime,
                roomNo = "${extra.roomNo} • ${extra.tag}",
                subjectId = extra.subjectId,
                semesterId = extra.semesterId
            )

            var isOngoing = false
            if (isToday) {
                try {
                    val sTime = LocalTime.parse(extra.startTime)
                    val eTime = LocalTime.parse(extra.endTime)
                    isOngoing = (nowTime.isAfter(sTime) || nowTime == sTime) && nowTime.isBefore(eTime)
                } catch (_: Exception) {}
            }

            SlotDisplayItem(
                slot = syntheticSlot,
                subject = sub,
                currentLog = log,
                isOngoing = isOngoing,
                isRescheduled = false,
                originalTime = null,
                isDateSpecificExtra = true,
                extraSlotId = extra.id
            )
        }

        (regularItems + dateExtraItems).sortedBy { it.slot.startTime }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todaySlots: StateFlow<List<SlotDisplayItem>> get() = currentDaySlots

    // Orphan extra-class attendance logs for the selected date (logs with isExtraClass=true and no matching active ExtraSlotEntity)
    val currentDayOrphanExtraLogs: StateFlow<List<Pair<AttendanceLogEntity, SubjectEntity?>>> = combine(
        selectedDate,
        subjects,
        logs,
        extraSlots,
        currentDaySlots
    ) { dateStr, subList, logList, extraList, activeDaySlots ->
        val dateExtraSlots = extraList.filter { it.date == dateStr }
        val activeRegularIds = activeDaySlots.filter { !it.isDateSpecificExtra }.map { it.slot.id }.toSet()
        repository.findOrphanExtraLogsForDate(
            date = dateStr,
            allLogs = logList,
            dateExtraSlots = dateExtraSlots,
            activeRegularSlotIds = activeRegularIds
        ).map { log ->
            val sub = subList.find { it.id == log.subjectId }
            Pair(log, sub)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Ad-hoc / extra classes for the selected date
    val currentDayExtraClasses: StateFlow<List<Pair<AttendanceLogEntity, SubjectEntity?>>> = combine(
        selectedDate,
        subjects,
        logs
    ) { dateStr, subList, logList ->
        logList.filter { it.date == dateStr && (it.isExtraClass || it.slotId == null) }
            .map { log ->
                val sub = subList.find { it.id == log.subjectId }
                Pair(log, sub)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Selected day's status (holiday / strike / mass bunk / normal)
    val selectedDayStatus: StateFlow<DailyDayStatusEntity?> = combine(
        selectedDate,
        dayStatuses
    ) { dateStr, statusList ->
        statusList.find { it.date == dateStr }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Continuous Internal Assessment (CIA) calculation
    val ciaBreakdown: StateFlow<CiaAssessmentBreakdown> = combine(
        globalSummary,
        assessments
    ) { summary, assessmentList ->
        // 1. Attendance component (10 Marks)
        val attScore = when {
            summary.overallPercentage >= 90.0 -> 10.0
            summary.overallPercentage >= 85.0 -> 8.5
            summary.overallPercentage >= 80.0 -> 7.0
            summary.overallPercentage >= 75.0 -> 5.0
            else -> 0.0
        }

        // 2. Sessionals component (20 Marks)
        val sessionalList = assessmentList.filter { it.type.startsWith("sessional") && it.obtainedMarks != null }
        val sessionalScore = if (sessionalList.isNotEmpty()) {
            val totalObtained = sessionalList.sumOf { it.obtainedMarks ?: 0.0 }
            val totalMax = sessionalList.sumOf { it.maxMarks }
            if (totalMax > 0) (totalObtained / totalMax) * 20.0 else 16.0
        } else {
            16.0
        }

        // 3. Class tests & assignments (10 Marks)
        val ctList = assessmentList.filter { (it.type == "ct" || it.type == "assignment") && it.obtainedMarks != null }
        val ctScore = if (ctList.isNotEmpty()) {
            val totalObt = ctList.sumOf { it.obtainedMarks ?: 0.0 }
            val totalMax = ctList.sumOf { it.maxMarks }
            if (totalMax > 0) (totalObt / totalMax) * 10.0 else 8.0
        } else {
            8.0
        }

        // 4. Practical / Workshop / Drawing (10 Marks)
        val practicalList = assessmentList.filter {
            (it.type == "drawing_sheet" || it.type == "workshop_job" || it.type.startsWith("viva"))
        }
        val practicalScore = if (practicalList.isNotEmpty()) {
            val evaluated = practicalList.filter { it.obtainedMarks != null }
            if (evaluated.isNotEmpty()) {
                val totalObt = evaluated.sumOf { it.obtainedMarks ?: 0.0 }
                val totalMax = evaluated.sumOf { it.maxMarks }
                (totalObt / totalMax) * 10.0
            } else {
                8.5
            }
        } else {
            8.5
        }

        val total = attScore + sessionalScore + ctScore + practicalScore

        CiaAssessmentBreakdown(
            attendanceScore = attScore,
            sessionalsScore = sessionalScore,
            classTestsScore = ctScore,
            practicalWorkshopScore = practicalScore,
            totalInternalScore = total
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        CiaAssessmentBreakdown(10.0, 16.0, 8.0, 8.5, 42.5)
    )

    // User actions
    fun setSelectedDate(date: String) {
        _selectedDate.value = date
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun stepDay(delta: Long) {
        val current = try {
            LocalDate.parse(_selectedDate.value, dateFormatter)
        } catch (_: Exception) {
            LocalDate.now()
        }
        _selectedDate.value = current.plusDays(delta).format(dateFormatter)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun resetToToday() {
        _selectedDate.value = LocalDate.now().format(dateFormatter)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setSlotAttendance(
        slotId: Long,
        subjectId: Long,
        status: String,
        isProxy: Boolean = false,
        isExtraClass: Boolean = false,
        notes: String? = null
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val isExtra = isExtraClass || slots.value.find { it.id == slotId }?.roomNo?.contains("Extra", ignoreCase = true) == true
            repository.setSlotAttendance(
                date = _selectedDate.value,
                slotId = slotId,
                subjectId = subjectId,
                status = status,
                isProxy = isProxy,
                isExtraClass = isExtra,
                notes = notes,
                semesterId = semId
            )
            when (status) {
                "attended" -> {
                    com.example.audio.CaliperSoundManager.playSuccess()
                    com.example.audio.CaliperHapticManager.successClick(getApplication())
                }
                "bunked" -> {
                    com.example.audio.CaliperSoundManager.playThud()
                    com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
                }
                else -> {
                    com.example.audio.CaliperSoundManager.playAlert()
                    com.example.audio.CaliperHapticManager.tick(getApplication())
                }
            }
        }
    }

    fun undoSlotAttendance(slotId: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteSlotAttendance(_selectedDate.value, slotId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteAttendanceLog(log: AttendanceLogEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteAttendanceLog(log)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
        }
    }

    fun deleteAttendanceLogById(logId: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteAttendanceLogById(logId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
        }
    }

    fun updateTimetableSlot(slot: TimetableSlotEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.updateTimetableSlot(slot.copy(semesterId = activeSemesterId.value))
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun deleteTimetableSlot(slotId: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteTimetableSlot(slotId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
        }
    }

    fun setAudioEnabled(enabled: Boolean) {
        _isAudioEnabled.value = enabled
        com.example.audio.CaliperSoundManager.isAudioEnabled = enabled
        prefs.edit().putBoolean("audio_effects_enabled", enabled).apply()
        if (enabled) com.example.audio.CaliperSoundManager.playSuccess()
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _isHapticsEnabled.value = enabled
        com.example.audio.CaliperHapticManager.isHapticsEnabled = enabled
        prefs.edit().putBoolean("haptic_feedback_enabled", enabled).apply()
        if (enabled) com.example.audio.CaliperHapticManager.successClick(getApplication())
    }

    fun set24HourFormat(enabled: Boolean) {
        _is24HourFormat.value = enabled
        prefs.edit().putBoolean("time_format_24h", enabled).apply()
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setSelectedTheme(theme: String) {
        _selectedTheme.value = theme
        prefs.edit().putString("selected_theme", theme).apply()
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setThemePreset(presetKey: String) {
        _themePreset.value = presetKey
        val isMono = (presetKey == "pure_monochrome")
        _isMonochromeMode.value = isMono
        _selectedTheme.value = presetKey
        prefs.edit()
            .putString("theme_preset_key", presetKey)
            .putBoolean("is_monochrome_mode", isMono)
            .putString("selected_theme", presetKey)
            .apply()
        viewModelScope.launch {
            dataStoreManager.setThemePreset(presetKey)
        }
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setThemeMode(modeKey: String) {
        _themeMode.value = modeKey
        prefs.edit().putString("theme_mode_key", modeKey).apply()
        viewModelScope.launch {
            dataStoreManager.setThemeMode(modeKey)
        }
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun markWholeDayPresent() {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val items = currentDaySlots.value
            val slotEntities = items.map { it.slot }
            repository.markWholeDayPresent(_selectedDate.value, slotEntities, semesterId = semId)
        }
    }

    fun markMassBunkOrOff(category: String) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val items = currentDaySlots.value
            val slotEntities = items.map { it.slot }
            repository.markMassBunkOrOff(_selectedDate.value, slotEntities, category, semesterId = semId)
        }
    }

    fun applyHolidayToCurrentDay(title: String) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val items = currentDaySlots.value
            val slotEntities = items.map { it.slot }
            repository.markMassBunkOrOff(_selectedDate.value, slotEntities, "college_holiday", semesterId = semId)
        }
    }

    fun logExtraClass(subjectId: Long, status: String, isProxy: Boolean, notes: String) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            repository.logAdHocExtraClass(_selectedDate.value, subjectId, status, isProxy, notes, semesterId = semId)
        }
    }

    fun reconcileSubject(subjectId: Long, officialAttended: Int, officialTotal: Int) {
        if (!guardWritable()) return
        viewModelScope.launch {
            val currentStat = subjectStats.value.find { it.subject.id == subjectId }
            val currentAttended = currentStat?.attended ?: 0
            val currentTotal = currentStat?.totalConducted ?: 0
            repository.reconcileSubject(subjectId, officialAttended, officialTotal, currentAttended, currentTotal)
        }
    }

    fun saveSubject(subject: SubjectEntity) {
        if (!guardWritable()) return
        val scopedSubject = subject.copy(semesterId = activeSemesterId.value)
        viewModelScope.launch {
            if (scopedSubject.id == 0L) {
                repository.addSubject(scopedSubject)
            } else {
                repository.updateSubject(scopedSubject)
            }
        }
    }

    fun saveSlot(slot: TimetableSlotEntity) {
        if (!guardWritable()) return
        val scopedSlot = slot.copy(semesterId = activeSemesterId.value)
        viewModelScope.launch {
            if (scopedSlot.id == 0L) {
                repository.addTimetableSlot(scopedSlot)
            } else {
                repository.updateTimetableSlot(scopedSlot)
            }
        }
    }

    fun deleteSlot(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteTimetableSlotById(id)
        }
    }

    fun deleteSubject(subject: SubjectEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteSubject(subject)
        }
    }

    fun saveAssessment(assessment: AssessmentEntity) {
        if (!guardWritable()) return
        val scoped = assessment.copy(semesterId = activeSemesterId.value)
        viewModelScope.launch {
            if (scoped.id == 0L) {
                repository.addAssessment(scoped)
            } else {
                repository.updateAssessment(scoped)
            }
        }
    }

    fun updateAssessmentStatus(id: Long, newStatus: String) {
        if (!guardWritable()) return
        viewModelScope.launch {
            val current = assessments.value.find { it.id == id }
            if (current != null) {
                repository.updateAssessment(current.copy(status = newStatus))
            }
        }
    }

    fun deleteAssessment(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteAssessment(id)
        }
    }

    fun saveMedicalLeave(leave: MedicalLeaveEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            if (leave.id == 0L) {
                repository.addMedicalLeave(leave)
            } else {
                repository.updateMedicalLeave(leave)
            }
        }
    }

    fun deleteMedicalLeave(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteMedicalLeave(id)
        }
    }

    fun saveHolidayRange(range: HolidayRangeEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            if (range.id == 0L) {
                repository.addHolidayRange(range)
            } else {
                repository.updateHolidayRange(range)
            }
        }
    }

    fun deleteHolidayRange(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteHolidayRange(id)
        }
    }

    fun addTask(task: AcademicTaskEntity) = saveTask(task)

    fun saveTask(task: AcademicTaskEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            if (task.id == 0L) {
                repository.addTask(task)
            } else {
                repository.updateTask(task)
            }
        }
    }

    fun deleteTask(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteTask(id)
        }
    }

    fun toggleTaskCompleted(id: Long, completed: Boolean) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.toggleTaskCompleted(id, completed)
        }
    }

    // --- Smart Auto-Prioritized To-Do Actions ---
    fun addTodoTask(
        title: String,
        subjectId: Long?,
        dueDateTimeMillis: Long,
        category: String = "GENERAL",
        scheduledDate: String? = null,
        hasExplicitTime: Boolean = false,
        existingId: Long = 0L
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val trimmed = title.trim()
            if (trimmed.isNotEmpty()) {
                if (existingId == 0L) {
                    repository.addTodoTask(
                        TodoTaskEntity(
                            title = trimmed,
                            subjectId = subjectId,
                            dueDateTimeMillis = dueDateTimeMillis,
                            isCompleted = false,
                            createdAt = System.currentTimeMillis(),
                            semesterId = semId,
                            category = category,
                            scheduledDate = scheduledDate,
                            completedAt = null,
                            hasExplicitTime = hasExplicitTime
                        )
                    )
                } else {
                    val existing = todoTasks.value.find { it.id == existingId }
                    repository.updateTodoTask(
                        (existing ?: TodoTaskEntity(
                            id = existingId,
                            title = trimmed,
                            dueDateTimeMillis = dueDateTimeMillis,
                            semesterId = semId
                        )).copy(
                            title = trimmed,
                            subjectId = subjectId,
                            dueDateTimeMillis = dueDateTimeMillis,
                            category = category,
                            scheduledDate = scheduledDate,
                            hasExplicitTime = hasExplicitTime
                        )
                    )
                }
                com.example.audio.CaliperSoundManager.playSuccess()
                com.example.audio.CaliperHapticManager.tick(getApplication())
            }
        }
    }

    fun toggleTodoTaskCompleted(id: Long, completed: Boolean) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.toggleTodoTaskCompleted(id, completed)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteTodoTask(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteTodoTask(id)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    suspend fun exportBackupJson(): String {
        return repository.exportToJson()
    }

    fun exportBackupJson(onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val json = repository.exportToJson()
                onResult(json)
            } catch (_: Exception) {
                onResult(null)
            }
        }
    }

    fun exportBackupToFile(context: android.content.Context, uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val json = repository.exportToJson()
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(json.toByteArray())
                }
                onResult(true)
            } catch (_: Exception) {
                onResult(false)
            }
        }
    }

    fun importBackupFromFile(context: android.content.Context, uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val json = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    inputStream.bufferedReader().readText()
                }
                if (json != null) {
                    val success = repository.importFromJson(json)
                    onResult(success)
                } else {
                    onResult(false)
                }
            } catch (_: Exception) {
                onResult(false)
            }
        }
    }

    suspend fun importBackupJson(jsonString: String): Boolean {
        return repository.importFromJson(jsonString)
    }

    fun preloadDefaultIertData() {
        preloadDefaultData()
    }

    fun restoreFromAutoVault(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = repository.restoreFromAutoVault()
            _hasAutoVault.value = repository.hasAutoVault()
            onResult(success)
        }
    }

    fun scheduleAllLectureAlerts() {
        viewModelScope.launch {
            val allSlots = slots.value
            val allSubjects = subjects.value
            for (slot in allSlots) {
                val sub = allSubjects.find { it.id == slot.subjectId }
                com.example.notification.NotificationHelper.schedulePreLectureAlert(
                    context = getApplication(),
                    slotId = slot.id,
                    subjectName = sub?.name ?: "Lecture",
                    roomNo = slot.roomNo,
                    startTimeStr = slot.startTime,
                    dayOfWeek = slot.dayOfWeek
                )
            }
        }
    }

    fun scheduleAllDeadlineAlerts() {
        // Obsolete deadline alarm engine purged per engineering specification
    }

    fun preloadDefaultData() {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            repository.preloadDefaultIertData(semesterId = semId)
            scheduleAllLectureAlerts()
            scheduleAllDeadlineAlerts()
        }
    }

    fun clearAllData() {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.clearAllData(preserveSemesters = true)
        }
    }

    fun triggerAutoBackup() {
        viewModelScope.launch {
            repository.triggerSilentAutoBackup()
            _hasAutoVault.value = repository.hasAutoVault()
        }
    }

    fun clearAttendanceLogs() {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.clearAttendanceLogs()
        }
    }

    fun addNote(title: String, content: String, category: String = "General", subjectCode: String? = null) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.addNote(
                QuickNoteEntity(
                    title = title.trim(),
                    content = content.trim(),
                    category = category,
                    subjectCode = subjectCode?.ifBlank { null }
                )
            )
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun updateNote(note: QuickNoteEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.updateNote(note)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteNote(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteNote(id)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
        }
    }

    fun toggleNotePin(id: Long, currentPinned: Boolean) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.toggleNotePin(id, !currentPinned)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setMonochromeMode(enabled: Boolean) {
        _isMonochromeMode.value = enabled
        prefs.edit().putBoolean("is_monochrome_mode", enabled).apply()
        _selectedTheme.value = if (enabled) "Monochrome Dark" else "Normal"
        prefs.edit().putString("selected_theme", _selectedTheme.value).apply()
    }

    fun saveSlotTestRecord(
        subjectId: Long,
        date: String,
        slotId: Long?,
        testName: String,
        marksObtained: Double?,
        maxMarks: Double
    ) {
        if (!guardWritable()) return
        viewModelScope.launch {
            val record = TestRecordEntity(
                subjectId = subjectId,
                date = date,
                slotId = slotId,
                testName = testName,
                marksObtained = marksObtained,
                maxMarks = maxMarks
            )
            repository.saveTestRecord(record)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun updateTestRecordMarks(id: Long, marksObtained: Double?) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.updateTestRecordMarks(id, marksObtained)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun saveDateSpecificExtraSlot(
        date: String,
        subjectId: Long,
        startTime: String,
        endTime: String,
        roomNo: String,
        tag: String
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val insertedId = repository.addExtraSlot(
                ExtraSlotEntity(
                    date = date,
                    subjectId = subjectId,
                    startTime = startTime,
                    endTime = endTime,
                    roomNo = roomNo,
                    tag = tag,
                    semesterId = semId
                )
            )
            if (date == LocalDate.now().format(dateFormatter)) {
                val subName = subjects.value.find { it.id == subjectId }?.name ?: "Extra Class"
                com.example.notification.NotificationHelper.scheduleExactPreLectureForToday(
                    context = getApplication(),
                    slotId = -insertedId,
                    subjectName = subName,
                    roomNo = roomNo,
                    startTimeStr = startTime,
                    endTimeStr = endTime
                )
            }
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteDateSpecificExtraSlot(extraSlotId: Long, deleteAttendanceLog: Boolean = true) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteExtraSlotWithAttendanceOption(
                extraSlotId = extraSlotId,
                date = _selectedDate.value,
                deleteAttendanceLog = deleteAttendanceLog
            )
            com.example.notification.NotificationHelper.cancelPreLectureAlert(getApplication(), -extraSlotId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.bunkDoubleTap(getApplication())
        }
    }

    fun rescheduleSlotForDay(
        slotId: Long,
        date: String,
        newStartTime: String,
        newEndTime: String,
        newRoomNo: String? = null
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            repository.saveRescheduleOverride(
                RescheduleOverrideEntity(
                    slotId = slotId,
                    date = date,
                    newStartTime = newStartTime,
                    newEndTime = newEndTime,
                    newRoomNo = newRoomNo,
                    semesterId = semId
                )
            )
            if (date == LocalDate.now().format(dateFormatter)) {
                val slot = slots.value.find { it.id == slotId }
                val subName = slot?.let { s -> subjects.value.find { it.id == s.subjectId }?.name } ?: "Lecture"
                com.example.notification.NotificationHelper.scheduleExactPreLectureForToday(
                    context = getApplication(),
                    slotId = slotId,
                    subjectName = subName,
                    roomNo = newRoomNo ?: slot?.roomNo ?: "Room",
                    startTimeStr = newStartTime,
                    endTimeStr = newEndTime
                )
            }
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun revertSlotReschedule(slotId: Long, date: String) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteRescheduleOverride(slotId, date)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteTestRecord(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteTestRecord(id)
            com.example.audio.CaliperSoundManager.playPip()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun saveCustomActivity(
        date: String,
        title: String,
        startTime: String,
        endTime: String = "",
        location: String = "",
        countsTowardsAttendance: Boolean = false
    ) {
        if (!guardWritable()) return
        viewModelScope.launch {
            val act = CustomActivityEntity(
                date = date,
                title = title,
                startTime = startTime,
                endTime = endTime,
                location = location,
                status = "attended",
                countsTowardsAttendance = countsTowardsAttendance
            )
            repository.saveCustomActivity(act)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun deleteCustomActivity(id: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteCustomActivity(id)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteSubjectCascade(subject: SubjectEntity) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteSubjectCascade(subject)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    // --- Effective-Dated One-Tap Substitute Actions ---
    fun substituteSlotOnlyThisDay(
        originalSlot: TimetableSlotEntity,
        replacementSubject: SubjectEntity
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        val dateStr = _selectedDate.value
        viewModelScope.launch {
            repository.substituteSlotOnlyThisDay(
                date = dateStr,
                originalSlot = originalSlot,
                replacementSubject = replacementSubject,
                semesterId = semId
            )
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun substituteSlotThisDayOnward(
        originalSlot: TimetableSlotEntity,
        replacementSubject: SubjectEntity
    ) {
        if (!guardWritable()) return
        val semId = activeSemesterId.value
        val dateStr = _selectedDate.value
        viewModelScope.launch {
            repository.substituteSlotThisDayOnward(
                effectiveDate = dateStr,
                originalSlot = originalSlot,
                replacementSubject = replacementSubject,
                semesterId = semId
            )
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    // --- Semester Exam Mode Actions ---
    fun saveExam(
        date: String,
        subjectName: String,
        startTime: String,
        endTime: String,
        room: String,
        examType: String,
        existingId: Long = 0L
    ) {
        if (!guardWritable()) return
        if (subjectName.isBlank()) return
        val semId = activeSemesterId.value
        viewModelScope.launch {
            val entity = ExamEntity(
                id = existingId,
                date = date.trim(),
                subjectName = subjectName.trim(),
                startTime = startTime.trim().ifBlank { "09:30" },
                endTime = endTime.trim().ifBlank { "12:30" },
                room = room.trim().ifBlank { "Exam Hall" },
                examType = examType.trim().ifBlank { "End-Sem" },
                semesterId = semId
            )
            if (existingId == 0L) {
                repository.addExam(entity)
            } else {
                repository.updateExam(entity)
            }
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun deleteExam(examId: Long) {
        if (!guardWritable()) return
        viewModelScope.launch {
            repository.deleteExam(examId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    // --- Focus Module Actions (Habits & Chronological Time-Block Log) ---
    fun saveHabit(
        title: String,
        category: String,
        daysOfWeekCsv: String,
        isAlternateDay: Boolean,
        anchorDate: String = LocalDate.now().format(dateFormatter),
        existingId: Long = 0L,
        subjectId: Long? = null,
        reminderTimeMinutes: Int? = null
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val existing = if (existingId != 0L) habits.value.find { it.id == existingId } else null
            val entity = HabitEntity(
                id = existingId,
                title = trimmed,
                category = category.ifBlank { "GENERAL" },
                daysOfWeekCsv = daysOfWeekCsv.ifBlank { "1,2,3,4,5,6,7" },
                isAlternateDay = isAlternateDay,
                anchorDate = anchorDate.ifBlank { LocalDate.now().format(dateFormatter) },
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                isArchived = existing?.isArchived ?: false,
                subjectId = subjectId,
                reminderTimeMinutes = reminderTimeMinutes
            )
            if (existingId == 0L) {
                repository.addHabit(entity)
            } else {
                repository.updateHabit(entity)
            }
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun toggleHabitDone(
        habitId: Long,
        date: String,
        completed: Boolean,
        isBonus: Boolean = false
    ) {
        viewModelScope.launch {
            repository.setHabitCompletedForDate(
                habitId = habitId,
                date = date,
                completed = completed,
                isBonus = isBonus
            )
            if (completed) {
                com.example.audio.CaliperSoundManager.playSuccess()
                com.example.audio.CaliperHapticManager.successClick(getApplication())
            } else {
                com.example.audio.CaliperSoundManager.playSnap()
                com.example.audio.CaliperHapticManager.tick(getApplication())
            }
        }
    }

    fun shiftHabitAlternateCycleByOneDay(habit: HabitEntity) {
        viewModelScope.launch {
            val currentAnchor = runCatching {
                LocalDate.parse(habit.anchorDate, dateFormatter)
            }.getOrElse { LocalDate.now() }
            val shifted = currentAnchor.plusDays(1).format(dateFormatter)
            repository.updateHabitAnchorDate(habit.id, shifted)
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            repository.deleteHabit(habitId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun saveTimeBlock(
        date: String,
        startMinute: Int,
        endMinute: Int,
        title: String,
        bucket: String = "SELF_STUDY",
        existingId: Long = 0L,
        categoryName: String = "",
        impactType: String = "",
        isOvernight: Boolean = false,
        note: String = ""
    ) {
        val cleanStart = startMinute.coerceIn(0, 1439)
        val cleanEnd = endMinute.coerceIn(0, 1440)
        val effectiveOvernight = isOvernight && cleanStart > cleanEnd
        val computedDur = com.example.domain.FocusLogic.computeDurationMinutes(cleanStart, cleanEnd, effectiveOvernight)
        if (computedDur <= 0) return

        val resolvedImpact = com.example.domain.TimeImpactType.fromKey(impactType)
            ?: when (bucket.uppercase()) {
                "SELF_STUDY", "SKILLS" -> com.example.domain.TimeImpactType.PRODUCTIVE
                "ROOM" -> com.example.domain.TimeImpactType.ESSENTIAL
                "TIMEPASS" -> com.example.domain.TimeImpactType.LEAK
                else -> com.example.domain.TimeImpactType.PRODUCTIVE
            }
        val resolvedCategory = categoryName.trim().ifBlank {
            when (bucket.uppercase()) {
                "SELF_STUDY" -> "Self-Study"
                "SKILLS" -> "Skills"
                "ROOM" -> "Room"
                "TIMEPASS" -> "Timepass"
                else -> "Self-Study"
            }
        }
        val legacyBucket = com.example.domain.FocusLogic.legacyBucketFor(resolvedCategory, resolvedImpact)
        val cleanTitle = title.trim().ifBlank { resolvedCategory }
        val cleanNote = note.trim()

        viewModelScope.launch {
            val existing = if (existingId != 0L) timeBlocks.value.find { it.id == existingId } else null
            val entity = TimeBlockEntity(
                id = existingId,
                date = date,
                startMinute = cleanStart,
                endMinute = cleanEnd,
                title = cleanTitle,
                bucket = legacyBucket,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                categoryName = resolvedCategory,
                impactType = resolvedImpact.key,
                isOvernight = effectiveOvernight,
                durationMinutes = computedDur,
                note = cleanNote
            )
            if (existingId == 0L) {
                repository.addTimeBlock(entity)
            } else {
                repository.updateTimeBlock(entity)
            }
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun deleteTimeBlock(blockId: Long) {
        viewModelScope.launch {
            repository.deleteTimeBlock(blockId)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun addTimeCategory(
        name: String,
        impactType: String,
        colorHex: String,
        onCreated: ((TimeCategoryEntity) -> Unit)? = null
    ) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val created = repository.addTimeCategory(clean, impactType, colorHex)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.tick(getApplication())
            onCreated?.invoke(created)
        }
    }

    fun updateTimeCategory(category: TimeCategoryEntity) {
        if (category.name.isBlank()) return
        viewModelScope.launch {
            repository.updateTimeCategory(category.copy(name = category.name.trim()))
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun hideOrDeleteTimeCategory(category: TimeCategoryEntity) {
        viewModelScope.launch {
            if (category.isDefault) {
                repository.setTimeCategoryHidden(category.id, true)
            } else {
                repository.deleteTimeCategory(category.id)
            }
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun adjustTimeLog(
        date: String,
        bucket: String,
        deltaMinutes: Int
    ) {
        viewModelScope.launch {
            repository.adjustTimeLogMinutes(
                date = date,
                bucket = bucket,
                deltaMinutes = deltaMinutes
            )
            if (deltaMinutes > 0) {
                com.example.audio.CaliperSoundManager.playSnap()
            } else {
                com.example.audio.CaliperSoundManager.playPip()
            }
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    // --- v2.3.0 / v2.4.3 Daily Study Goal, Daily Recharge Budget & End-of-Day Check-In Controls ---
    fun setDailyStudyGoalMinutes(minutes: Int) {
        val stepped = ((minutes.coerceIn(60, 480) + 15) / 30) * 30
        viewModelScope.launch {
            dataStoreManager.setDailyStudyGoalMinutes(stepped)
            repository.triggerSilentAutoBackup()
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setDailyRechargeBudgetMinutes(minutes: Int) {
        val stepped = ((minutes.coerceIn(30, 240) + 15) / 30) * 30
        viewModelScope.launch {
            dataStoreManager.setDailyRechargeBudgetMinutes(stepped)
            repository.triggerSilentAutoBackup()
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setEodReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            dataStoreManager.setEodReminderEnabled(enabled)
            val time = dataStoreManager.getEodReminderTimeDirect()
            if (enabled) {
                com.example.notification.NotificationHelper.scheduleDailyEodCheckIn(getApplication(), time)
            } else {
                com.example.notification.NotificationHelper.cancelDailyEodCheckIn(getApplication())
            }
            repository.triggerSilentAutoBackup()
            com.example.audio.CaliperSoundManager.playSnap()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    fun setEodReminderTime(hhmm: String) {
        viewModelScope.launch {
            dataStoreManager.setEodReminderTime(hhmm)
            val enabled = dataStoreManager.getEodReminderEnabledDirect()
            if (enabled) {
                com.example.notification.NotificationHelper.scheduleDailyEodCheckIn(getApplication(), hhmm)
            }
            repository.triggerSilentAutoBackup()
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun sendTestEodCheckIn() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            com.example.notification.NotificationHelper.createNotificationChannels(ctx)
            val (title, body) = com.example.notification.EodCheckInReceiver.buildEodCheckInContent(ctx)
            com.example.notification.NotificationHelper.showEodCheckInNotification(ctx, title, body)
        }
    }

    // --- v2.4.0 / v2.4.1 Project Jarvis & Friday StateFlows & Controllers ---
    val jarvisMemories: StateFlow<List<JarvisMemoryEntity>> = repository.allJarvisMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val assistantPersona: StateFlow<AssistantPersona> = dataStoreManager.assistantPersonaFlow
        .map { AssistantPersona.fromKey(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            AssistantPersona.fromKey(prefs.getString("assistant_persona_key", DataStoreManager.DEFAULT_ASSISTANT_PERSONA))
        )

    val jarvisVaultState: StateFlow<JarvisVaultState> = jarvisVaultStore.state
    val lastAiError: StateFlow<LastAiError?> = jarvisVaultStore.lastError

    val isJarvisSpeaking: StateFlow<Boolean> = jarvisVoiceEngine.isSpeaking

    private val _jarvisMessages = MutableStateFlow<List<JarvisChatMessage>>(emptyList())
    val jarvisMessages: StateFlow<List<JarvisChatMessage>> = _jarvisMessages.asStateFlow()

    private val _isJarvisBusy = MutableStateFlow(false)
    val isJarvisBusy: StateFlow<Boolean> = _isJarvisBusy.asStateFlow()

    private var jarvisRequestJob: kotlinx.coroutines.Job? = null

    private val _jarvisProviderTestStatus = MutableStateFlow<Map<JarvisProvider, ProviderTestStatus>>(emptyMap())
    val jarvisProviderTestStatus: StateFlow<Map<JarvisProvider, ProviderTestStatus>> = _jarvisProviderTestStatus.asStateFlow()

    fun sendJarvisPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank() || _isJarvisBusy.value) return

        val historyBefore = _jarvisMessages.value
        val userMsg = JarvisChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt
        )
        _jarvisMessages.value = historyBefore + userMsg
        _isJarvisBusy.value = true
        jarvisVoiceEngine.stop()

        jarvisRequestJob?.cancel()
        jarvisRequestJob = viewModelScope.launch {
            val currentJob = coroutineContext[kotlinx.coroutines.Job]
            try {
                val vault = jarvisVaultStore.currentState()
                val currentPersona = assistantPersona.value
                val turn = jarvisAgentRepository.handleUserMessage(
                    userPrompt = prompt,
                    history = historyBefore,
                    vault = vault,
                    persona = currentPersona
                )
                turn.lastError?.let { jarvisVaultStore.recordLastError(it) }

                val botMsg = JarvisChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = turn.assistantText,
                    providerBadge = turn.providerBadge,
                    confirmationChip = turn.confirmationChip,
                    pendingAction = turn.pendingAction,
                    isError = turn.isError
                )
                _jarvisMessages.value = _jarvisMessages.value + botMsg

                if (!turn.isError && vault.voiceReplyEnabled) {
                    jarvisVoiceEngine.speak(turn.assistantText, vault.voiceProfile, currentPersona)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val safeMsg = JarvisLlmClient.sanitizeErrorMessage(
                    e.localizedMessage ?: "Something went wrong while contacting Jarvis."
                )
                jarvisVaultStore.recordLastError(
                    LastAiError(
                        providerName = jarvisVaultStore.currentState().primaryProvider.displayName,
                        httpStatusCode = null,
                        message = safeMsg
                    )
                )
                _jarvisMessages.value = _jarvisMessages.value + JarvisChatMessage(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = safeMsg,
                    isError = true
                )
            } finally {
                if (jarvisRequestJob === currentJob) {
                    jarvisRequestJob = null
                    _isJarvisBusy.value = false
                }
            }
        }
    }

    fun cancelJarvisRequest() {
        jarvisRequestJob?.cancel()
        jarvisRequestJob = null
        jarvisVoiceEngine.stop()
        _isJarvisBusy.value = false
    }

    fun clearLastAiError() {
        jarvisVaultStore.clearLastError()
    }

    fun confirmJarvisAction(messageId: String) {
        val target = _jarvisMessages.value.firstOrNull { it.id == messageId } ?: return
        val pending = target.pendingAction ?: return
        viewModelScope.launch {
            val (ok, outcome) = jarvisAgentRepository.executeConfirmedAction(pending)
            _jarvisMessages.value = _jarvisMessages.value.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        pendingAction = null,
                        confirmationChip = if (ok) outcome else null,
                        actionOutcome = if (!ok) outcome else null
                    )
                } else msg
            }
            if (ok) {
                com.example.audio.CaliperSoundManager.playSuccess()
                com.example.audio.CaliperHapticManager.successClick(getApplication())
            }
        }
    }

    fun cancelJarvisAction(messageId: String) {
        _jarvisMessages.value = _jarvisMessages.value.map { msg ->
            if (msg.id == messageId) {
                msg.copy(
                    pendingAction = null,
                    actionOutcome = "Cancelled by user"
                )
            } else msg
        }
        com.example.audio.CaliperSoundManager.playPip()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun clearJarvisChat() {
        cancelJarvisRequest()
        _jarvisMessages.value = emptyList()
    }

    fun speakJarvisReply(text: String) {
        jarvisVoiceEngine.speak(
            text = text,
            profile = jarvisVaultStore.currentState().voiceProfile,
            persona = assistantPersona.value
        )
    }

    fun testAssistantVoice() {
        val persona = assistantPersona.value
        val profile = jarvisVaultStore.currentState().voiceProfile
        val greeting = when (profile) {
            JarvisVoiceProfile.INDIAN -> persona.indianGreeting
            else -> persona.testGreeting
        }
        jarvisVoiceEngine.speak(greeting, profile, persona)
    }

    fun setAssistantPersona(persona: AssistantPersona) {
        jarvisVoiceEngine.stop()
        prefs.edit().putString("assistant_persona_key", persona.key).apply()
        viewModelScope.launch {
            dataStoreManager.setAssistantPersona(persona.key)
            com.example.widget.CaliperAssistantWidgetProvider.updateAllWidgets(getApplication())
        }
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun stopJarvisSpeech() {
        jarvisVoiceEngine.stop()
    }

    fun updateJarvisProvider(
        provider: JarvisProvider,
        apiKey: String? = null,
        modelId: String? = null,
        enabled: Boolean? = null
    ) {
        jarvisVaultStore.updateProvider(provider, apiKey, modelId, enabled)
    }

    fun setJarvisPrimaryProvider(provider: JarvisProvider) {
        jarvisVaultStore.setPrimaryProvider(provider)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setJarvisAutoFallback(enabled: Boolean) {
        jarvisVaultStore.setAutoFallbackEnabled(enabled)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setJarvisVoiceProfile(profile: JarvisVoiceProfile) {
        jarvisVaultStore.setVoiceProfile(profile)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setJarvisVoiceReplyEnabled(enabled: Boolean) {
        if (!enabled) jarvisVoiceEngine.stop()
        jarvisVaultStore.setVoiceReplyEnabled(enabled)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun setJarvisSpeechLangMode(mode: SpeechLangMode) {
        jarvisVaultStore.setSpeechLangMode(mode)
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    fun testJarvisProvider(provider: JarvisProvider) {
        val config = jarvisVaultStore.currentState().providers[provider] ?: return
        _jarvisProviderTestStatus.value = _jarvisProviderTestStatus.value + (
            provider to ProviderTestStatus(isTesting = true, success = null, message = "Testing...")
        )
        viewModelScope.launch {
            val res = jarvisLlmClient.testProviderDetailed(config)
            val ok = res.success && res.content.isNotBlank()
            val msg = if (ok) "Connected (${config.effectiveModel})" else (res.errorMessage ?: "Connection failed")
            if (!ok) {
                res.lastError?.let { jarvisVaultStore.recordLastError(it) }
            }
            _jarvisProviderTestStatus.value = _jarvisProviderTestStatus.value + (
                provider to ProviderTestStatus(isTesting = false, success = ok, message = msg)
            )
            if (ok) {
                com.example.audio.CaliperSoundManager.playSuccess()
                com.example.audio.CaliperHapticManager.successClick(getApplication())
            } else {
                com.example.audio.CaliperSoundManager.playThud()
            }
        }
    }

    fun addJarvisMemory(category: String, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.addJarvisMemory(category, content)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun updateJarvisMemory(memory: JarvisMemoryEntity) {
        if (memory.content.isBlank()) return
        viewModelScope.launch {
            repository.updateJarvisMemory(memory)
            com.example.audio.CaliperSoundManager.playSuccess()
            com.example.audio.CaliperHapticManager.successClick(getApplication())
        }
    }

    fun deleteJarvisMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteJarvisMemory(id)
            com.example.audio.CaliperSoundManager.playThud()
            com.example.audio.CaliperHapticManager.tick(getApplication())
        }
    }

    // --- v2.4.3 Deep Scientific AI Audit Engine & Report Snapshot Builder ---
    private val _aiDeepAuditState = MutableStateFlow(AiDeepAuditState())
    val aiDeepAuditState: StateFlow<AiDeepAuditState> = _aiDeepAuditState.asStateFlow()

    fun setAiDeepAuditRange(range: com.example.domain.AuditRangeOption) {
        _aiDeepAuditState.value = _aiDeepAuditState.value.copy(selectedRange = range)
    }

    fun buildAuditSnapshotForWindow(
        periodLabel: String,
        startDate: LocalDate,
        endDate: LocalDate
    ): com.example.domain.AggregatedAuditSnapshot {
        return com.example.domain.AuditAggregator.buildForDateWindow(
            periodLabel = periodLabel,
            startDate = startDate,
            endDate = endDate,
            globalSummary = globalSummary.value,
            subjectStats = subjectStats.value,
            logs = logs.value,
            regularSlots = slots.value,
            extraSlots = extraSlots.value,
            overrides = rescheduleOverrides.value,
            subjects = subjects.value,
            exams = exams.value,
            timeBlocks = timeBlocks.value,
            habits = habits.value,
            habitLogs = habitLogs.value,
            todoTasks = todoTasks.value,
            dailyStudyGoalMinutes = dailyStudyGoalMinutes.value,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes.value,
            use24HourFormat = is24HourFormat.value
        )
    }

    fun runAiDeepAudit(
        range: com.example.domain.AuditRangeOption = _aiDeepAuditState.value.selectedRange,
        forcedProvider: JarvisProvider? = null
    ) {
        if (_aiDeepAuditState.value.isLoading) return
        val vault = jarvisVaultStore.currentState()
        if (!vault.hasAnyConfiguredProvider) {
            _aiDeepAuditState.value = _aiDeepAuditState.value.copy(
                selectedRange = range,
                isLoading = false,
                errorMessage = "No AI provider key configured. Add a Gemini, NVIDIA, OpenRouter, or DeepSeek key in Settings → Jarvis API Vault."
            )
            return
        }

        _aiDeepAuditState.value = _aiDeepAuditState.value.copy(
            selectedRange = range,
            isLoading = true,
            errorMessage = null
        )

        viewModelScope.launch {
            try {
                val snapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.example.domain.AuditAggregator.buildForPresetRange(
                        range = range,
                        today = LocalDate.now(),
                        globalSummary = globalSummary.value,
                        subjectStats = subjectStats.value,
                        logs = logs.value,
                        regularSlots = slots.value,
                        extraSlots = extraSlots.value,
                        overrides = rescheduleOverrides.value,
                        subjects = subjects.value,
                        exams = exams.value,
                        timeBlocks = timeBlocks.value,
                        habits = habits.value,
                        habitLogs = habitLogs.value,
                        todoTasks = todoTasks.value,
                        dailyStudyGoalMinutes = dailyStudyGoalMinutes.value,
                        dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes.value,
                        use24HourFormat = is24HourFormat.value
                    )
                }

                val compactJson = com.example.domain.AuditAggregator.toCompactJson(snapshot)
                val persona = assistantPersona.value
                val systemPrompt = buildDeepAuditSystemPrompt(persona)
                val userMessage = buildString {
                    append("Run a verified scientific life & academic audit strictly from this pre-computed Caliper JSON snapshot.\n")
                    append("Do NOT perform mental math or invent any data outside this JSON.\n\n")
                    append(compactJson)
                }

                val llmResult = jarvisLlmClient.completeWithFallback(
                    vault = vault,
                    systemPrompt = systemPrompt,
                    messages = listOf(JarvisLlmMessage(role = "user", content = userMessage)),
                    temperature = 0.2,
                    maxTokens = JarvisLlmClient.DEEP_AUDIT_MAX_TOKENS,
                    forcedProvider = forcedProvider
                )
                llmResult.lastError?.let { jarvisVaultStore.recordLastError(it) }

                if (llmResult.success && llmResult.content.isNotBlank()) {
                    val nowLabel = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                        .format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a", java.util.Locale.ENGLISH)) + " IST"
                    val badge = llmResult.usedProvider?.let { prov ->
                        if (llmResult.wasFallback) "Fallback: ${prov.displayName}" else "Analyzed by ${prov.displayName}"
                    }
                    val sampleLine = "${snapshot.daysWithTimeLogs}/${snapshot.rangeDays} logged days • " +
                        "Balance ${snapshot.focusBalancePercent?.let { "$it%" } ?: "--%"} • " +
                        "Attendance ${String.format(java.util.Locale.ENGLISH, "%.1f", snapshot.overallAttendancePercent)}%"

                    _aiDeepAuditState.value = AiDeepAuditState(
                        selectedRange = range,
                        isLoading = false,
                        reportText = llmResult.content.trim(),
                        providerBadge = badge,
                        usedProvider = llmResult.usedProvider,
                        wasFallback = llmResult.wasFallback,
                        errorMessage = null,
                        generatedAtLabel = nowLabel,
                        periodLabel = snapshot.periodLabel,
                        sampleMetaLine = sampleLine,
                        snapshotJson = compactJson
                    )
                    com.example.audio.CaliperSoundManager.playSuccess()
                    com.example.audio.CaliperHapticManager.successClick(getApplication())
                } else {
                    _aiDeepAuditState.value = _aiDeepAuditState.value.copy(
                        selectedRange = range,
                        isLoading = false,
                        errorMessage = llmResult.errorMessage ?: "AI Audit failed. Check your API key or network."
                    )
                    com.example.audio.CaliperSoundManager.playThud()
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val safeMsg = JarvisLlmClient.sanitizeErrorMessage(
                    e.localizedMessage ?: "Unexpected error while running AI Audit."
                )
                jarvisVaultStore.recordLastError(
                    LastAiError(
                        providerName = forcedProvider?.displayName ?: vault.primaryProvider.displayName,
                        httpStatusCode = null,
                        message = safeMsg
                    )
                )
                _aiDeepAuditState.value = _aiDeepAuditState.value.copy(
                    selectedRange = range,
                    isLoading = false,
                    errorMessage = safeMsg
                )
                com.example.audio.CaliperSoundManager.playThud()
            }
        }
    }

    /**
     * Loads the latest AI Deep Audit summary directly into the Jarvis/Friday chat history
     * so the user can immediately ask follow-up questions with full verified context.
     */
    fun primeJarvisWithAuditDiscussion() {
        val state = _aiDeepAuditState.value
        val report = state.reportText ?: return
        val persona = assistantPersona.value
        val period = state.periodLabel ?: state.selectedRange.label

        val briefingText = buildString {
            append("I've loaded your latest AI Deep Audit ($period).\n\n")
            append(report)
            append("\n\nAsk me anything about these numbers — we can adjust your study plan, recharge budget, or tackle any risky subject together.")
        }

        val lastMsg = _jarvisMessages.value.lastOrNull()
        if (lastMsg == null || !lastMsg.text.contains(report.take(40))) {
            _jarvisMessages.value = _jarvisMessages.value + JarvisChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = briefingText,
                providerBadge = state.providerBadge ?: persona.displayName
            )
        }
        com.example.audio.CaliperSoundManager.playSnap()
        com.example.audio.CaliperHapticManager.tick(getApplication())
    }

    private fun buildDeepAuditSystemPrompt(persona: AssistantPersona): String {
        return """
You are ${persona.displayName}, a calm, rigorous, scientific academic & personal-routine analyst for an IERT Prayagraj engineering student using Caliper.

STRICT ANTI-HALLUCINATION & ACCURACY RULES:
1. ZERO-MATH RULE: Every number, average, percentage, and correlation is ALREADY pre-computed in the user's JSON snapshot. Cite ONLY exact numbers present in the JSON. NEVER calculate new percentages, averages, or totals yourself.
2. SAMPLE-SIZE HONESTY: Always look at sample.days_with_time_logs and sample.range_days. If days_with_time_logs < 3 (or correlations.status is insufficient_data), explicitly state that the sample is too small for trend/correlation claims and stick strictly to what was logged.
3. NON-GUILT 4-TIER PHILOSOPHY:
   - Essential / Routine (cooking, meals, commute, chores) is healthy baseline living — NEVER criticize it as wasted time.
   - Sleep / Rest is essential recovery — flag only if avg_sleep_hrs_per_logged_night is clearly low (< 6.5h).
   - Recharge / Leisure WITHIN daily_recharge_budget_hrs is healthy decompression — NEVER guilt-trip normal recharge! Only flag recharge_overflow_drift_hrs (when recharge exceeds the daily budget) or direct_drift_hrs (unplanned distraction/doomscrolling).
4. NO GENERIC ADVICE: Every insight must cite a specific subject code, category, habit name, or 2-hour drift window from the JSON. Do not invent activities or subjects not in the JSON.
5. CONCISE, STRUCTURED OUTPUT: Reply cleanly in natural clear English (light Hinglish is fine if natural, keep it crisp and scannable). Use EXACTLY these 3 numbered section headers:

1) Verified Observations
- 3 to 4 tight bullets citing exact logged numbers (sample size, attendance %, 4-tier time balance, sleep, strongest/weakest habit).

2) Primary Risks & Bottlenecks
- 2 to 3 tight bullets identifying concrete risks (any subject < 75%, recharge overflow or peak 2-hour drift window, uncovered cancelled classes, overdue tasks, or low sleep if logged). If everything is healthy, say so honestly.

3) Next 3 Testable Fixes
- Exactly 3 concrete, measurable micro-experiments the student can test over the next 2–7 days (e.g., capping drift during the exact peak drift window, protecting sleep, or attending the exact classes needed for a subject).

Do NOT wrap your response in JSON. Do NOT add a long intro or outro.
        """.trimIndent()
    }

    override fun onCleared() {
        super.onCleared()
        jarvisRequestJob?.cancel()
        jarvisRequestJob = null
        jarvisVoiceEngine.release()
    }
}
