package com.example.ui.screens.audit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimeCategoryEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.domain.DayHabitChipState
import com.example.domain.FocusLogic
import com.example.domain.SevenDayInsights
import com.example.domain.TimeImpactType
import com.example.ui.screens.focus.EssentialAccentColor
import com.example.ui.screens.focus.RechargeAccentColor
import com.example.ui.screens.focus.SleepAccentColor
import com.example.ui.screens.focus.TimeStackedBar
import com.example.ui.screens.focus.parseHexColorSafe
import com.example.ui.theme.CaliperTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * Sections 2 & 3 of the Unified Day Audit Dossier (v2.4.2):
 * - Section 2: Habits Snapshot (X / Y Scheduled Done + Bonus + inline color-coded chips)
 * - Section 3: 24-Hour Time & Completed Tasks Snapshot (4-group TimeStackedBar, Discretionary Productive %,
 *   Overnight sleep & custom category blocks + Completed To-Dos)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedDayDossierHabitsAndTimeSections(
    inspectDate: LocalDate,
    todayDate: LocalDate,
    habits: List<HabitEntity>,
    habitLogs: List<HabitLogEntity>,
    timeBlocks: List<TimeBlockEntity>,
    todoTasks: List<TodoTaskEntity>,
    attendanceLogs: List<AttendanceLogEntity>,
    regularSlots: List<TimetableSlotEntity>,
    extraSlots: List<ExtraSlotEntity>,
    overrides: List<RescheduleOverrideEntity>,
    subjects: List<SubjectEntity>,
    use24HourFormat: Boolean,
    timeCategories: List<TimeCategoryEntity> = FocusLogic.defaultTimeCategories(),
    dailyRechargeBudgetMinutes: Int = 120,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val dateStr = remember(inspectDate) { inspectDate.format(DateTimeFormatter.ISO_LOCAL_DATE) }

    val habitSnapshot = remember(inspectDate, habits, habitLogs, todayDate) {
        FocusLogic.buildDayHabitSnapshot(
            date = inspectDate,
            habits = habits,
            habitLogs = habitLogs,
            today = todayDate
        )
    }

    val timeSummary = remember(dateStr, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks, dailyRechargeBudgetMinutes) {
        FocusLogic.buildDailyTimeSummaryFromBlocks(
            dateStr = dateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes
        )
    }

    val categoryLookup = remember(timeCategories) {
        timeCategories.associateBy { it.name.lowercase(Locale.ENGLISH) }
    }

    // Overnight sleep blocks pinned at the top, followed by daytime chronological blocks
    val dayManualBlocks = remember(timeBlocks, dateStr) {
        val valid = timeBlocks.filter { it.date == dateStr && FocusLogic.resolveDurationMinutes(it) > 0 }
        val overnight = valid
            .filter { it.isOvernight && it.startMinute > it.endMinute }
            .sortedBy { it.endMinute }
        val daytime = valid
            .filter { !(it.isOvernight && it.startMinute > it.endMinute) }
            .sortedBy { it.startMinute }
        overnight + daytime
    }

    val completedTodosOnDate = remember(todoTasks, dateStr) {
        todoTasks.filter { task ->
            if (!task.isCompleted) return@filter false
            val completedDateStr = task.completedAt?.let { millis ->
                runCatching {
                    Instant.ofEpochMilli(millis)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                        .format(DateTimeFormatter.ISO_LOCAL_DATE)
                }.getOrNull()
            }
            if (completedDateStr != null) {
                completedDateStr == dateStr
            } else {
                task.scheduledDate == dateStr
            }
        }
    }

    var expandAllBlocks by remember(dateStr) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

        // SECTION 2: HABITS SNAPSHOT
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dossier_habits_section"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HABITS SNAPSHOT",
                    color = colors.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val summaryLabel = if (habitSnapshot.scheduledTotal > 0) {
                        "${habitSnapshot.scheduledDone} / ${habitSnapshot.scheduledTotal} Scheduled Done"
                    } else {
                        "Rest / None Scheduled"
                    }
                    val badgeColor = when {
                        habitSnapshot.scheduledTotal == 0 -> colors.textSecondary
                        habitSnapshot.scheduledDone == habitSnapshot.scheduledTotal -> colors.safeGreen
                        habitSnapshot.scheduledDone > 0 -> colors.warnAmber
                        inspectDate.isBefore(todayDate) -> colors.dangerRed
                        else -> colors.textSecondary
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeColor.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = summaryLabel,
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (habitSnapshot.bonusCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "+${habitSnapshot.bonusCount} Bonus",
                                color = colors.primaryAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (habitSnapshot.chips.isEmpty()) {
                Text(
                    text = "No habits tracked yet. Add routines in the Focus tab.",
                    color = colors.textSecondary,
                    fontSize = 11.5.sp
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    habitSnapshot.chips.forEach { chip ->
                        val (dotColor, bgColor, textColor) = when (chip.state) {
                            DayHabitChipState.DONE -> Triple(
                                colors.safeGreen,
                                colors.safeGreen.copy(alpha = 0.12f),
                                colors.textPrimary
                            )
                            DayHabitChipState.BONUS_DONE -> Triple(
                                colors.primaryAccent,
                                colors.primaryAccent.copy(alpha = 0.12f),
                                colors.textPrimary
                            )
                            DayHabitChipState.MISSED -> Triple(
                                colors.dangerRed,
                                colors.dangerRed.copy(alpha = 0.11f),
                                colors.textPrimary
                            )
                            DayHabitChipState.PENDING -> Triple(
                                colors.warnAmber,
                                colors.surfaceVariant,
                                colors.textSecondary
                            )
                            DayHabitChipState.REST -> Triple(
                                colors.offSlate,
                                colors.surfaceVariant.copy(alpha = 0.7f),
                                colors.textMuted
                            )
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgColor)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = if (chip.state == DayHabitChipState.BONUS_DONE) "${chip.title} ★" else chip.title,
                                color = textColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

        // SECTION 3: HOURLY TIME & COMPLETED TASKS SNAPSHOT
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dossier_time_section"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HOURLY TIME & TASKS",
                    color = colors.textSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                val ratio = timeSummary.focusBalancePercent
                val pillColor = when {
                    ratio == null -> colors.textSecondary
                    ratio >= 65 -> colors.safeGreen
                    ratio >= 40 -> colors.warnAmber
                    else -> colors.dangerRed
                }
                val badgeText = when {
                    ratio != null -> "$ratio% Balance • ${FocusLogic.formatMinutesCompact(timeSummary.totalLoggedMinutes)}"
                    timeSummary.isRoutineOnly -> "Routine Only • ${FocusLogic.formatMinutesCompact(timeSummary.totalLoggedMinutes)}"
                    else -> "No Data"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (ratio == null) colors.surfaceVariant else pillColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = pillColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            TimeStackedBar(
                summary = timeSummary,
                collegeColor = colors.primaryAccent,
                studyColor = colors.safeGreen,
                skillsColor = colors.safeGreen,
                roomColor = EssentialAccentColor,
                rechargeColor = RechargeAccentColor,
                sleepColor = SleepAccentColor,
                leakColor = colors.dangerRed,
                barHeight = 8.dp
            )

            // Compact inline breakdown metrics for College, Core, Essential, Recharge, Sleep, Drift
            if (timeSummary.hasLoggedData) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (timeSummary.collegeMinutes > 0) {
                        MiniTimeStat("College", FocusLogic.formatHoursDecimal(timeSummary.collegeMinutes), colors.primaryAccent)
                    }
                    val manualProd = (timeSummary.productiveMinutes - timeSummary.collegeMinutes).coerceAtLeast(0)
                    if (manualProd > 0) {
                        MiniTimeStat("Core", FocusLogic.formatHoursDecimal(manualProd), colors.safeGreen)
                    }
                    if (timeSummary.effectiveEssentialMinutes > 0) {
                        MiniTimeStat("Essential", FocusLogic.formatHoursDecimal(timeSummary.effectiveEssentialMinutes), EssentialAccentColor)
                    }
                    if (timeSummary.normalRechargeMinutes > 0) {
                        MiniTimeStat("Recharge", FocusLogic.formatHoursDecimal(timeSummary.normalRechargeMinutes), RechargeAccentColor)
                    }
                    if (timeSummary.sleepMinutes > 0) {
                        MiniTimeStat("Sleep", FocusLogic.formatHoursDecimal(timeSummary.sleepMinutes), SleepAccentColor)
                    }
                    if (timeSummary.totalDriftMinutes > 0) {
                        MiniTimeStat("Drift", FocusLogic.formatHoursDecimal(timeSummary.totalDriftMinutes), colors.dangerRed)
                    }
                }
            }

            // Chronological Manual Time Blocks preview / collapsible list (including Essential, Recharge & Sleep)
            if (dayManualBlocks.isNotEmpty()) {
                val visibleBlocks = if (expandAllBlocks || dayManualBlocks.size <= 4) {
                    dayManualBlocks
                } else {
                    dayManualBlocks.take(4)
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    visibleBlocks.forEach { blk ->
                        val catName = FocusLogic.resolveCategoryName(blk)
                        val impact = FocusLogic.resolveImpactType(blk)
                        val dur = FocusLogic.resolveDurationMinutes(blk)
                        val isOvernight = blk.isOvernight && blk.startMinute > blk.endMinute
                        val catEntity = categoryLookup[catName.lowercase(Locale.ENGLISH)]
                        val impactColor = when (impact) {
                            TimeImpactType.PRODUCTIVE -> colors.safeGreen
                            TimeImpactType.ESSENTIAL -> EssentialAccentColor
                            TimeImpactType.RECHARGE -> RechargeAccentColor
                            TimeImpactType.SLEEP -> SleepAccentColor
                            TimeImpactType.LEAK -> colors.dangerRed
                        }
                        val accent = if (impact == TimeImpactType.LEAK && catEntity?.impactType == TimeImpactType.RECHARGE.key) {
                            colors.dangerRed
                        } else {
                            parseHexColorSafe(catEntity?.colorHex, impactColor)
                        }
                        val startLabel = FocusLogic.formatMinuteOfDay(blk.startMinute, use24HourFormat) + if (isOvernight) " (prev)" else ""
                        val endLabel = FocusLogic.formatMinuteOfDay(blk.endMinute, use24HourFormat)
                        val timeRange = "$startLabel – $endLabel"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceVariant.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$timeRange • ${blk.title}",
                                        color = colors.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (blk.note.isNotBlank()) "$catName • ${blk.note}" else "$catName • ${impact.label}",
                                        color = colors.textSecondary,
                                        fontSize = 9.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = FocusLogic.formatMinutesCompact(dur),
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (dayManualBlocks.size > 4) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { expandAllBlocks = !expandAllBlocks }
                                .padding(vertical = 2.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (expandAllBlocks) "Show fewer blocks" else "Show all ${dayManualBlocks.size} time blocks",
                                color = colors.primaryAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = if (expandAllBlocks) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            } else if (!timeSummary.hasLoggedData) {
                Text(
                    text = "No hourly focus blocks logged for this date.",
                    color = colors.textSecondary,
                    fontSize = 11.5.sp
                )
            }

            // Completed To-Do Tasks on this date
            if (completedTodosOnDate.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Completed Tasks (${completedTodosOnDate.size})",
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    completedTodosOnDate.forEach { task ->
                        val subjectTag = task.subjectId?.let { id -> subjects.find { it.id == id }?.code }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.safeGreen.copy(alpha = 0.08f))
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Completed Task",
                                tint = colors.safeGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = task.title,
                                color = colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (subjectTag != null) {
                                Text(
                                    text = subjectTag,
                                    color = colors.primaryAccent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniTimeStat(label: String, value: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$label $value",
            color = CaliperTheme.colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * Interactive, Scrollable 60-Day Productivity & Life Audit Insights Card (v2.4.2).
 * Zero third-party chart libraries: built strictly with native Compose LazyRow, Canvas, Box, and Row.
 * - Fixed left Y-axis with >= 20% dynamic headroom (zero bar/badge overlap)
 * - Smooth 60-day horizontal sliding with dynamic date-range chip & "Today" jump pill
 * - Tap-to-inspect top summary strip above the chart canvas + "View Day" dossier jump
 * - 2x2 KPI Grid: Avg Study/Day, Avg Sleep, Habit Rate, Total Leak
 */
@Composable
fun SevenDayInsightsCard(
    insights: SevenDayInsights,
    onSelectDate: ((LocalDate) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val coroutineScope = rememberCoroutineScope()

    val productiveColor = colors.safeGreen
    val rechargeColor = RechargeAccentColor
    val leakColor = colors.dangerRed
    val goalLineColor = colors.primaryAccent
    val essentialColor = EssentialAccentColor.copy(alpha = 0.42f)
    val sleepColor = SleepAccentColor.copy(alpha = 0.42f)

    val days = insights.days
    val initialIndex = remember(days.size) { (days.size - 7).coerceAtLeast(0) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    var selectedDate by remember(days.lastOrNull()?.date) {
        mutableStateOf(days.lastOrNull()?.date ?: LocalDate.now())
    }
    var showFullDayBase by remember { mutableStateOf(false) }

    val selectedPoint = remember(days, selectedDate) {
        days.firstOrNull { it.date == selectedDate } ?: days.lastOrNull()
    }

    val rangeFormatter = remember { DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH) }
    val inspectFormatter = remember { DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH) }

    // Dynamically track visible window date range & whether user scrolled away from latest week
    val visibleWindowInfo by remember(days) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty() || days.isEmpty()) {
                Triple("", false, days.takeLast(7))
            } else {
                val firstIdx = visible.first().index.coerceIn(0, days.lastIndex)
                val lastIdx = visible.last().index.coerceIn(firstIdx, days.lastIndex)
                val label = "${days[firstIdx].date.format(rangeFormatter)} – ${days[lastIdx].date.format(rangeFormatter)}"
                val isAwayFromToday = lastIdx < days.lastIndex - 1
                Triple(label, isAwayFromToday, days.subList(firstIdx, lastIdx + 1))
            }
        }
    }
    val dateRangeLabel = visibleWindowInfo.first
    val isScrolledAway = visibleWindowInfo.second
    val visibleDays = visibleWindowInfo.third

    // Dynamic Y-axis scaling with >= 20% headroom above tallest visible bar & goal line
    val maxVisibleMinutes = remember(visibleDays, showFullDayBase) {
        visibleDays.maxOfOrNull { pt ->
            if (showFullDayBase) pt.productiveMinutes + pt.normalRechargeMinutes + pt.leakMinutes + pt.essentialMinutes + pt.sleepMinutes
            else pt.productiveMinutes + pt.normalRechargeMinutes + pt.leakMinutes
        } ?: 0
    }
    val rawCeilingMinutes = max(
        (max(maxVisibleMinutes, insights.dailyGoalMinutes) * 1.25f).toInt(),
        360 // minimum 6h scale so 0h / 2h / 4h / 6h or 0h / 3h / 6h looks balanced
    )
    // Round up to clean multiple of 3h (180m) so 4 Y-axis ticks (0, 1/3, 2/3, max) are always clean whole hours
    val chartMaxHours = (ceil(rawCeilingMinutes / 180.0).toInt() * 3).coerceIn(6, 24)
    val chartMaxMinutes = (chartMaxHours * 60).toFloat()
    val yTickHours = listOf(chartMaxHours, (chartMaxHours * 2) / 3, chartMaxHours / 3, 0)

    val chartHeightDp = 136.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("seven_day_insights_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header + Dynamic Date Range Chip + Quick "Today" Jump Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Insights,
                    contentDescription = null,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(16.dp)
                )
                Column {
                    Text(
                        text = "Insights",
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Goal ${FocusLogic.formatHoursDecimal(insights.dailyGoalMinutes)}/day • Slide for 60d",
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isScrolledAway) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.primaryAccent.copy(alpha = 0.16f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                coroutineScope.launch {
                                    listState.animateScrollToItem((days.size - 7).coerceAtLeast(0))
                                }
                                days.lastOrNull()?.date?.let { selectedDate = it }
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("insights_jump_today_btn")
                    ) {
                        Text(
                            text = "Today",
                            color = colors.primaryAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (dateRangeLabel.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceVariant)
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("insights_date_range_chip")
                    ) {
                        Text(
                            text = dateRangeLabel,
                            color = colors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 2. Tap-to-Inspect Summary Strip (Fixed ABOVE chart canvas — zero overlap!)
        selectedPoint?.let { pt ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("insights_inspect_strip"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = pt.date.format(inspectFormatter),
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Core ${FocusLogic.formatHoursDecimal(pt.productiveMinutes)} • Rech ${FocusLogic.formatHoursDecimal(pt.normalRechargeMinutes)} • Sleep ${FocusLogic.formatHoursDecimal(pt.sleepMinutes)} • Drift ${FocusLogic.formatHoursDecimal(pt.leakMinutes)}",
                        color = colors.textSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onSelectDate != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.primaryAccent.copy(alpha = 0.14f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                onSelectDate(pt.date)
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("insights_view_day_btn")
                    ) {
                        Text(
                            text = "View Day",
                            color = colors.primaryAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 3. Fixed Left Y-Axis + Horizontal Scrollable 60-Day Bar Chart
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeightDp + 32.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Slim Fixed Y-Axis Hour Labels
                Column(
                    modifier = Modifier
                        .width(28.dp)
                        .height(chartHeightDp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    yTickHours.forEach { hr ->
                        Text(
                            text = "${hr}h",
                            color = colors.textMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }

                // Chart Grid Backdrop + Scrollable 60-Day Columns
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    // Horizontal dashed reference lines + Study Goal dashed line
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(chartHeightDp)
                    ) {
                        val h = size.height
                        val w = size.width
                        // 3 subtle horizontal gridlines (top, 2/3, 1/3) + solid baseline
                        listOf(0f, 1f / 3f, 2f / 3f).forEach { frac ->
                            val y = h * frac
                            drawLine(
                                color = colors.divider.copy(alpha = 0.65f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 0.7.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            )
                        }
                        drawLine(
                            color = colors.divider,
                            start = Offset(0f, h),
                            end = Offset(w, h),
                            strokeWidth = 1.dp.toPx()
                        )

                        // Study Goal Dashed Line
                        val goalRatio = (insights.dailyGoalMinutes.toFloat() / chartMaxMinutes).coerceIn(0.05f, 0.92f)
                        val goalY = h * (1f - goalRatio)
                        drawLine(
                            color = goalLineColor.copy(alpha = 0.65f),
                            start = Offset(0f, goalY),
                            end = Offset(w, goalY),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f)
                        )
                    }

                    // Smooth 60-Day Horizontal LazyRow
                    LazyRow(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("insights_60day_lazyrow"),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(items = days, key = { it.date.toString() }) { pt ->
                            val isSelected = pt.date == selectedDate
                            val isTodayBar = pt.date == days.lastOrNull()?.date

                            Column(
                                modifier = Modifier
                                    .width(44.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) colors.primaryAccent.copy(alpha = if (colors.isDark) 0.14f else 0.10f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        selectedDate = pt.date
                                    }
                                    .padding(horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                // Bar Canvas
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(chartHeightDp)
                                ) {
                                    val chartH = size.height
                                    val barW = (size.width * 0.56f).coerceIn(14.dp.toPx(), 22.dp.toPx())
                                    val leftX = (size.width - barW) / 2f
                                    val cornerPx = 5.dp.toPx()
                                    val segGap = 1.5.dp.toPx()

                                    val segments = buildList {
                                        if (showFullDayBase) {
                                            if (pt.sleepMinutes > 0) add(pt.sleepMinutes to sleepColor)
                                            if (pt.essentialMinutes > 0) add(pt.essentialMinutes to essentialColor)
                                        }
                                        if (pt.productiveMinutes > 0) add(pt.productiveMinutes to productiveColor)
                                        if (pt.normalRechargeMinutes > 0) add(pt.normalRechargeMinutes to rechargeColor)
                                        if (pt.leakMinutes > 0) add(pt.leakMinutes to leakColor)
                                    }

                                    if (segments.isEmpty()) {
                                        val stubH = 4.dp.toPx()
                                        drawRoundRect(
                                            color = colors.surfaceVariant,
                                            topLeft = Offset(leftX, chartH - stubH),
                                            size = Size(barW, stubH),
                                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                                        )
                                    } else {
                                        var cursorY = chartH
                                        segments.forEachIndexed { idx, (mins, segColor) ->
                                            val rawH = (mins.toFloat() / chartMaxMinutes) * chartH
                                            val clampedH = rawH.coerceAtLeast(3.5.dp.toPx())
                                            val topY = (cursorY - clampedH).coerceAtLeast(2.dp.toPx())
                                            val drawH = (cursorY - topY).coerceAtLeast(0f)
                                            if (drawH > 0f) {
                                                drawRoundRect(
                                                    color = segColor,
                                                    topLeft = Offset(leftX, topY),
                                                    size = Size(barW, drawH),
                                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                                )
                                            }
                                            cursorY = topY - if (idx < segments.lastIndex) segGap else 0f
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                // Day Letter + Day of Month
                                Text(
                                    text = pt.dayShortLabel,
                                    color = when {
                                        isSelected -> colors.primaryAccent
                                        isTodayBar -> colors.textPrimary
                                        else -> colors.textSecondary
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected || isTodayBar) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    text = pt.date.dayOfMonth.toString(),
                                    color = if (isSelected) colors.primaryAccent else colors.textMuted,
                                    fontSize = 9.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Legend + Compact Toggle for Optional Muted Essential/Sleep Base
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChartLegendDot("Core", productiveColor)
                    ChartLegendDot("Rech", rechargeColor)
                    ChartLegendDot("Drift", leakColor)
                    ChartLegendDot("Goal", goalLineColor)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (showFullDayBase) colors.primaryAccent.copy(alpha = 0.14f) else colors.surfaceVariant)
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            showFullDayBase = !showFullDayBase
                        }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .testTag("insights_toggle_all24h")
                ) {
                    Text(
                        text = if (showFullDayBase) "+ Ess & Sleep ON" else "+ Ess & Sleep",
                        color = if (showFullDayBase) colors.primaryAccent else colors.textSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. Peak Focus Window Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Peak Focus Window",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = insights.peakWindow?.label ?: "Log study blocks to detect",
                color = if (insights.peakWindow != null) colors.textPrimary else colors.textMuted,
                fontSize = 11.5.sp,
                fontWeight = if (insights.peakWindow != null) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.testTag("peak_focus_window_tag")
            )
        }

        // 5. Updated 2x2 KPI Grid: Avg Study/Day | Avg Sleep | Habit Rate | Total Leak
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("seven_day_kpi_row"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InsightKpiTile(
                    label = "Avg Study/Day",
                    value = FocusLogic.formatHoursDecimal(insights.avgStudyMinutesPerDay),
                    accent = colors.safeGreen,
                    modifier = Modifier.weight(1f)
                )
                InsightKpiTile(
                    label = "Avg Sleep",
                    value = insights.avgSleepMinutesPerDay?.let { FocusLogic.formatHoursDecimal(it) } ?: "--",
                    accent = SleepAccentColor,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InsightKpiTile(
                    label = "Habit Rate",
                    value = insights.habitCompletionRatePercent?.let { "$it%" } ?: "--",
                    accent = colors.primaryAccent,
                    modifier = Modifier.weight(1f)
                )
                InsightKpiTile(
                    label = "Total Drift",
                    value = FocusLogic.formatHoursDecimal(insights.totalLeakMinutes),
                    accent = if (insights.totalLeakMinutes > 0) colors.dangerRed else colors.textSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = CaliperTheme.colors.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun InsightKpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
