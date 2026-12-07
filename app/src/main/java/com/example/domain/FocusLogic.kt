package com.example.domain

import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimeLogEntity
import com.example.data.local.entity.TimetableSlotEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class FocusCategory(val key: String, val label: String) {
    STUDY("STUDY", "Study"),
    COLLEGE("COLLEGE", "College"),
    ROOM("ROOM", "Room"),
    HEALTH("HEALTH", "Health"),
    GENERAL("GENERAL", "General");

    companion object {
        fun fromKey(key: String?): FocusCategory =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: GENERAL
    }
}

enum class TimeLogBucket(val key: String, val label: String, val subtitle: String) {
    SELF_STUDY("SELF_STUDY", "Self-Study", "Revision, numericals & exam prep"),
    SKILLS("SKILLS", "Skills / Productive", "Coding, CAD, projects & deep work"),
    ROOM("ROOM", "Room / Essential", "Meals, commute, chores & rest"),
    TIMEPASS("TIMEPASS", "Timepass / Leak", "Reels, idle scrolling & distractions")
}

enum class HabitDayDotState {
    DONE,
    MISSED,
    PENDING_TODAY,
    REST
}

data class HabitDayDot(
    val date: LocalDate,
    val dayLetter: String,
    val state: HabitDayDotState
)

data class HabitComputedStats(
    val isScheduledToday: Boolean,
    val isCompletedToday: Boolean,
    val isBonusDoneToday: Boolean,
    val currentStreak: Int,
    val consistencyPercent: Int,
    val completedScheduledDays: Int,
    val totalScheduledDays: Int,
    val last7Days: List<HabitDayDot>
)

data class DailyTimeSummary(
    val date: String,
    val collegeMinutes: Int,
    val selfStudyMinutes: Int,
    val skillsMinutes: Int,
    val roomMinutes: Int,
    val timepassMinutes: Int
) {
    val productiveMinutes: Int get() = collegeMinutes + selfStudyMinutes + skillsMinutes
    val totalLoggedMinutes: Int get() = collegeMinutes + selfStudyMinutes + skillsMinutes + roomMinutes + timepassMinutes
    val hasLoggedData: Boolean get() = totalLoggedMinutes > 0

    /**
     * Returns null when TotalLogged == 0 so UI displays "No Data" / "--%" instead of false "100% Productive".
     * When TotalLogged > 0: (College + Self-Study + Skills) / TotalLogged * 100.
     */
    val productiveRatioPercent: Int?
        get() = if (totalLoggedMinutes > 0) {
            ((productiveMinutes * 100.0) / totalLoggedMinutes).toInt().coerceIn(0, 100)
        } else {
            null
        }
}

sealed interface TimelineBlockItem {
    val startMinute: Int
    val endMinute: Int
    val durationMinutes: Int get() = (endMinute - startMinute).coerceAtLeast(0)

    data class AutoCollegeBlock(
        val key: String,
        val subjectName: String,
        val roomNo: String,
        override val startMinute: Int,
        override val endMinute: Int,
        val isEstimatedTime: Boolean = false
    ) : TimelineBlockItem

    data class ManualTimeBlock(
        val block: TimeBlockEntity
    ) : TimelineBlockItem {
        override val startMinute: Int get() = block.startMinute
        override val endMinute: Int get() = block.endMinute
    }
}

sealed interface TimelineRow {
    data class BlockRow(val item: TimelineBlockItem) : TimelineRow
    data class GapRow(val startMinute: Int, val endMinute: Int) : TimelineRow {
        val gapMinutes: Int get() = (endMinute - startMinute).coerceAtLeast(0)
    }
}

object FocusLogic {
    private val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private val studyKeywords = listOf(
        "revision", "notes", "thermal", "material", "drawing", "exam", "study", "pyq", "numerical", "chapter"
    )
    private val collegeKeywords = listOf(
        "assignment", "lab", "file", "sheet", "practical", "viva", "submission", "class", "uniform"
    )
    private val roomKeywords = listOf(
        "room", "clean", "laundry", "wash", "clothes", "bag", "cook", "groceries"
    )
    private val healthKeywords = listOf(
        "workout", "pushup", "exercise", "posture", "sleep", "walk", "stretch", "gym", "water", "diet"
    )

    /**
     * Lightweight local keyword matcher for automatic category detection as the user types.
     */
    fun detectAutoCategory(title: String): FocusCategory {
        val lower = title.lowercase()
        if (lower.isBlank()) return FocusCategory.GENERAL
        return when {
            studyKeywords.any { lower.contains(it) } -> FocusCategory.STUDY
            collegeKeywords.any { lower.contains(it) } -> FocusCategory.COLLEGE
            roomKeywords.any { lower.contains(it) } -> FocusCategory.ROOM
            healthKeywords.any { lower.contains(it) } -> FocusCategory.HEALTH
            else -> FocusCategory.GENERAL
        }
    }

    fun parseDaysOfWeek(csv: String): Set<Int> {
        return csv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
    }

    fun parseAnchorDate(anchorDate: String, fallback: LocalDate = LocalDate.now()): LocalDate {
        return runCatching { LocalDate.parse(anchorDate, ISO_DATE) }.getOrElse { fallback }
    }

    /**
     * Checks whether a habit is scheduled on [targetDate] according to its recurrence rule.
     */
    fun isHabitScheduledOn(habit: HabitEntity, targetDate: LocalDate): Boolean {
        val anchor = parseAnchorDate(habit.anchorDate, targetDate)
        return if (habit.isAlternateDay) {
            val diff = ChronoUnit.DAYS.between(anchor, targetDate)
            diff >= 0L && (diff % 2L == 0L)
        } else {
            val days = parseDaysOfWeek(habit.daysOfWeekCsv)
            if (days.isEmpty()) false else targetDate.dayOfWeek.value in days
        }
    }

    /**
     * Computes scheduled-day-aware streak, consistency %, and 7-day dot strip for [habit] on [referenceDate].
     * Unscheduled/rest days NEVER break a streak.
     */
    fun computeHabitStats(
        habit: HabitEntity,
        allLogs: List<HabitLogEntity>,
        referenceDate: LocalDate = LocalDate.now()
    ): HabitComputedStats {
        val anchor = parseAnchorDate(habit.anchorDate, referenceDate)
        val habitLogsByDate = allLogs
            .asSequence()
            .filter { it.habitId == habit.id }
            .associateBy { it.date }

        val refDateStr = referenceDate.format(ISO_DATE)
        val refLog = habitLogsByDate[refDateStr]
        val isScheduledRef = isHabitScheduledOn(habit, referenceDate) && !referenceDate.isBefore(anchor)
        val isCompletedRef = refLog != null
        val isBonusRef = refLog?.status == "BONUS_DONE" || (refLog != null && !isScheduledRef)

        // Streak walk backwards from referenceDate (or yesterday if referenceDate is scheduled & not yet done)
        var streak = 0
        val effectiveStart = if (isScheduledRef && !isCompletedRef) {
            referenceDate.minusDays(1)
        } else {
            referenceDate
        }

        var cursor = effectiveStart
        val maxLookback = ChronoUnit.DAYS.between(anchor, effectiveStart).coerceAtMost(365L)
        if (maxLookback >= 0L) {
            var steps = 0L
            while (steps <= maxLookback && !cursor.isBefore(anchor)) {
                val scheduled = isHabitScheduledOn(habit, cursor)
                val log = habitLogsByDate[cursor.format(ISO_DATE)]
                if (scheduled) {
                    if (log != null) {
                        streak++
                    } else {
                        break
                    }
                }
                // Rest days are skipped and never break streak
                cursor = cursor.minusDays(1)
                steps++
            }
        }

        // Consistency % over [anchor .. referenceDate]
        var totalScheduled = 0
        var completedScheduled = 0
        val spanDays = ChronoUnit.DAYS.between(anchor, referenceDate).coerceAtMost(365L)
        if (spanDays >= 0L) {
            val walkStart = if (ChronoUnit.DAYS.between(anchor, referenceDate) > 365L) {
                referenceDate.minusDays(365L)
            } else {
                anchor
            }
            var d = walkStart
            while (!d.isAfter(referenceDate)) {
                if (isHabitScheduledOn(habit, d)) {
                    totalScheduled++
                    if (habitLogsByDate.containsKey(d.format(ISO_DATE))) {
                        completedScheduled++
                    }
                }
                d = d.plusDays(1)
            }
        }

        val consistencyPct = if (totalScheduled > 0) {
            ((completedScheduled * 100.0) / totalScheduled).toInt().coerceIn(0, 100)
        } else {
            100
        }

        // 7-day strip ending on referenceDate
        val dots = (6 downTo 0).map { offset ->
            val d = referenceDate.minusDays(offset.toLong())
            val dStr = d.format(ISO_DATE)
            val hasLog = habitLogsByDate.containsKey(dStr)
            val scheduled = !d.isBefore(anchor) && isHabitScheduledOn(habit, d)
            val state = when {
                hasLog -> HabitDayDotState.DONE
                !scheduled -> HabitDayDotState.REST
                d.isBefore(referenceDate) -> HabitDayDotState.MISSED
                else -> HabitDayDotState.PENDING_TODAY
            }
            HabitDayDot(
                date = d,
                dayLetter = dayOfWeekSingleLetter(d.dayOfWeek),
                state = state
            )
        }

        return HabitComputedStats(
            isScheduledToday = isScheduledRef,
            isCompletedToday = isCompletedRef,
            isBonusDoneToday = isBonusRef,
            currentStreak = streak,
            consistencyPercent = consistencyPct,
            completedScheduledDays = completedScheduled,
            totalScheduledDays = totalScheduled,
            last7Days = dots
        )
    }

    fun dayOfWeekSingleLetter(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "M"
        DayOfWeek.TUESDAY -> "T"
        DayOfWeek.WEDNESDAY -> "W"
        DayOfWeek.THURSDAY -> "T"
        DayOfWeek.FRIDAY -> "F"
        DayOfWeek.SATURDAY -> "S"
        DayOfWeek.SUNDAY -> "S"
    }

    /**
     * Returns the upcoming date matching [isoDayOfWeek] (1=Mon..7=Sun) starting from [fromDate] inclusive.
     */
    fun nextOccurrenceOfWeekday(isoDayOfWeek: Int, fromDate: LocalDate = LocalDate.now()): LocalDate {
        val currentIso = fromDate.dayOfWeek.value
        val delta = (isoDayOfWeek - currentIso + 7) % 7
        return fromDate.plusDays(delta.toLong())
    }

    /**
     * Automatically sums duration in minutes for all Present (`attended`) lectures on [dateStr].
     * Uses slot/override/extraSlot start-end times, falling back to 90 minutes when unparseable.
     */
    fun calculateCollegeMinutesForDate(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>
    ): Int {
        val attendedLogs = logs.filter { it.date == dateStr && it.status == "attended" }
        if (attendedLogs.isEmpty()) return 0

        var totalMinutes = 0
        for (log in attendedLogs) {
            val slotId = log.slotId
            val timePair: Pair<String, String>? = when {
                slotId != null && slotId > 0L -> {
                    val ov = overrides.find { it.slotId == slotId && it.date == dateStr }
                    val slot = regularSlots.find { it.id == slotId }
                    if (ov != null) {
                        ov.newStartTime to ov.newEndTime
                    } else if (slot != null) {
                        slot.startTime to slot.endTime
                    } else null
                }
                slotId != null && slotId < 0L -> {
                    val extra = extraSlots.find { it.id == -slotId }
                    extra?.let { it.startTime to it.endTime }
                }
                else -> null
            }

            val mins = if (timePair != null) {
                parseDurationMinutes(timePair.first, timePair.second) ?: 90
            } else {
                90
            }
            totalMinutes += mins
        }
        return totalMinutes
    }

    private fun parseDurationMinutes(startStr: String, endStr: String): Int? {
        return runCatching {
            val start = parseFlexibleTime(startStr) ?: return null
            val end = parseFlexibleTime(endStr) ?: return null
            val diff = ChronoUnit.MINUTES.between(start, end).toInt()
            if (diff in 15..600) diff else null
        }.getOrNull()
    }

    private fun parseFlexibleTime(raw: String): LocalTime? {
        val cleaned = raw.trim()
        val formats = listOf(
            DateTimeFormatter.ofPattern("HH:mm"),
            DateTimeFormatter.ofPattern("H:mm"),
            DateTimeFormatter.ofPattern("hh:mm a"),
            DateTimeFormatter.ofPattern("h:mm a")
        )
        for (fmt in formats) {
            val parsed = runCatching { LocalTime.parse(cleaned.uppercase(), fmt) }.getOrNull()
            if (parsed != null) return parsed
        }
        return runCatching { LocalTime.parse(cleaned) }.getOrNull()
    }

    /**
     * Resolves Present (`attended`) lecture logs on [dateStr] into chronological AutoCollegeBlock items.
     */
    fun buildAutoCollegeBlocksForDate(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>
    ): List<TimelineBlockItem.AutoCollegeBlock> {
        val attendedLogs = logs.filter { it.date == dateStr && it.status == "attended" }
        if (attendedLogs.isEmpty()) return emptyList()

        val result = mutableListOf<TimelineBlockItem.AutoCollegeBlock>()
        var fallbackCursor = 9 * 60 // 09:00 AM fallback start if unparseable

        for (log in attendedLogs) {
            val subject = subjects.find { it.id == log.subjectId }
            val subjectLabel = subject?.name ?: "College Lecture"
            val slotId = log.slotId

            var room = "Campus"
            val timePair: Pair<String, String>? = when {
                slotId != null && slotId > 0L -> {
                    val ov = overrides.find { it.slotId == slotId && it.date == dateStr }
                    val slot = regularSlots.find { it.id == slotId }
                    if (ov != null) {
                        room = ov.newRoomNo ?: slot?.roomNo ?: "Campus"
                        ov.newStartTime to ov.newEndTime
                    } else if (slot != null) {
                        room = slot.roomNo
                        slot.startTime to slot.endTime
                    } else null
                }
                slotId != null && slotId < 0L -> {
                    val extra = extraSlots.find { it.id == -slotId }
                    extra?.let {
                        room = it.roomNo
                        it.startTime to it.endTime
                    }
                }
                else -> null
            }

            val parsedRange = timePair?.let { (s, e) ->
                val startT = parseFlexibleTime(s)
                val endT = parseFlexibleTime(e)
                if (startT != null && endT != null) {
                    val sMin = startT.hour * 60 + startT.minute
                    val eMin = endT.hour * 60 + endT.minute
                    if (eMin > sMin && (eMin - sMin) in 15..600) sMin to eMin else null
                } else null
            }

            if (parsedRange != null) {
                result.add(
                    TimelineBlockItem.AutoCollegeBlock(
                        key = "college_${log.id}_${parsedRange.first}",
                        subjectName = subjectLabel,
                        roomNo = room,
                        startMinute = parsedRange.first,
                        endMinute = parsedRange.second,
                        isEstimatedTime = false
                    )
                )
            } else {
                val startMin = fallbackCursor.coerceAtMost(22 * 60)
                val endMin = (startMin + 90).coerceAtMost(24 * 60)
                fallbackCursor = endMin
                result.add(
                    TimelineBlockItem.AutoCollegeBlock(
                        key = "college_${log.id}_est",
                        subjectName = subjectLabel,
                        roomNo = room,
                        startMinute = startMin,
                        endMinute = endMin,
                        isEstimatedTime = true
                    )
                )
            }
        }
        return result.sortedBy { it.startMinute }
    }

    /**
     * Builds the DailyTimeSummary for [dateStr] directly from auto-linked Present lectures + TimeBlockEntity rows.
     */
    fun buildDailyTimeSummaryFromBlocks(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        timeBlocks: List<TimeBlockEntity>
    ): DailyTimeSummary {
        val dayBlocks = timeBlocks.filter { it.date == dateStr }
        fun sumBucket(bucket: TimeLogBucket): Int =
            dayBlocks.filter { it.bucket == bucket.key }
                .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(0) }

        return DailyTimeSummary(
            date = dateStr,
            collegeMinutes = calculateCollegeMinutesForDate(dateStr, logs, regularSlots, extraSlots, overrides),
            selfStudyMinutes = sumBucket(TimeLogBucket.SELF_STUDY),
            skillsMinutes = sumBucket(TimeLogBucket.SKILLS),
            roomMinutes = sumBucket(TimeLogBucket.ROOM),
            timepassMinutes = sumBucket(TimeLogBucket.TIMEPASS)
        )
    }

    /**
     * Merges Auto College blocks and Manual TimeBlocks chronologically and inserts
     * GapRow entries wherever two consecutive blocks have >= 30 minutes of untracked time.
     */
    fun buildTimelineRows(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>,
        timeBlocks: List<TimeBlockEntity>
    ): List<TimelineRow> {
        val collegeBlocks = buildAutoCollegeBlocksForDate(
            dateStr = dateStr,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects
        )
        val manualBlocks = timeBlocks
            .filter { it.date == dateStr && it.endMinute > it.startMinute }
            .map { TimelineBlockItem.ManualTimeBlock(it) }

        val merged = (collegeBlocks + manualBlocks).sortedWith(
            compareBy<TimelineBlockItem> { it.startMinute }.thenBy { it.endMinute }
        )

        if (merged.isEmpty()) return emptyList()

        val rows = mutableListOf<TimelineRow>()
        var highWaterEnd = merged.first().endMinute

        merged.forEachIndexed { index, item ->
            if (index > 0 && item.startMinute - highWaterEnd >= 30) {
                rows.add(TimelineRow.GapRow(startMinute = highWaterEnd, endMinute = item.startMinute))
            }
            rows.add(TimelineRow.BlockRow(item))
            if (item.endMinute > highWaterEnd) {
                highWaterEnd = item.endMinute
            }
        }
        return rows
    }

    fun formatMinuteOfDay(minuteOfDay: Int, use24Hour: Boolean = false): String {
        val clamped = minuteOfDay.coerceIn(0, 1440)
        if (clamped == 1440) {
            return if (use24Hour) "24:00" else "12:00 AM"
        }
        val hour24 = clamped / 60
        val min = clamped % 60
        return if (use24Hour) {
            String.format(Locale.ENGLISH, "%02d:%02d", hour24, min)
        } else {
            val amPm = if (hour24 < 12) "AM" else "PM"
            val hour12 = when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
            String.format(Locale.ENGLISH, "%02d:%02d %s", hour12, min, amPm)
        }
    }

    fun quickSuggestionsForBucket(bucket: TimeLogBucket): List<String> = when (bucket) {
        TimeLogBucket.SELF_STUDY -> listOf("Revision", "Numericals", "Exam Prep", "Notes")
        TimeLogBucket.SKILLS -> listOf("Coding", "CAD Practice", "Project Work", "Assignment")
        TimeLogBucket.ROOM -> listOf("Meal / Rest", "Commute", "Laundry / Room", "Nap")
        TimeLogBucket.TIMEPASS -> listOf("Reels / Phone", "YouTube", "Idle Chat", "Gaming")
    }

    fun buildDailyTimeSummary(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        timeLogs: List<TimeLogEntity>
    ): DailyTimeSummary {
        val dayTimeLogs = timeLogs.filter { it.date == dateStr }
        fun sumBucket(bucket: TimeLogBucket): Int =
            dayTimeLogs.filter { it.bucket == bucket.key }.sumOf { it.durationMinutes }.coerceAtLeast(0)

        return DailyTimeSummary(
            date = dateStr,
            collegeMinutes = calculateCollegeMinutesForDate(dateStr, logs, regularSlots, extraSlots, overrides),
            selfStudyMinutes = sumBucket(TimeLogBucket.SELF_STUDY),
            skillsMinutes = sumBucket(TimeLogBucket.SKILLS),
            roomMinutes = sumBucket(TimeLogBucket.ROOM),
            timepassMinutes = sumBucket(TimeLogBucket.TIMEPASS)
        )
    }

    fun formatMinutesCompact(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hrs = safe / 60
        val mins = safe % 60
        return when {
            hrs == 0 -> "${mins}m"
            mins == 0 -> "${hrs}h"
            else -> "${hrs}h ${mins}m"
        }
    }

    fun formatHoursDecimal(totalMinutes: Int): String {
        val hours = totalMinutes.coerceAtLeast(0) / 60.0
        return String.format(Locale.ENGLISH, "%.1fh", hours)
    }

    fun buildEncouragementMessage(
        summary: DailyTimeSummary,
        dailyStudyGoalMinutes: Int = 180
    ): String {
        val goalMins = dailyStudyGoalMinutes.coerceIn(60, 480)
        val leakMins = summary.timepassMinutes
        val studyMins = summary.selfStudyMinutes
        val focusedStudyMins = summary.selfStudyMinutes + summary.skillsMinutes
        val goalLabel = formatHoursDecimal(goalMins)

        return when {
            summary.totalLoggedMinutes == 0 ->
                "Log your first time block to audit today's productive balance."
            leakMins > focusedStudyMins && leakMins >= 45 ->
                "Leak time exceeded Study & Skills today — lock in a 30m revision block."
            focusedStudyMins >= goalMins ->
                "${formatHoursDecimal(focusedStudyMins)} Study & Skills logged — daily $goalLabel goal achieved."
            focusedStudyMins > 0 -> {
                val remaining = (goalMins - focusedStudyMins).coerceAtLeast(15)
                val label = if (summary.skillsMinutes > 0 && studyMins > 0) "Study & Skills"
                else if (studyMins > 0) "Self-Study" else "Skills"
                "${formatHoursDecimal(focusedStudyMins)} $label logged — ${formatMinutesCompact(remaining)} more to hit your $goalLabel goal."
            }
            summary.collegeMinutes > 0 ->
                "${formatHoursDecimal(summary.collegeMinutes)} College logged — add a focused block toward your $goalLabel goal."
            else ->
                "Steady start — log a focused 30m Self-Study block toward your $goalLabel goal."
        }
    }

    fun formatHHmmForDisplay(hhmm: String, use24Hour: Boolean = false): String {
        val parts = hhmm.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 22
        val min = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return formatMinuteOfDay(hour * 60 + min, use24Hour = use24Hour)
    }

    fun evaluateDayHabitLayerState(
        date: LocalDate,
        habits: List<HabitEntity>,
        habitLogs: List<HabitLogEntity>,
        today: LocalDate = LocalDate.now()
    ): DayHabitLayerState {
        val activeHabits = habits.filter { !it.isArchived }
        if (activeHabits.isEmpty() || date.isAfter(today)) {
            return DayHabitLayerState.REST_OR_FUTURE
        }
        val dateStr = date.format(ISO_DATE)
        val logsOnDate = habitLogs.filter { it.date == dateStr }.map { it.habitId }.toSet()

        var scheduledCount = 0
        var scheduledDone = 0
        var bonusDone = 0
        for (h in activeHabits) {
            val anchor = parseAnchorDate(h.anchorDate, today)
            val scheduled = !date.isBefore(anchor) && isHabitScheduledOn(h, date)
            val done = h.id in logsOnDate
            if (scheduled) {
                scheduledCount++
                if (done) scheduledDone++
            } else if (done) {
                bonusDone++
            }
        }

        return when {
            scheduledCount == 0 && bonusDone > 0 -> DayHabitLayerState.ALL_DONE
            scheduledCount == 0 -> DayHabitLayerState.REST_OR_FUTURE
            scheduledDone == scheduledCount -> DayHabitLayerState.ALL_DONE
            scheduledDone > 0 -> DayHabitLayerState.PARTIAL
            date.isBefore(today) -> DayHabitLayerState.MISSED
            else -> DayHabitLayerState.REST_OR_FUTURE
        }
    }

    fun evaluateDayTimeLayerState(
        summary: DailyTimeSummary,
        dailyStudyGoalMinutes: Int = 180
    ): DayTimeLayerState {
        if (summary.totalLoggedMinutes <= 0) return DayTimeLayerState.NO_DATA
        val studyAndSkills = summary.selfStudyMinutes + summary.skillsMinutes
        val leak = summary.timepassMinutes
        val goal = dailyStudyGoalMinutes.coerceIn(60, 480)
        return when {
            studyAndSkills >= goal && studyAndSkills > leak -> DayTimeLayerState.GOAL_MET
            leak > studyAndSkills && leak > 0 -> DayTimeLayerState.LEAK_HIGH
            else -> DayTimeLayerState.BELOW_GOAL
        }
    }

    fun buildDayHabitSnapshot(
        date: LocalDate,
        habits: List<HabitEntity>,
        habitLogs: List<HabitLogEntity>,
        today: LocalDate = LocalDate.now()
    ): DayHabitSnapshot {
        val activeHabits = habits.filter { !it.isArchived }
        val dateStr = date.format(ISO_DATE)
        val logsOnDate = habitLogs.filter { it.date == dateStr }.associateBy { it.habitId }

        var scheduledDone = 0
        var scheduledTotal = 0
        var bonusCount = 0
        val chips = mutableListOf<DayHabitChipItem>()

        for (h in activeHabits) {
            val anchor = parseAnchorDate(h.anchorDate, today)
            val scheduled = !date.isBefore(anchor) && isHabitScheduledOn(h, date)
            val log = logsOnDate[h.id]
            val state = when {
                log != null && scheduled -> {
                    scheduledTotal++
                    scheduledDone++
                    DayHabitChipState.DONE
                }
                log != null && !scheduled -> {
                    bonusCount++
                    DayHabitChipState.BONUS_DONE
                }
                scheduled && date.isBefore(today) -> {
                    scheduledTotal++
                    DayHabitChipState.MISSED
                }
                scheduled -> {
                    scheduledTotal++
                    DayHabitChipState.PENDING
                }
                else -> DayHabitChipState.REST
            }
            chips.add(DayHabitChipItem(habitId = h.id, title = h.title, state = state))
        }

        // Order: DONE -> BONUS -> MISSED -> PENDING -> REST
        val sortedChips = chips.sortedBy {
            when (it.state) {
                DayHabitChipState.DONE -> 0
                DayHabitChipState.BONUS_DONE -> 1
                DayHabitChipState.MISSED -> 2
                DayHabitChipState.PENDING -> 3
                DayHabitChipState.REST -> 4
            }
        }

        return DayHabitSnapshot(
            scheduledDone = scheduledDone,
            scheduledTotal = scheduledTotal,
            bonusCount = bonusCount,
            chips = sortedChips
        )
    }

    fun computeSevenDayInsights(
        endDate: LocalDate = LocalDate.now(),
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        timeBlocks: List<TimeBlockEntity>,
        habits: List<HabitEntity>,
        habitLogs: List<HabitLogEntity>,
        dailyStudyGoalMinutes: Int = 180
    ): SevenDayInsights {
        val activeHabits = habits.filter { !it.isArchived }
        val dateRange = (6 downTo 0).map { endDate.minusDays(it.toLong()) }
        val dateStrSet = dateRange.map { it.format(ISO_DATE) }.toSet()

        val barPoints = mutableListOf<SevenDayBarPoint>()
        var totalStudyAndSkills = 0
        var totalLeak = 0
        var totalScheduledHabits = 0
        var totalDoneScheduledHabits = 0

        for (d in dateRange) {
            val dStr = d.format(ISO_DATE)
            val summary = buildDailyTimeSummaryFromBlocks(
                dateStr = dStr,
                logs = logs,
                regularSlots = regularSlots,
                extraSlots = extraSlots,
                overrides = overrides,
                timeBlocks = timeBlocks
            )
            totalStudyAndSkills += (summary.selfStudyMinutes + summary.skillsMinutes)
            totalLeak += summary.timepassMinutes

            // Habit completion rate tally across the 7-day window
            val doneIds = habitLogs.filter { it.date == dStr }.map { it.habitId }.toSet()
            for (h in activeHabits) {
                val anchor = parseAnchorDate(h.anchorDate, endDate)
                if (!d.isBefore(anchor) && isHabitScheduledOn(h, d)) {
                    totalScheduledHabits++
                    if (h.id in doneIds) totalDoneScheduledHabits++
                }
            }

            barPoints.add(
                SevenDayBarPoint(
                    date = d,
                    dayShortLabel = d.dayOfWeek.name.take(3).lowercase(Locale.ENGLISH)
                        .replaceFirstChar { it.titlecase(Locale.ENGLISH) }.take(2),
                    productiveMinutes = summary.productiveMinutes,
                    studyAndSkillsMinutes = summary.selfStudyMinutes + summary.skillsMinutes,
                    leakMinutes = summary.timepassMinutes,
                    totalLoggedMinutes = summary.totalLoggedMinutes
                )
            )
        }

        // Peak Focus Window from TimeBlockEntity.startMinute over last 7 days for SELF_STUDY + SKILLS
        val windowTotals = mutableMapOf(
            PeakFocusWindow.MORNING to 0,
            PeakFocusWindow.AFTERNOON to 0,
            PeakFocusWindow.EVENING to 0,
            PeakFocusWindow.NIGHT to 0
        )
        timeBlocks
            .filter {
                it.date in dateStrSet &&
                    (it.bucket == TimeLogBucket.SELF_STUDY.key || it.bucket == TimeLogBucket.SKILLS.key) &&
                    it.endMinute > it.startMinute
            }
            .forEach { blk ->
                val dur = (blk.endMinute - blk.startMinute).coerceAtLeast(0)
                val startHour = (blk.startMinute / 60).coerceIn(0, 23)
                val window = when (startHour) {
                    in 5..11 -> PeakFocusWindow.MORNING
                    in 12..16 -> PeakFocusWindow.AFTERNOON
                    in 17..20 -> PeakFocusWindow.EVENING
                    else -> PeakFocusWindow.NIGHT
                }
                windowTotals[window] = (windowTotals[window] ?: 0) + dur
            }

        val peakEntry = windowTotals.maxByOrNull { it.value }
        val peakWindow = if (peakEntry != null && peakEntry.value > 0) peakEntry.key else null

        val habitRate = if (totalScheduledHabits > 0) {
            ((totalDoneScheduledHabits * 100.0) / totalScheduledHabits).toInt().coerceIn(0, 100)
        } else null

        return SevenDayInsights(
            days = barPoints,
            peakWindow = peakWindow,
            avgStudyMinutesPerDay = totalStudyAndSkills / 7,
            habitCompletionRatePercent = habitRate,
            totalLeakMinutes = totalLeak,
            weeklyStudyTotalMinutes = totalStudyAndSkills,
            dailyGoalMinutes = dailyStudyGoalMinutes.coerceIn(60, 480)
        )
    }

    fun recurrenceLabel(habit: HabitEntity): String {
        if (habit.isAlternateDay) return "Every 2nd Day"
        val days = parseDaysOfWeek(habit.daysOfWeekCsv)
        if (days.size == 7) return "Daily"
        if (days == setOf(1, 2, 3, 4, 5)) return "Weekdays"
        if (days == setOf(6, 7)) return "Weekends"
        val names = mapOf(
            1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun"
        )
        return days.sorted().mapNotNull { names[it] }.joinToString(", ")
    }
}

enum class AuditCalendarLayer(val label: String, val testTag: String) {
    ATTENDANCE("Attendance", "calendar_layer_attendance"),
    HABITS("Habits", "calendar_layer_habits"),
    TIME("Time", "calendar_layer_time")
}

enum class DayHabitLayerState {
    ALL_DONE,
    PARTIAL,
    MISSED,
    REST_OR_FUTURE
}

enum class DayTimeLayerState {
    GOAL_MET,
    BELOW_GOAL,
    LEAK_HIGH,
    NO_DATA
}

enum class DayHabitChipState {
    DONE,
    BONUS_DONE,
    MISSED,
    PENDING,
    REST
}

data class DayHabitChipItem(
    val habitId: Long,
    val title: String,
    val state: DayHabitChipState
)

data class DayHabitSnapshot(
    val scheduledDone: Int,
    val scheduledTotal: Int,
    val bonusCount: Int,
    val chips: List<DayHabitChipItem>
)

enum class PeakFocusWindow(val label: String) {
    MORNING("Morning (05–12)"),
    AFTERNOON("Afternoon (12–17)"),
    EVENING("Evening (17–21)"),
    NIGHT("Night (21–05)")
}

data class SevenDayBarPoint(
    val date: LocalDate,
    val dayShortLabel: String,
    val productiveMinutes: Int,
    val studyAndSkillsMinutes: Int,
    val leakMinutes: Int,
    val totalLoggedMinutes: Int
)

data class SevenDayInsights(
    val days: List<SevenDayBarPoint>,
    val peakWindow: PeakFocusWindow?,
    val avgStudyMinutesPerDay: Int,
    val habitCompletionRatePercent: Int?,
    val totalLeakMinutes: Int,
    val weeklyStudyTotalMinutes: Int,
    val dailyGoalMinutes: Int
)
