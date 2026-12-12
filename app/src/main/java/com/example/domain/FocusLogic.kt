package com.example.domain

import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimeCategoryEntity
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

enum class TimeImpactType(val key: String, val label: String, val shortLabel: String) {
    PRODUCTIVE("PRODUCTIVE", "Core / Growth", "Core"),
    ESSENTIAL("ESSENTIAL", "Essential / Routine", "Essential"),
    RECHARGE("RECHARGE", "Recharge / Leisure", "Recharge"),
    SLEEP("SLEEP", "Sleep / Rest", "Sleep"),
    LEAK("LEAK", "Unplanned Drift", "Drift");

    companion object {
        fun fromKey(key: String?): TimeImpactType? =
            entries.find { it.key.equals(key?.trim(), ignoreCase = true) }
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
    val timepassMinutes: Int,
    val productiveOtherMinutes: Int = 0,
    val essentialMinutes: Int = roomMinutes,
    val sleepMinutes: Int = 0,
    val nightSleepMinutes: Int = 0,
    val rawRechargeMinutes: Int = 0,
    val rechargeBudgetMinutes: Int = 120,
    val normalRechargeMinutes: Int = minOf(rawRechargeMinutes, rechargeBudgetMinutes.coerceAtLeast(0)),
    val overflowDriftMinutes: Int = (rawRechargeMinutes - rechargeBudgetMinutes.coerceAtLeast(0)).coerceAtLeast(0),
    val tileBreakdown: List<Pair<String, Int>> = emptyList()
) {
    val productiveMinutes: Int get() = collegeMinutes + selfStudyMinutes + skillsMinutes + productiveOtherMinutes
    val effectiveEssentialMinutes: Int get() = if (essentialMinutes > 0) essentialMinutes else roomMinutes
    val directDriftMinutes: Int get() = timepassMinutes
    val totalDriftMinutes: Int get() = directDriftMinutes + overflowDriftMinutes
    val leakMinutes: Int get() = totalDriftMinutes
    val totalLoggedMinutes: Int get() = productiveMinutes + effectiveEssentialMinutes + sleepMinutes + normalRechargeMinutes + totalDriftMinutes
    val untrackedMinutes: Int get() = (1440 - totalLoggedMinutes).coerceAtLeast(0)
    val hasLoggedData: Boolean get() = totalLoggedMinutes > 0
    val discretionaryTotalMinutes: Int get() = productiveMinutes + totalDriftMinutes
    val isRoutineOnly: Boolean get() = discretionaryTotalMinutes == 0 && (effectiveEssentialMinutes > 0 || sleepMinutes > 0 || normalRechargeMinutes > 0)

    /**
     * Target-First Focus Balance % Formula (v2.4.3):
     * Core / (Core + totalDrift) * 100.
     * Essential (Cooking, Commute, Market, Room), Sleep, and Normal Recharge (within budget)
     * NEVER penalize or artificially inflate efficiency.
     * Returns null when Core + totalDrift == 0 so UI displays "Routine Only" or "--%".
     */
    val productiveRatioPercent: Int?
        get() = if (discretionaryTotalMinutes > 0) {
            ((productiveMinutes * 100.0) / discretionaryTotalMinutes).toInt().coerceIn(0, 100)
        } else {
            null
        }

    val focusBalancePercent: Int? get() = productiveRatioPercent
}

sealed interface TimelineBlockItem {
    val startMinute: Int
    val endMinute: Int
    val isOvernight: Boolean get() = false
    val durationMinutes: Int
        get() = if (isOvernight && startMinute > endMinute) {
            (1440 - startMinute) + endMinute
        } else {
            (endMinute - startMinute).coerceAtLeast(0)
        }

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
        override val isOvernight: Boolean get() = block.isOvernight && block.startMinute > block.endMinute
        override val durationMinutes: Int get() = FocusLogic.resolveDurationMinutes(block)
    }
}

sealed interface TimelineRow {
    data class BlockRow(val item: TimelineBlockItem) : TimelineRow
    data class GapRow(val startMinute: Int, val endMinute: Int) : TimelineRow {
        val gapMinutes: Int get() = (endMinute - startMinute).coerceAtLeast(0)
    }
    data class CancelledClassGapRow(
        val key: String,
        val subjectName: String,
        val startMinute: Int,
        val endMinute: Int
    ) : TimelineRow {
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

    fun defaultRechargeCategories(): List<TimeCategoryEntity> = listOf(
        TimeCategoryEntity(name = "YouTube / Media", impactType = TimeImpactType.RECHARGE.key, colorHex = "#0EA5E9", isDefault = true, isHidden = false, sortOrder = 11),
        TimeCategoryEntity(name = "Walk / Relax", impactType = TimeImpactType.RECHARGE.key, colorHex = "#10B981", isDefault = true, isHidden = false, sortOrder = 12),
        TimeCategoryEntity(name = "Entertainment", impactType = TimeImpactType.RECHARGE.key, colorHex = "#38BDF8", isDefault = true, isHidden = false, sortOrder = 13)
    )

    fun defaultTimeCategories(): List<TimeCategoryEntity> = listOf(
        TimeCategoryEntity(name = "Self-Study", impactType = TimeImpactType.PRODUCTIVE.key, colorHex = "#22C55E", isDefault = true, isHidden = false, sortOrder = 0),
        TimeCategoryEntity(name = "Skills", impactType = TimeImpactType.PRODUCTIVE.key, colorHex = "#F59E0B", isDefault = true, isHidden = false, sortOrder = 1),
        TimeCategoryEntity(name = "Workout", impactType = TimeImpactType.PRODUCTIVE.key, colorHex = "#14B8A6", isDefault = true, isHidden = false, sortOrder = 2),
        TimeCategoryEntity(name = "Cooking", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#F97316", isDefault = true, isHidden = false, sortOrder = 3),
        TimeCategoryEntity(name = "Meals / Lunch", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#EAB308", isDefault = true, isHidden = false, sortOrder = 4),
        TimeCategoryEntity(name = "Commute", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#3B82F6", isDefault = true, isHidden = false, sortOrder = 5),
        TimeCategoryEntity(name = "Room", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#64748B", isDefault = true, isHidden = false, sortOrder = 6),
        TimeCategoryEntity(name = "Market / Outing", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#06B6D4", isDefault = true, isHidden = false, sortOrder = 7),
        TimeCategoryEntity(name = "Friends / Family", impactType = TimeImpactType.ESSENTIAL.key, colorHex = "#EC4899", isDefault = true, isHidden = false, sortOrder = 8),
        TimeCategoryEntity(name = "Night Sleep", impactType = TimeImpactType.SLEEP.key, colorHex = "#6366F1", isDefault = true, isHidden = false, sortOrder = 9),
        TimeCategoryEntity(name = "Afternoon Nap", impactType = TimeImpactType.SLEEP.key, colorHex = "#8B5CF6", isDefault = true, isHidden = false, sortOrder = 10)
    ) + defaultRechargeCategories() + listOf(
        TimeCategoryEntity(name = "Timepass", impactType = TimeImpactType.LEAK.key, colorHex = "#EF4444", isDefault = true, isHidden = false, sortOrder = 14)
    )

    fun resolveCategoryName(block: TimeBlockEntity): String {
        if (block.categoryName.isNotBlank()) return block.categoryName
        return when (block.bucket.uppercase(Locale.ENGLISH)) {
            TimeLogBucket.SELF_STUDY.key -> "Self-Study"
            TimeLogBucket.SKILLS.key -> "Skills"
            TimeLogBucket.ROOM.key -> "Room"
            TimeLogBucket.TIMEPASS.key -> "Timepass"
            else -> "Self-Study"
        }
    }

    fun resolveImpactType(block: TimeBlockEntity): TimeImpactType {
        TimeImpactType.fromKey(block.impactType)?.let { return it }
        return when (block.bucket.uppercase(Locale.ENGLISH)) {
            TimeLogBucket.SELF_STUDY.key, TimeLogBucket.SKILLS.key -> TimeImpactType.PRODUCTIVE
            TimeLogBucket.ROOM.key -> TimeImpactType.ESSENTIAL
            TimeLogBucket.TIMEPASS.key -> TimeImpactType.LEAK
            else -> TimeImpactType.PRODUCTIVE
        }
    }

    fun resolveDurationMinutes(block: TimeBlockEntity): Int {
        if (block.durationMinutes > 0) return block.durationMinutes
        return computeDurationMinutes(block.startMinute, block.endMinute, block.isOvernight)
    }

    fun computeDurationMinutes(startMinute: Int, endMinute: Int, isOvernight: Boolean): Int {
        val s = startMinute.coerceIn(0, 1439)
        val e = endMinute.coerceIn(0, 1440)
        return when {
            isOvernight && s > e -> (1440 - s) + e
            isOvernight && s == e -> 0
            e > s -> e - s
            else -> 0
        }
    }

    fun legacyBucketFor(categoryName: String, impactType: TimeImpactType): String {
        val lower = categoryName.trim().lowercase(Locale.ENGLISH)
        return when {
            lower == "skills" || lower.contains("skill") -> TimeLogBucket.SKILLS.key
            impactType == TimeImpactType.PRODUCTIVE -> TimeLogBucket.SELF_STUDY.key
            impactType == TimeImpactType.ESSENTIAL ||
                impactType == TimeImpactType.SLEEP ||
                impactType == TimeImpactType.RECHARGE -> TimeLogBucket.ROOM.key
            impactType == TimeImpactType.LEAK -> TimeLogBucket.TIMEPASS.key
            else -> TimeLogBucket.SELF_STUDY.key
        }
    }

    fun defaultColorHexForImpact(impactType: TimeImpactType): String = when (impactType) {
        TimeImpactType.PRODUCTIVE -> "#22C55E"
        TimeImpactType.ESSENTIAL -> "#F97316"
        TimeImpactType.RECHARGE -> "#0EA5E9"
        TimeImpactType.SLEEP -> "#6366F1"
        TimeImpactType.LEAK -> "#EF4444"
    }

    /**
     * Builds the 24-hour 4-Tier Balanced DailyTimeSummary for [dateStr] directly from auto-linked
     * Present lectures + TimeBlockEntity rows, applying [dailyRechargeBudgetMinutes] overflow math.
     */
    fun buildDailyTimeSummaryFromBlocks(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        timeBlocks: List<TimeBlockEntity>,
        dailyRechargeBudgetMinutes: Int = 120
    ): DailyTimeSummary {
        val collegeMins = calculateCollegeMinutesForDate(dateStr, logs, regularSlots, extraSlots, overrides)
        val dayBlocks = timeBlocks.filter { it.date == dateStr }
        val budgetMins = dailyRechargeBudgetMinutes.coerceIn(30, 240)

        var selfStudyMins = 0
        var skillsMins = 0
        var productiveOtherMins = 0
        var essentialMins = 0
        var sleepMins = 0
        var nightSleepMins = 0
        var rawRechargeMins = 0
        var directDriftMins = 0

        val tileMap = linkedMapOf<String, Int>()
        if (collegeMins > 0) {
            tileMap["College"] = collegeMins
        }

        for (blk in dayBlocks) {
            val dur = resolveDurationMinutes(blk)
            if (dur <= 0) continue
            val catName = resolveCategoryName(blk)
            val impact = resolveImpactType(blk)
            tileMap[catName] = (tileMap[catName] ?: 0) + dur

            when (impact) {
                TimeImpactType.PRODUCTIVE -> {
                    when {
                        catName.equals("Self-Study", ignoreCase = true) ||
                            (blk.categoryName.isBlank() && blk.bucket == TimeLogBucket.SELF_STUDY.key) ->
                            selfStudyMins += dur
                        catName.equals("Skills", ignoreCase = true) ||
                            (blk.categoryName.isBlank() && blk.bucket == TimeLogBucket.SKILLS.key) ->
                            skillsMins += dur
                        else -> productiveOtherMins += dur
                    }
                }
                TimeImpactType.ESSENTIAL -> essentialMins += dur
                TimeImpactType.RECHARGE -> rawRechargeMins += dur
                TimeImpactType.SLEEP -> {
                    sleepMins += dur
                    if (catName.equals("Night Sleep", ignoreCase = true) || blk.isOvernight) {
                        nightSleepMins += dur
                    }
                }
                TimeImpactType.LEAK -> directDriftMins += dur
            }
        }

        val normalRechargeMins = minOf(rawRechargeMins, budgetMins)
        val overflowDriftMins = (rawRechargeMins - budgetMins).coerceAtLeast(0)

        val sortedBreakdown = tileMap.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

        return DailyTimeSummary(
            date = dateStr,
            collegeMinutes = collegeMins,
            selfStudyMinutes = selfStudyMins,
            skillsMinutes = skillsMins,
            roomMinutes = essentialMins,
            timepassMinutes = directDriftMins,
            productiveOtherMinutes = productiveOtherMins,
            essentialMinutes = essentialMins,
            sleepMinutes = sleepMins,
            nightSleepMinutes = nightSleepMins,
            rawRechargeMinutes = rawRechargeMins,
            rechargeBudgetMinutes = budgetMins,
            normalRechargeMinutes = normalRechargeMins,
            overflowDriftMinutes = overflowDriftMins,
            tileBreakdown = sortedBreakdown
        )
    }

    /**
     * Resolves CANCELLED attendance periods on [dateStr] whose slot window is NOT yet >= 50% covered
     * by manual TimeBlockEntity entries, so the user can 1-tap log what they did in that free slot.
     */
    fun buildUncoveredCancelledClassGapsForDate(
        dateStr: String,
        logs: List<AttendanceLogEntity>,
        regularSlots: List<TimetableSlotEntity>,
        extraSlots: List<ExtraSlotEntity>,
        overrides: List<RescheduleOverrideEntity>,
        subjects: List<SubjectEntity>,
        timeBlocks: List<TimeBlockEntity>
    ): List<TimelineRow.CancelledClassGapRow> {
        val cancelledLogs = logs.filter {
            it.date == dateStr && (
                it.status.equals("cancelled_by_faculty", ignoreCase = true) ||
                    it.status.equals("cancelled", ignoreCase = true)
                )
        }
        if (cancelledLogs.isEmpty()) return emptyList()

        val daytimeManualRanges = timeBlocks
            .filter { it.date == dateStr && !(it.isOvernight && it.startMinute > it.endMinute) && it.endMinute > it.startMinute }
            .map { it.startMinute to it.endMinute }

        val gaps = mutableListOf<TimelineRow.CancelledClassGapRow>()
        for (log in cancelledLogs) {
            val slotId = log.slotId
            val timePair: Pair<String, String>? = when {
                slotId != null && slotId > 0L -> {
                    val ov = overrides.find { it.slotId == slotId && it.date == dateStr }
                    val slot = regularSlots.find { it.id == slotId }
                    if (ov != null) ov.newStartTime to ov.newEndTime
                    else if (slot != null) slot.startTime to slot.endTime
                    else null
                }
                slotId != null && slotId < 0L -> {
                    val extra = extraSlots.find { it.id == -slotId }
                    extra?.let { it.startTime to it.endTime }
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
            } ?: continue

            val slotLen = (parsedRange.second - parsedRange.first).coerceAtLeast(1)
            val overlaps = daytimeManualRanges
                .mapNotNull { (ms, me) ->
                    val os = maxOf(parsedRange.first, ms)
                    val oe = minOf(parsedRange.second, me)
                    if (oe > os) os to oe else null
                }
                .sortedBy { it.first }

            // Compute union coverage length inside [slotStart, slotEnd]
            var covered = 0
            var curS = -1
            var curE = -1
            for ((os, oe) in overlaps) {
                if (curS == -1) {
                    curS = os
                    curE = oe
                } else if (os <= curE) {
                    curE = maxOf(curE, oe)
                } else {
                    covered += (curE - curS)
                    curS = os
                    curE = oe
                }
            }
            if (curS != -1) covered += (curE - curS)

            // Skip if manual blocks already cover >= 50% of this cancelled class window
            if (covered * 2 >= slotLen) continue

            val subjectLabel = subjects.find { it.id == log.subjectId }?.name ?: "College Lecture"
            gaps.add(
                TimelineRow.CancelledClassGapRow(
                    key = "cancelled_${log.id}_${parsedRange.first}",
                    subjectName = subjectLabel,
                    startMinute = parsedRange.first,
                    endMinute = parsedRange.second
                )
            )
        }
        return gaps.sortedBy { it.startMinute }
    }

    /**
     * Merges Overnight Sleep blocks (pinned cleanly at the very top of the day), Auto College blocks,
     * Manual daytime TimeBlocks, and uncovered Cancelled Class gap hooks chronologically,
     * inserting GapRow entries wherever consecutive daytime items have >= 30 minutes of untracked time.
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
        val dayBlocks = timeBlocks.filter { it.date == dateStr && resolveDurationMinutes(it) > 0 }
        val overnightBlocks = dayBlocks
            .filter { it.isOvernight && it.startMinute > it.endMinute }
            .sortedBy { it.endMinute }
            .map { TimelineBlockItem.ManualTimeBlock(it) }

        val collegeBlocks = buildAutoCollegeBlocksForDate(
            dateStr = dateStr,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects
        )
        val daytimeManualBlocks = dayBlocks
            .filter { !(it.isOvernight && it.startMinute > it.endMinute) && it.endMinute > it.startMinute }
            .map { TimelineBlockItem.ManualTimeBlock(it) }

        val cancelledGaps = buildUncoveredCancelledClassGapsForDate(
            dateStr = dateStr,
            logs = logs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects,
            timeBlocks = timeBlocks
        )

        val rows = mutableListOf<TimelineRow>()

        // 1. Overnight sleep blocks sit cleanly at the top (Wake-to-Sleep 24h flow)
        overnightBlocks.forEach { rows.add(TimelineRow.BlockRow(it)) }

        // 2. Chronological daytime events (Blocks + Cancelled Class Gap Hooks)
        data class DaytimeEntry(val start: Int, val end: Int, val row: TimelineRow)
        val daytimeEntries = mutableListOf<DaytimeEntry>()
        collegeBlocks.forEach { daytimeEntries.add(DaytimeEntry(it.startMinute, it.endMinute, TimelineRow.BlockRow(it))) }
        daytimeManualBlocks.forEach { daytimeEntries.add(DaytimeEntry(it.startMinute, it.endMinute, TimelineRow.BlockRow(it))) }
        cancelledGaps.forEach { daytimeEntries.add(DaytimeEntry(it.startMinute, it.endMinute, it)) }

        val sortedDaytime = daytimeEntries.sortedWith(compareBy<DaytimeEntry> { it.start }.thenBy { it.end })
        if (sortedDaytime.isEmpty()) return rows

        var highWaterEnd = sortedDaytime.first().end
        sortedDaytime.forEachIndexed { index, entry ->
            if (index > 0 && entry.start - highWaterEnd >= 30) {
                rows.add(TimelineRow.GapRow(startMinute = highWaterEnd, endMinute = entry.start))
            }
            rows.add(entry.row)
            if (entry.end > highWaterEnd) {
                highWaterEnd = entry.end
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

    fun defaultSuggestionsForCategory(categoryName: String, impactType: TimeImpactType): List<String> {
        val lower = categoryName.trim().lowercase(Locale.ENGLISH)
        return when {
            lower.contains("self-study") || lower.contains("study") -> listOf("Revision", "Numericals", "Exam Prep", "Notes", "PYQ Practice")
            lower.contains("skill") -> listOf("Coding", "CAD Practice", "Project Work", "Assignment", "Reading")
            lower.contains("workout") || lower.contains("gym") -> listOf("Gym", "Home Workout", "Running", "Stretch", "Walk")
            lower.contains("cook") -> listOf("Breakfast", "Lunch", "Dinner", "Tea / Chai", "Prep")
            lower.contains("meal") || lower.contains("lunch") -> listOf("Breakfast", "Lunch", "Dinner", "Snacks", "Mess / Canteen")
            lower.contains("commute") || lower.contains("travel") -> listOf("To College", "Back to Room", "Auto / Bus", "Walk", "Station")
            lower.contains("market") || lower.contains("outing") -> listOf("Groceries", "Market", "Walk", "Stationery", "Errands")
            lower.contains("friend") || lower.contains("family") -> listOf("Friends Chat", "Family Call", "Hangout", "Dinner Out", "Tea Break")
            lower.contains("room") -> listOf("Room Clean", "Laundry", "Organizing", "Bath / Ready", "Rest")
            lower.contains("night sleep") -> listOf("Night Sleep", "Deep Sleep", "Early Sleep", "Late Sleep")
            lower.contains("nap") || impactType == TimeImpactType.SLEEP -> listOf("Afternoon Nap", "Power Nap", "Short Rest")
            lower.contains("youtube") || lower.contains("media") -> listOf("YouTube", "Podcast", "Tech Video", "Music", "Documentary")
            lower.contains("walk") || lower.contains("relax") -> listOf("Evening Walk", "Terrace Break", "Chai & Relax", "Music Break")
            lower.contains("entertainment") || impactType == TimeImpactType.RECHARGE -> listOf("Series / Movie", "Cricket Match", "Gaming Break", "Music", "Relaxing")
            impactType == TimeImpactType.LEAK -> listOf("Reels / Scrolling", "Endless Shorts", "Idle Phone", "Distracted Browsing")
            impactType == TimeImpactType.PRODUCTIVE -> listOf("Focused Session", "Practice", "Deep Work", "Review")
            else -> listOf("Routine", "Daily Chore", "Break", "Errand")
        }
    }

    /**
     * Combines up to 5 recent user-typed titles for [categoryName] with sensible category defaults.
     */
    fun autoLearningChipsForCategory(
        categoryName: String,
        impactType: TimeImpactType,
        allTimeBlocks: List<TimeBlockEntity>,
        limit: Int = 5
    ): List<String> {
        val recent = allTimeBlocks
            .asSequence()
            .filter { resolveCategoryName(it).equals(categoryName, ignoreCase = true) }
            .sortedByDescending { it.createdAt }
            .map { it.title.trim() }
            .filter { it.isNotBlank() && !it.equals(categoryName, ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.ENGLISH) }
            .take(limit)
            .toList()

        val defaults = defaultSuggestionsForCategory(categoryName, impactType)
        val combined = linkedMapOf<String, String>()
        recent.forEach { combined[it.lowercase(Locale.ENGLISH)] = it }
        defaults.forEach {
            if (combined.size < limit) {
                combined.putIfAbsent(it.lowercase(Locale.ENGLISH), it)
            }
        }
        return combined.values.take(limit)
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
        val leakMins = summary.leakMinutes
        val studyMins = summary.selfStudyMinutes
        val focusedStudyMins = summary.selfStudyMinutes + summary.skillsMinutes
        val goalLabel = formatHoursDecimal(goalMins)

        return when {
            summary.totalLoggedMinutes == 0 ->
                "Log your sleep, routines, or study blocks to audit your 24 hours."
            summary.isRoutineOnly ->
                "${formatHoursDecimal(summary.effectiveEssentialMinutes + summary.sleepMinutes + summary.normalRechargeMinutes)} routine, sleep & recharge logged — add a focused block toward your $goalLabel goal."
            summary.overflowDriftMinutes > 0 && leakMins > focusedStudyMins ->
                "Recharge crossed budget by ${formatMinutesCompact(summary.overflowDriftMinutes)} (total drift ${formatMinutesCompact(leakMins)}) — lock in a 30m study block."
            leakMins > focusedStudyMins && leakMins >= 45 ->
                "Unplanned drift exceeded Study & Skills today — lock in a 30m revision block."
            focusedStudyMins >= goalMins ->
                "${formatHoursDecimal(focusedStudyMins)} Core Study & Skills logged — daily $goalLabel goal achieved."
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
        val drift = summary.totalDriftMinutes
        val goal = dailyStudyGoalMinutes.coerceIn(60, 480)
        return when {
            studyAndSkills >= goal && studyAndSkills > drift -> DayTimeLayerState.GOAL_MET
            drift > studyAndSkills && drift > 0 -> DayTimeLayerState.LEAK_HIGH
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
        dailyStudyGoalMinutes: Int = 180,
        historyDays: Int = 7,
        dailyRechargeBudgetMinutes: Int = 120
    ): SevenDayInsights {
        val spanDays = historyDays.coerceIn(7, 90)
        val activeHabits = habits.filter { !it.isArchived }
        val dateRange = ((spanDays - 1) downTo 0).map { endDate.minusDays(it.toLong()) }
        val last7Dates = dateRange.takeLast(7)
        val last7DateStrSet = last7Dates.map { it.format(ISO_DATE) }.toSet()

        val barPoints = mutableListOf<SevenDayBarPoint>()
        var totalStudyAndSkills7d = 0
        var totalDrift7d = 0
        var totalRecharge7d = 0
        var totalNightSleep7d = 0
        var sleepLoggedDays7d = 0
        var totalScheduledHabits7d = 0
        var totalDoneScheduledHabits7d = 0

        for (d in dateRange) {
            val dStr = d.format(ISO_DATE)
            val summary = buildDailyTimeSummaryFromBlocks(
                dateStr = dStr,
                logs = logs,
                regularSlots = regularSlots,
                extraSlots = extraSlots,
                overrides = overrides,
                timeBlocks = timeBlocks,
                dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes
            )

            if (dStr in last7DateStrSet) {
                totalStudyAndSkills7d += (summary.selfStudyMinutes + summary.skillsMinutes)
                totalDrift7d += summary.totalDriftMinutes
                totalRecharge7d += summary.normalRechargeMinutes
                val sleepForAvg = if (summary.nightSleepMinutes > 0) summary.nightSleepMinutes else summary.sleepMinutes
                if (sleepForAvg > 0) {
                    totalNightSleep7d += sleepForAvg
                    sleepLoggedDays7d++
                }

                // Habit completion rate tally across the 7-day window
                val doneIds = habitLogs.filter { it.date == dStr }.map { it.habitId }.toSet()
                for (h in activeHabits) {
                    val anchor = parseAnchorDate(h.anchorDate, endDate)
                    if (!d.isBefore(anchor) && isHabitScheduledOn(h, d)) {
                        totalScheduledHabits7d++
                        if (h.id in doneIds) totalDoneScheduledHabits7d++
                    }
                }
            }

            barPoints.add(
                SevenDayBarPoint(
                    date = d,
                    dayShortLabel = d.dayOfWeek.name.take(3).lowercase(Locale.ENGLISH)
                        .replaceFirstChar { it.titlecase(Locale.ENGLISH) }.take(2),
                    productiveMinutes = summary.productiveMinutes,
                    studyAndSkillsMinutes = summary.selfStudyMinutes + summary.skillsMinutes,
                    essentialMinutes = summary.effectiveEssentialMinutes,
                    sleepMinutes = summary.sleepMinutes,
                    nightSleepMinutes = summary.nightSleepMinutes,
                    normalRechargeMinutes = summary.normalRechargeMinutes,
                    overflowDriftMinutes = summary.overflowDriftMinutes,
                    directDriftMinutes = summary.directDriftMinutes,
                    leakMinutes = summary.totalDriftMinutes,
                    totalLoggedMinutes = summary.totalLoggedMinutes
                )
            )
        }

        // Peak Focus Window from productive TimeBlockEntity.startMinute over last 7 days
        val windowTotals = mutableMapOf(
            PeakFocusWindow.MORNING to 0,
            PeakFocusWindow.AFTERNOON to 0,
            PeakFocusWindow.EVENING to 0,
            PeakFocusWindow.NIGHT to 0
        )
        timeBlocks
            .filter {
                it.date in last7DateStrSet &&
                    resolveImpactType(it) == TimeImpactType.PRODUCTIVE &&
                    resolveDurationMinutes(it) > 0
            }
            .forEach { blk ->
                val dur = resolveDurationMinutes(blk)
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

        val habitRate = if (totalScheduledHabits7d > 0) {
            ((totalDoneScheduledHabits7d * 100.0) / totalScheduledHabits7d).toInt().coerceIn(0, 100)
        } else null

        val avgSleepMins = if (sleepLoggedDays7d > 0) totalNightSleep7d / sleepLoggedDays7d else null

        return SevenDayInsights(
            days = barPoints,
            peakWindow = peakWindow,
            avgStudyMinutesPerDay = totalStudyAndSkills7d / 7,
            avgSleepMinutesPerDay = avgSleepMins,
            habitCompletionRatePercent = habitRate,
            totalLeakMinutes = totalDrift7d,
            totalRechargeMinutes = totalRecharge7d,
            weeklyStudyTotalMinutes = totalStudyAndSkills7d,
            dailyGoalMinutes = dailyStudyGoalMinutes.coerceIn(60, 480),
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes.coerceIn(30, 240)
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
    val totalLoggedMinutes: Int,
    val essentialMinutes: Int = 0,
    val sleepMinutes: Int = 0,
    val nightSleepMinutes: Int = 0,
    val normalRechargeMinutes: Int = 0,
    val overflowDriftMinutes: Int = 0,
    val directDriftMinutes: Int = 0
)

data class SevenDayInsights(
    val days: List<SevenDayBarPoint>,
    val peakWindow: PeakFocusWindow?,
    val avgStudyMinutesPerDay: Int,
    val habitCompletionRatePercent: Int?,
    val totalLeakMinutes: Int,
    val weeklyStudyTotalMinutes: Int,
    val dailyGoalMinutes: Int,
    val avgSleepMinutesPerDay: Int? = null,
    val totalRechargeMinutes: Int = 0,
    val dailyRechargeBudgetMinutes: Int = 120
)
