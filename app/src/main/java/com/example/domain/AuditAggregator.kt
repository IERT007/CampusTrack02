package com.example.domain

import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExamEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.ui.GlobalAttendanceSummary
import com.example.ui.SubjectAttendanceStats
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

enum class AuditRangeOption(val key: String, val label: String, val days: Int) {
    TODAY("today", "Today", 1),
    LAST_7_DAYS("7d", "7 Days", 7),
    LAST_30_DAYS("30d", "30 Days", 30)
}

data class SubjectAuditRow(
    val code: String,
    val name: String,
    val attended: Int,
    val conducted: Int,
    val percentage: Double,
    val bunksAvailable: Int,
    val classesNeeded: Int,
    val status: String // "SAFE", "AT_RISK", "CRITICAL"
)

data class UpcomingExamAuditRow(
    val date: String,
    val subjectName: String,
    val examType: String,
    val timeRange: String,
    val room: String
)

data class CategoryTotalAuditRow(
    val categoryName: String,
    val minutes: Int,
    val impactLabel: String
)

data class HabitPeriodSummary(
    val habitId: Long,
    val title: String,
    val category: String,
    val doneCount: Int,
    val scheduledCount: Int,
    val completionPercent: Int?,
    val currentStreak: Int,
    val worstWeekday: String?
)

data class DailyAuditRow(
    val date: LocalDate,
    val dateIso: String,
    val coreMinutes: Int,
    val essentialMinutes: Int,
    val normalRechargeMinutes: Int,
    val rawRechargeMinutes: Int,
    val sleepMinutes: Int,
    val totalDriftMinutes: Int,
    val overflowDriftMinutes: Int,
    val focusBalancePercent: Int?,
    val habitDone: Int,
    val habitScheduled: Int,
    val classesAttended: Int,
    val classesBunked: Int,
    val classesCancelled: Int
) {
    val totalLoggedMinutes: Int
        get() = coreMinutes + essentialMinutes + normalRechargeMinutes + sleepMinutes + totalDriftMinutes
}

data class ChronologicalLogEntry(
    val timeRange: String,
    val title: String,
    val categoryName: String,
    val impactLabel: String,
    val durationMinutes: Int,
    val note: String,
    val isOvernight: Boolean = false
)

data class CrossCorrelationMetrics(
    val hasSufficientSample: Boolean,
    val avgCoreHoursSleepUnder6h: Double?,
    val daysSleepUnder6h: Int,
    val avgCoreHoursSleepOver7h: Double?,
    val daysSleepOver7h: Int,
    val cancelledSlotsTotal: Int,
    val cancelledSlotsCovered: Int,
    val cancelledSlotsUntracked: Int
)

data class AggregatedAuditSnapshot(
    val periodLabel: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val rangeDays: Int,
    val daysWithTimeLogs: Int,
    val daysWithSleepLogs: Int,
    val daysWithHabitLogs: Int,
    val daysWithAttendance: Int,

    // Attendance & Academics
    val overallAttendancePercent: Double,
    val totalAttended: Int,
    val totalConducted: Int,
    val rangeAttended: Int,
    val rangeBunked: Int,
    val rangeCancelled: Int,
    val rangeCollegeOff: Int,
    val subjectRows: List<SubjectAuditRow>,
    val upcomingExams: List<UpcomingExamAuditRow>,

    // 4-Tier Time & Sleep (Totals over range)
    val coreGrowthMinutes: Int,
    val collegeMinutes: Int,
    val selfStudyMinutes: Int,
    val skillsMinutes: Int,
    val essentialMinutes: Int,
    val sleepMinutes: Int,
    val nightSleepMinutes: Int,
    val rawRechargeMinutes: Int,
    val normalRechargeMinutes: Int,
    val overflowDriftMinutes: Int,
    val directDriftMinutes: Int,
    val totalDriftMinutes: Int,
    val untrackedMinutes: Int,
    val focusBalancePercent: Int?,
    val avgCoreMinutesPerLoggedDay: Int,
    val avgSleepMinutesPerLoggedNight: Int?,
    val avgDriftMinutesPerLoggedDay: Int,
    val avgRechargeMinutesPerLoggedDay: Int,
    val dailyStudyGoalMinutes: Int,
    val dailyRechargeBudgetMinutes: Int,
    val topCategories: List<CategoryTotalAuditRow>,
    val peakFocusWindow: String?,
    val peakDriftWindow2h: String?,

    // Cross-correlations (strictly gated by sample size)
    val correlations: CrossCorrelationMetrics,

    // Habits & To-Do
    val habitScheduledDone: Int,
    val habitScheduledTotal: Int,
    val habitCompletionPercent: Int?,
    val habitSummaries: List<HabitPeriodSummary>,
    val strongestHabit: HabitPeriodSummary?,
    val weakestHabit: HabitPeriodSummary?,
    val completedTodosInRange: List<TodoTaskEntity>,
    val pendingTodoCount: Int,
    val overdueTodoCount: Int,

    // Granular rows for PDF & Text Reports
    val dailyRows: List<DailyAuditRow>,
    val singleDayChronologicalLogs: List<ChronologicalLogEntry>
) {
    val totalLoggedMinutes: Int
        get() = coreGrowthMinutes + essentialMinutes + normalRechargeMinutes + sleepMinutes + totalDriftMinutes
}

object AuditAggregator {
    private val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val DISPLAY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)

    fun buildForPresetRange(
        range: AuditRangeOption,
        today: LocalDate = LocalDate.now(),
        globalSummary: GlobalAttendanceSummary,
        subjectStats: List<SubjectAttendanceStats>,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>,
        exams: List<ExamEntity>,
        timeBlocks: List<TimeBlockEntity>,
        habits: List<HabitEntity>,
        habitLogs: List<HabitLogEntity>,
        todoTasks: List<TodoTaskEntity>,
        dailyStudyGoalMinutes: Int,
        dailyRechargeBudgetMinutes: Int,
        use24HourFormat: Boolean = false
    ): AggregatedAuditSnapshot {
        val startDate = today.minusDays((range.days - 1).coerceAtLeast(0).toLong())
        val label = when (range) {
            AuditRangeOption.TODAY -> "Today (${today.format(DISPLAY_DATE)})"
            AuditRangeOption.LAST_7_DAYS -> "Last 7 Days (${startDate.format(DISPLAY_DATE)} – ${today.format(DISPLAY_DATE)})"
            AuditRangeOption.LAST_30_DAYS -> "Last 30 Days (${startDate.format(DISPLAY_DATE)} – ${today.format(DISPLAY_DATE)})"
        }
        return buildForDateWindow(
            periodLabel = label,
            startDate = startDate,
            endDate = today,
            globalSummary = globalSummary,
            subjectStats = subjectStats,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects,
            exams = exams,
            timeBlocks = timeBlocks,
            habits = habits,
            habitLogs = habitLogs,
            todoTasks = todoTasks,
            dailyStudyGoalMinutes = dailyStudyGoalMinutes,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes,
            use24HourFormat = use24HourFormat
        )
    }

    fun buildForDateWindow(
        periodLabel: String,
        startDate: LocalDate,
        endDate: LocalDate,
        globalSummary: GlobalAttendanceSummary,
        subjectStats: List<SubjectAttendanceStats>,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>,
        exams: List<ExamEntity>,
        timeBlocks: List<TimeBlockEntity>,
        habits: List<HabitEntity>,
        habitLogs: List<HabitLogEntity>,
        todoTasks: List<TodoTaskEntity>,
        dailyStudyGoalMinutes: Int,
        dailyRechargeBudgetMinutes: Int,
        use24HourFormat: Boolean = false
    ): AggregatedAuditSnapshot {
        val safeStart = if (startDate.isAfter(endDate)) endDate else startDate
        val safeEnd = if (endDate.isBefore(startDate)) startDate else endDate
        val rangeDays = (ChronoUnit.DAYS.between(safeStart, safeEnd).toInt() + 1).coerceAtLeast(1)
        val dates = (0 until rangeDays).map { safeStart.plusDays(it.toLong()) }
        val dateIsoSet = dates.map { it.format(ISO_DATE) }.toSet()
        val startIso = safeStart.format(ISO_DATE)
        val endIso = safeEnd.format(ISO_DATE)
        val today = LocalDate.now()
        val todayIso = today.format(ISO_DATE)

        // 1. Attendance & Exams
        val rangeLogs = logs.filter { it.date in dateIsoSet }
        val rangeAttended = rangeLogs.count { it.status == "attended" }
        val rangeBunked = rangeLogs.count { it.status == "bunked" }
        val rangeCancelled = rangeLogs.count { it.status == "cancelled_by_faculty" || it.status == "cancelled" }
        val rangeCollegeOff = rangeLogs.count { it.status == "college_off" }
        val daysWithAttendance = rangeLogs.map { it.date }.distinct().size

        val subjectRows = subjectStats
            .sortedBy { it.percentage }
            .map { st ->
                val status = when {
                    st.percentage < 65.0 -> "CRITICAL"
                    st.percentage < 75.0 -> "AT_RISK"
                    else -> "SAFE"
                }
                SubjectAuditRow(
                    code = st.subject.code,
                    name = st.subject.name,
                    attended = st.attended,
                    conducted = st.totalConducted,
                    percentage = round1(st.percentage),
                    bunksAvailable = st.bunksAvailable,
                    classesNeeded = st.classesNeeded,
                    status = status
                )
            }

        val upcomingExams = exams
            .filter { it.date >= todayIso }
            .sortedWith(compareBy({ it.date }, { it.startTime }))
            .take(5)
            .map { ex ->
                UpcomingExamAuditRow(
                    date = ex.date,
                    subjectName = ex.subjectName,
                    examType = ex.examType,
                    timeRange = "${ex.startTime}–${ex.endTime}",
                    room = ex.room
                )
            }

        // 2. Per-day 4-Tier Time & Sleep & Habit tally
        val activeHabits = habits.filter { !it.isArchived }
        val habitLogPairs = habitLogs.map { it.habitId to it.date }.toSet()

        var coreGrowthMins = 0
        var collegeMins = 0
        var selfStudyMins = 0
        var skillsMins = 0
        var essentialMins = 0
        var sleepMins = 0
        var nightSleepMins = 0
        var rawRechargeMins = 0
        var normalRechargeMins = 0
        var overflowDriftMins = 0
        var directDriftMins = 0
        var totalDriftMins = 0
        var untrackedMins = 0

        var daysWithTimeLogs = 0
        var daysWithSleepLogs = 0
        var daysWithHabitLogs = 0

        var totalHabitDone = 0
        var totalHabitScheduled = 0

        var cancelledSlotsTotal = 0
        var cancelledSlotsUntracked = 0

        val categoryMinutesMap = linkedMapOf<String, Pair<Int, String>>() // cat -> (mins, impactLabel)
        val focusWindowMinutes = linkedMapOf(
            "Morning (06–12)" to 0,
            "Afternoon (12–17)" to 0,
            "Evening (17–22)" to 0,
            "Late Night (22–02)" to 0
        )
        val drift2hBuckets = IntArray(12) // 0 = 00-02, 1 = 02-04, ..., 11 = 22-24

        val sleepUnder6CoreMins = mutableListOf<Int>()
        val sleepOver7CoreMins = mutableListOf<Int>()

        val dailyRows = mutableListOf<DailyAuditRow>()

        for (day in dates) {
            val iso = day.format(ISO_DATE)
            val summary = FocusLogic.buildDailyTimeSummaryFromBlocks(
                dateStr = iso,
                logs = logs,
                regularSlots = regularSlots,
                extraSlots = extraSlots,
                overrides = overrides,
                timeBlocks = timeBlocks,
                dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes
            )

            coreGrowthMins += summary.productiveMinutes
            collegeMins += summary.collegeMinutes
            selfStudyMins += summary.selfStudyMinutes
            skillsMins += summary.skillsMinutes
            essentialMins += summary.effectiveEssentialMinutes
            sleepMins += summary.sleepMinutes
            nightSleepMins += summary.nightSleepMinutes
            rawRechargeMins += summary.rawRechargeMinutes
            normalRechargeMins += summary.normalRechargeMinutes
            overflowDriftMins += summary.overflowDriftMinutes
            directDriftMins += summary.directDriftMinutes
            totalDriftMins += summary.totalDriftMinutes
            untrackedMins += summary.untrackedMinutes

            if (summary.hasLoggedData) daysWithTimeLogs++
            if (summary.sleepMinutes > 0) {
                daysWithSleepLogs++
                if (summary.sleepMinutes < 360) {
                    sleepUnder6CoreMins.add(summary.productiveMinutes)
                } else if (summary.sleepMinutes >= 420) {
                    sleepOver7CoreMins.add(summary.productiveMinutes)
                }
            }

            if (summary.collegeMinutes > 0) {
                val prev = categoryMinutesMap["College"]
                categoryMinutesMap["College"] = ((prev?.first ?: 0) + summary.collegeMinutes) to TimeImpactType.PRODUCTIVE.shortLabel
            }

            // Examine manual blocks on this day for categories, peak focus window & 2h peak drift window
            val dayBlocks = timeBlocks.filter { it.date == iso }
            for (blk in dayBlocks) {
                val dur = FocusLogic.resolveDurationMinutes(blk)
                if (dur <= 0) continue
                val catName = FocusLogic.resolveCategoryName(blk)
                val impact = FocusLogic.resolveImpactType(blk)
                val prev = categoryMinutesMap[catName]
                categoryMinutesMap[catName] = ((prev?.first ?: 0) + dur) to impact.shortLabel

                val midMinute = if (blk.isOvernight && blk.startMinute > blk.endMinute) {
                    (blk.startMinute + dur / 2) % 1440
                } else {
                    (blk.startMinute + blk.endMinute) / 2
                }

                if (impact == TimeImpactType.PRODUCTIVE) {
                    val bucketKey = when (midMinute / 60) {
                        in 6..11 -> "Morning (06–12)"
                        in 12..16 -> "Afternoon (12–17)"
                        in 17..21 -> "Evening (17–22)"
                        else -> "Late Night (22–02)"
                    }
                    focusWindowMinutes[bucketKey] = (focusWindowMinutes[bucketKey] ?: 0) + dur
                } else if (impact == TimeImpactType.LEAK) {
                    // Distribute drift minutes across exact 2-hour windows
                    if (blk.isOvernight && blk.startMinute > blk.endMinute) {
                        distributeMinutesTo2hBuckets(blk.startMinute, 1440, drift2hBuckets)
                        distributeMinutesTo2hBuckets(0, blk.endMinute, drift2hBuckets)
                    } else if (blk.endMinute > blk.startMinute) {
                        distributeMinutesTo2hBuckets(blk.startMinute, blk.endMinute, drift2hBuckets)
                    }
                }
            }

            // Cancelled class gap coverage for this day
            val dayCancelledLogs = rangeLogs.filter {
                it.date == iso && (it.status == "cancelled_by_faculty" || it.status == "cancelled")
            }
            if (dayCancelledLogs.isNotEmpty()) {
                cancelledSlotsTotal += dayCancelledLogs.size
                val uncovered = FocusLogic.buildUncoveredCancelledClassGapsForDate(
                    dateStr = iso,
                    logs = logs,
                    regularSlots = regularSlots,
                    extraSlots = extraSlots,
                    overrides = overrides,
                    subjects = subjects,
                    timeBlocks = timeBlocks
                )
                cancelledSlotsUntracked += uncovered.size.coerceAtMost(dayCancelledLogs.size)
            }

            // Habits on this day
            var dayHabitDone = 0
            var dayHabitSched = 0
            var hadAnyHabitLog = false
            for (h in activeHabits) {
                val anchor = FocusLogic.parseAnchorDate(h.anchorDate, day)
                if (day.isBefore(anchor)) continue
                val done = (h.id to iso) in habitLogPairs
                if (done) hadAnyHabitLog = true
                if (FocusLogic.isHabitScheduledOn(h, day)) {
                    dayHabitSched++
                    if (done) dayHabitDone++
                }
            }
            if (hadAnyHabitLog) daysWithHabitLogs++
            totalHabitDone += dayHabitDone
            totalHabitScheduled += dayHabitSched

            val dayAttLogs = rangeLogs.filter { it.date == iso }
            dailyRows.add(
                DailyAuditRow(
                    date = day,
                    dateIso = iso,
                    coreMinutes = summary.productiveMinutes,
                    essentialMinutes = summary.effectiveEssentialMinutes,
                    normalRechargeMinutes = summary.normalRechargeMinutes,
                    rawRechargeMinutes = summary.rawRechargeMinutes,
                    sleepMinutes = summary.sleepMinutes,
                    totalDriftMinutes = summary.totalDriftMinutes,
                    overflowDriftMinutes = summary.overflowDriftMinutes,
                    focusBalancePercent = summary.focusBalancePercent,
                    habitDone = dayHabitDone,
                    habitScheduled = dayHabitSched,
                    classesAttended = dayAttLogs.count { it.status == "attended" },
                    classesBunked = dayAttLogs.count { it.status == "bunked" },
                    classesCancelled = dayCancelledLogs.size
                )
            )
        }

        val discretionaryTotal = coreGrowthMins + totalDriftMins
        val overallFocusBalancePct = if (discretionaryTotal > 0) {
            ((coreGrowthMins * 100.0) / discretionaryTotal).roundToInt().coerceIn(0, 100)
        } else {
            null
        }

        val denomLoggedDays = daysWithTimeLogs.coerceAtLeast(1)
        val avgCorePerLoggedDay = if (daysWithTimeLogs > 0) coreGrowthMins / denomLoggedDays else 0
        val avgDriftPerLoggedDay = if (daysWithTimeLogs > 0) totalDriftMins / denomLoggedDays else 0
        val avgRechargePerLoggedDay = if (daysWithTimeLogs > 0) rawRechargeMins / denomLoggedDays else 0
        val avgSleepPerLoggedNight = if (daysWithSleepLogs > 0) sleepMins / daysWithSleepLogs else null

        val topCategories = categoryMinutesMap.entries
            .sortedByDescending { it.value.first }
            .take(5)
            .map { (cat, pair) ->
                CategoryTotalAuditRow(
                    categoryName = cat,
                    minutes = pair.first,
                    impactLabel = pair.second
                )
            }

        val peakFocusEntry = focusWindowMinutes.maxByOrNull { it.value }
        val peakFocusWindow = if (peakFocusEntry != null && peakFocusEntry.value >= 30) {
            peakFocusEntry.key
        } else {
            null
        }

        val maxDriftIdx = drift2hBuckets.indices.maxByOrNull { drift2hBuckets[it] }
        val peakDriftWindow2h = if (maxDriftIdx != null && drift2hBuckets[maxDriftIdx] >= 15) {
            val hStart = maxDriftIdx * 2
            val hEnd = hStart + 2
            String.format(Locale.ENGLISH, "%02d:00–%02d:00", hStart, hEnd)
        } else {
            null
        }

        // 3. Cross-correlations (STRICT sample gate >= 3 days with time logs)
        val hasSufficientSample = daysWithTimeLogs >= 3
        val avgCoreUnder6 = if (hasSufficientSample && sleepUnder6CoreMins.isNotEmpty()) {
            round1(sleepUnder6CoreMins.average() / 60.0)
        } else null
        val avgCoreOver7 = if (hasSufficientSample && sleepOver7CoreMins.isNotEmpty()) {
            round1(sleepOver7CoreMins.average() / 60.0)
        } else null

        val correlations = CrossCorrelationMetrics(
            hasSufficientSample = hasSufficientSample,
            avgCoreHoursSleepUnder6h = avgCoreUnder6,
            daysSleepUnder6h = sleepUnder6CoreMins.size,
            avgCoreHoursSleepOver7h = avgCoreOver7,
            daysSleepOver7h = sleepOver7CoreMins.size,
            cancelledSlotsTotal = cancelledSlotsTotal,
            cancelledSlotsCovered = (cancelledSlotsTotal - cancelledSlotsUntracked).coerceAtLeast(0),
            cancelledSlotsUntracked = cancelledSlotsUntracked
        )

        // 4. Per-Habit Breakdown (Strongest & Weakest + Worst Weekday)
        val habitSummaries = activeHabits.map { h ->
            var done = 0
            var sched = 0
            val missesByWeekday = mutableMapOf<DayOfWeek, Int>()
            for (day in dates) {
                val anchor = FocusLogic.parseAnchorDate(h.anchorDate, day)
                if (day.isBefore(anchor)) continue
                if (FocusLogic.isHabitScheduledOn(h, day)) {
                    sched++
                    val isDone = (h.id to day.format(ISO_DATE)) in habitLogPairs
                    if (isDone) {
                        done++
                    } else if (!day.isAfter(today)) {
                        missesByWeekday[day.dayOfWeek] = (missesByWeekday[day.dayOfWeek] ?: 0) + 1
                    }
                }
            }
            val pct = if (sched > 0) ((done * 100.0) / sched).roundToInt().coerceIn(0, 100) else null
            val stats = FocusLogic.computeHabitStats(h, habitLogs, safeEnd)
            val worstDay = missesByWeekday.maxByOrNull { it.value }?.key
                ?.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

            HabitPeriodSummary(
                habitId = h.id,
                title = h.title,
                category = h.category,
                doneCount = done,
                scheduledCount = sched,
                completionPercent = pct,
                currentStreak = stats.currentStreak,
                worstWeekday = worstDay
            )
        }

        val scheduledHabitSummaries = habitSummaries.filter { it.scheduledCount > 0 }
        val strongestHabit = scheduledHabitSummaries
            .maxWithOrNull(compareBy<HabitPeriodSummary> { it.completionPercent ?: -1 }.thenBy { it.doneCount })
        val weakestHabit = scheduledHabitSummaries
            .minWithOrNull(compareBy<HabitPeriodSummary> { it.completionPercent ?: 101 }.thenBy { -it.scheduledCount })
            ?.takeIf { scheduledHabitSummaries.size > 1 || (it.completionPercent ?: 100) < 100 }

        val habitCompletionPct = if (totalHabitScheduled > 0) {
            ((totalHabitDone * 100.0) / totalHabitScheduled).roundToInt().coerceIn(0, 100)
        } else {
            null
        }

        // 5. To-Do Tasks
        val zoneId = java.time.ZoneId.systemDefault()
        val nowMillis = System.currentTimeMillis()
        val completedTodosInRange = todoTasks.filter { t ->
            if (!t.isCompleted) return@filter false
            val completedIso = t.completedAt?.let { millis ->
                runCatching {
                    java.time.Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate().format(ISO_DATE)
                }.getOrNull()
            }
            val effectiveIso = completedIso ?: t.scheduledDate
            if (effectiveIso != null) {
                effectiveIso in startIso..endIso
            } else {
                rangeDays >= 7
            }
        }.sortedByDescending { it.completedAt ?: it.createdAt }

        val pendingTodos = todoTasks.filter { !it.isCompleted }
        val overdueTodos = pendingTodos.filter { t ->
            when {
                !t.scheduledDate.isNullOrBlank() -> t.scheduledDate < todayIso
                t.dueDateTimeMillis > 0L -> t.dueDateTimeMillis < nowMillis
                else -> false
            }
        }

        // 6. Single-Day Chronological Log (populated when rangeDays == 1, or for the endDate)
        val chronologicalEntries = buildChronologicalEntriesForDate(
            dateIso = endIso,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects,
            timeBlocks = timeBlocks,
            use24HourFormat = use24HourFormat
        )

        return AggregatedAuditSnapshot(
            periodLabel = periodLabel,
            startDate = safeStart,
            endDate = safeEnd,
            rangeDays = rangeDays,
            daysWithTimeLogs = daysWithTimeLogs,
            daysWithSleepLogs = daysWithSleepLogs,
            daysWithHabitLogs = daysWithHabitLogs,
            daysWithAttendance = daysWithAttendance,
            overallAttendancePercent = round1(globalSummary.overallPercentage),
            totalAttended = globalSummary.totalAttended,
            totalConducted = globalSummary.totalConducted,
            rangeAttended = rangeAttended,
            rangeBunked = rangeBunked,
            rangeCancelled = rangeCancelled,
            rangeCollegeOff = rangeCollegeOff,
            subjectRows = subjectRows,
            upcomingExams = upcomingExams,
            coreGrowthMinutes = coreGrowthMins,
            collegeMinutes = collegeMins,
            selfStudyMinutes = selfStudyMins,
            skillsMinutes = skillsMins,
            essentialMinutes = essentialMins,
            sleepMinutes = sleepMins,
            nightSleepMinutes = nightSleepMins,
            rawRechargeMinutes = rawRechargeMins,
            normalRechargeMinutes = normalRechargeMins,
            overflowDriftMinutes = overflowDriftMins,
            directDriftMinutes = directDriftMins,
            totalDriftMinutes = totalDriftMins,
            untrackedMinutes = untrackedMins,
            focusBalancePercent = overallFocusBalancePct,
            avgCoreMinutesPerLoggedDay = avgCorePerLoggedDay,
            avgSleepMinutesPerLoggedNight = avgSleepPerLoggedNight,
            avgDriftMinutesPerLoggedDay = avgDriftPerLoggedDay,
            avgRechargeMinutesPerLoggedDay = avgRechargePerLoggedDay,
            dailyStudyGoalMinutes = dailyStudyGoalMinutes,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes,
            topCategories = topCategories,
            peakFocusWindow = peakFocusWindow,
            peakDriftWindow2h = peakDriftWindow2h,
            correlations = correlations,
            habitScheduledDone = totalHabitDone,
            habitScheduledTotal = totalHabitScheduled,
            habitCompletionPercent = habitCompletionPct,
            habitSummaries = habitSummaries,
            strongestHabit = strongestHabit,
            weakestHabit = weakestHabit,
            completedTodosInRange = completedTodosInRange,
            pendingTodoCount = pendingTodos.size,
            overdueTodoCount = overdueTodos.size,
            dailyRows = dailyRows,
            singleDayChronologicalLogs = chronologicalEntries
        )
    }

    private fun buildChronologicalEntriesForDate(
        dateIso: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>,
        timeBlocks: List<TimeBlockEntity>,
        use24HourFormat: Boolean
    ): List<ChronologicalLogEntry> {
        val rows = FocusLogic.buildTimelineRows(
            dateStr = dateIso,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects,
            timeBlocks = timeBlocks
        )
        val entries = mutableListOf<ChronologicalLogEntry>()
        for (row in rows) {
            if (row is TimelineRow.BlockRow) {
                when (val item = row.item) {
                    is TimelineBlockItem.AutoCollegeBlock -> {
                        val sLabel = FocusLogic.formatMinuteOfDay(item.startMinute, use24HourFormat)
                        val eLabel = FocusLogic.formatMinuteOfDay(item.endMinute, use24HourFormat)
                        entries.add(
                            ChronologicalLogEntry(
                                timeRange = "$sLabel – $eLabel",
                                title = item.subjectName,
                                categoryName = "College",
                                impactLabel = TimeImpactType.PRODUCTIVE.shortLabel,
                                durationMinutes = item.durationMinutes,
                                note = item.roomNo
                            )
                        )
                    }
                    is TimelineBlockItem.ManualTimeBlock -> {
                        val blk = item.block
                        val sLabel = FocusLogic.formatMinuteOfDay(blk.startMinute, use24HourFormat)
                        val eLabel = FocusLogic.formatMinuteOfDay(blk.endMinute, use24HourFormat)
                        val cat = FocusLogic.resolveCategoryName(blk)
                        val impact = FocusLogic.resolveImpactType(blk)
                        val rangeStr = if (item.isOvernight) "$sLabel (prev) – $eLabel" else "$sLabel – $eLabel"
                        entries.add(
                            ChronologicalLogEntry(
                                timeRange = rangeStr,
                                title = blk.title.ifBlank { cat },
                                categoryName = cat,
                                impactLabel = impact.shortLabel,
                                durationMinutes = item.durationMinutes,
                                note = blk.note,
                                isOvernight = item.isOvernight
                            )
                        )
                    }
                }
            }
        }
        return entries
    }

    /**
     * Serializes the pre-computed snapshot into a compact (~1.2–1.6 KB) deterministic JSON payload
     * for low-temperature scientific AI Audit. Zero raw records, zero API keys, zero mental math needed.
     */
    fun toCompactJson(s: AggregatedAuditSnapshot): String {
        val root = JSONObject()

        root.put(
            "sample",
            JSONObject().apply {
                put("period", s.periodLabel)
                put("start", s.startDate.format(ISO_DATE))
                put("end", s.endDate.format(ISO_DATE))
                put("range_days", s.rangeDays)
                put("days_with_time_logs", s.daysWithTimeLogs)
                put("days_with_sleep_logs", s.daysWithSleepLogs)
                put("days_with_habit_logs", s.daysWithHabitLogs)
                put("days_with_attendance", s.daysWithAttendance)
            }
        )

        root.put(
            "attendance",
            JSONObject().apply {
                put("overall_pct", s.overallAttendancePercent)
                put("attended", s.totalAttended)
                put("conducted", s.totalConducted)
                put("range_attended", s.rangeAttended)
                put("range_bunked", s.rangeBunked)
                put("range_cancelled", s.rangeCancelled)
                put("range_college_off", s.rangeCollegeOff)
                val subArr = JSONArray()
                s.subjectRows.forEach { r ->
                    subArr.put(
                        JSONObject().apply {
                            put("code", r.code)
                            put("name", r.name)
                            put("att", "${r.attended}/${r.conducted}")
                            put("pct", r.percentage)
                            put("status", r.status)
                            if (r.classesNeeded > 0) put("need_for_75", r.classesNeeded)
                            else put("safe_bunks", r.bunksAvailable)
                        }
                    )
                }
                put("subjects", subArr)
                if (s.upcomingExams.isNotEmpty()) {
                    val exArr = JSONArray()
                    s.upcomingExams.take(4).forEach { ex ->
                        exArr.put(
                            JSONObject().apply {
                                put("date", ex.date)
                                put("subject", ex.subjectName)
                                put("type", ex.examType)
                            }
                        )
                    }
                    put("upcoming_exams", exArr)
                }
            }
        )

        root.put(
            "time_4tier",
            JSONObject().apply {
                put("core_growth_hrs", round1(s.coreGrowthMinutes / 60.0))
                put("college_hrs", round1(s.collegeMinutes / 60.0))
                put("self_study_hrs", round1(s.selfStudyMinutes / 60.0))
                put("skills_hrs", round1(s.skillsMinutes / 60.0))
                put("essential_hrs", round1(s.essentialMinutes / 60.0))
                put("sleep_total_hrs", round1(s.sleepMinutes / 60.0))
                put(
                    "avg_sleep_hrs_per_logged_night",
                    s.avgSleepMinutesPerLoggedNight?.let { round1(it / 60.0) } ?: JSONObject.NULL
                )
                put("recharge_normal_hrs", round1(s.normalRechargeMinutes / 60.0))
                put("recharge_raw_hrs", round1(s.rawRechargeMinutes / 60.0))
                put("recharge_overflow_drift_hrs", round1(s.overflowDriftMinutes / 60.0))
                put("direct_drift_hrs", round1(s.directDriftMinutes / 60.0))
                put("total_drift_hrs", round1(s.totalDriftMinutes / 60.0))
                put("untracked_hrs", round1(s.untrackedMinutes / 60.0))
                put("focus_balance_pct", s.focusBalancePercent ?: JSONObject.NULL)
                put("avg_core_hrs_per_logged_day", round1(s.avgCoreMinutesPerLoggedDay / 60.0))
                put("avg_drift_hrs_per_logged_day", round1(s.avgDriftMinutesPerLoggedDay / 60.0))
                put("daily_study_goal_hrs", round1(s.dailyStudyGoalMinutes / 60.0))
                put("daily_recharge_budget_hrs", round1(s.dailyRechargeBudgetMinutes / 60.0))
                put("peak_focus_window", s.peakFocusWindow ?: "insufficient_data")
                put("peak_drift_window_2h", s.peakDriftWindow2h ?: "none_logged")
                val topArr = JSONArray()
                s.topCategories.forEach { cat ->
                    topArr.put("${cat.categoryName} (${FocusLogic.formatMinutesCompact(cat.minutes)}, ${cat.impactLabel})")
                }
                put("top_categories", topArr)
            }
        )

        root.put(
            "correlations",
            if (!s.correlations.hasSufficientSample) {
                JSONObject().apply {
                    put("status", "insufficient_data_under_3_logged_days")
                    put("cancelled_slots_total", s.correlations.cancelledSlotsTotal)
                    put("cancelled_slots_covered", s.correlations.cancelledSlotsCovered)
                    put("cancelled_slots_untracked", s.correlations.cancelledSlotsUntracked)
                }
            } else {
                JSONObject().apply {
                    put("status", "computed")
                    put(
                        "avg_core_hrs_when_sleep_under_6h",
                        s.correlations.avgCoreHoursSleepUnder6h ?: "no_days_in_bucket"
                    )
                    put("days_sleep_under_6h", s.correlations.daysSleepUnder6h)
                    put(
                        "avg_core_hrs_when_sleep_over_7h",
                        s.correlations.avgCoreHoursSleepOver7h ?: "no_days_in_bucket"
                    )
                    put("days_sleep_over_7h", s.correlations.daysSleepOver7h)
                    put("cancelled_slots_total", s.correlations.cancelledSlotsTotal)
                    put("cancelled_slots_covered", s.correlations.cancelledSlotsCovered)
                    put("cancelled_slots_untracked", s.correlations.cancelledSlotsUntracked)
                }
            }
        )

        root.put(
            "habits_and_todos",
            JSONObject().apply {
                put("habit_done", s.habitScheduledDone)
                put("habit_scheduled", s.habitScheduledTotal)
                put("habit_completion_pct", s.habitCompletionPercent ?: JSONObject.NULL)
                s.strongestHabit?.let { sh ->
                    put("strongest_habit", "${sh.title} (${sh.completionPercent ?: 0}%, streak ${sh.currentStreak}d)")
                }
                s.weakestHabit?.let { wh ->
                    val wd = wh.worstWeekday?.let { ", worst day: $it" } ?: ""
                    put("weakest_habit", "${wh.title} (${wh.completionPercent ?: 0}%$wd)")
                }
                put("todos_completed_in_range", s.completedTodosInRange.size)
                put("todos_pending_total", s.pendingTodoCount)
                put("todos_overdue_total", s.overdueTodoCount)
            }
        )

        return root.toString()
    }

    private fun distributeMinutesTo2hBuckets(startMin: Int, endMin: Int, buckets: IntArray) {
        val s = startMin.coerceIn(0, 1440)
        val e = endMin.coerceIn(0, 1440)
        if (e <= s) return
        for (i in 0 until 12) {
            val bStart = i * 120
            val bEnd = bStart + 120
            val overlap = minOf(e, bEnd) - maxOf(s, bStart)
            if (overlap > 0) {
                buckets[i] += overlap
            }
        }
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0
}
