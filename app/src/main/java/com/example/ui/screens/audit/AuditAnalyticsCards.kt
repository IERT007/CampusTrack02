package com.example.ui.screens.audit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.domain.DayHabitChipState
import com.example.domain.FocusLogic
import com.example.domain.SevenDayInsights
import com.example.domain.TimeLogBucket
import com.example.ui.screens.focus.TimeStackedBar
import com.example.ui.theme.CaliperTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max

/**
 * Sections 2 & 3 of the Unified Day Audit Dossier:
 * - Section 2: Habits Snapshot (X / Y Scheduled Done + Bonus + inline color-coded chips)
 * - Section 3: Hourly Time & Completed Tasks Snapshot (TimeStackedBar, Productive %, collapsible Time Blocks + Completed To-Dos)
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

    val timeSummary = remember(dateStr, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks) {
        FocusLogic.buildDailyTimeSummaryFromBlocks(
            dateStr = dateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks
        )
    }

    val dayManualBlocks = remember(timeBlocks, dateStr) {
        timeBlocks
            .filter { it.date == dateStr && it.endMinute > it.startMinute }
            .sortedBy { it.startMinute }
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

                val ratio = timeSummary.productiveRatioPercent
                val pillColor = when {
                    ratio == null -> colors.textSecondary
                    ratio >= 65 -> colors.safeGreen
                    ratio >= 40 -> colors.warnAmber
                    else -> colors.dangerRed
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (ratio == null) colors.surfaceVariant else pillColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (ratio == null) "No Data" else "$ratio% Productive • ${FocusLogic.formatMinutesCompact(timeSummary.totalLoggedMinutes)}",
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
                skillsColor = colors.warnAmber,
                roomColor = colors.offSlate,
                leakColor = colors.dangerRed,
                barHeight = 8.dp
            )

            // Compact inline breakdown metrics when data exists
            if (timeSummary.hasLoggedData) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (timeSummary.collegeMinutes > 0) {
                        MiniTimeStat("College", FocusLogic.formatHoursDecimal(timeSummary.collegeMinutes), colors.primaryAccent)
                    }
                    if (timeSummary.selfStudyMinutes > 0) {
                        MiniTimeStat("Study", FocusLogic.formatHoursDecimal(timeSummary.selfStudyMinutes), colors.safeGreen)
                    }
                    if (timeSummary.skillsMinutes > 0) {
                        MiniTimeStat("Skills", FocusLogic.formatHoursDecimal(timeSummary.skillsMinutes), colors.warnAmber)
                    }
                    if (timeSummary.timepassMinutes > 0) {
                        MiniTimeStat("Leak", FocusLogic.formatHoursDecimal(timeSummary.timepassMinutes), colors.dangerRed)
                    }
                }
            }

            // Chronological Manual Time Blocks preview / collapsible list
            if (dayManualBlocks.isNotEmpty()) {
                val visibleBlocks = if (expandAllBlocks || dayManualBlocks.size <= 3) {
                    dayManualBlocks
                } else {
                    dayManualBlocks.take(3)
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    visibleBlocks.forEach { blk ->
                        val bucket = TimeLogBucket.entries.find { it.key == blk.bucket } ?: TimeLogBucket.SELF_STUDY
                        val accent = when (bucket) {
                            TimeLogBucket.SELF_STUDY -> colors.safeGreen
                            TimeLogBucket.SKILLS -> colors.warnAmber
                            TimeLogBucket.ROOM -> colors.offSlate
                            TimeLogBucket.TIMEPASS -> colors.dangerRed
                        }
                        val timeRange = "${FocusLogic.formatMinuteOfDay(blk.startMinute, use24HourFormat)} – ${FocusLogic.formatMinuteOfDay(blk.endMinute, use24HourFormat)}"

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
                                Text(
                                    text = "$timeRange • ${blk.title}",
                                    color = colors.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = FocusLogic.formatMinutesCompact(blk.endMinute - blk.startMinute),
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (dayManualBlocks.size > 3) {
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
 * Native Jetpack Compose 7-Day Productivity & Habit Analytics Card (v2.3.0).
 * Zero third-party chart libraries: uses native Canvas + rounded tonal surfaces.
 */
@Composable
fun SevenDayInsightsCard(
    insights: SevenDayInsights,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val productiveColor = colors.safeGreen
    val leakColor = colors.dangerRed
    val goalLineColor = colors.primaryAccent

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("seven_day_insights_card"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Peak Focus Window Tag
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Insights,
                    contentDescription = null,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(16.dp)
                )
                Column {
                    Text(
                        text = "7-Day Insights",
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Productive vs Leak hours • Goal ${FocusLogic.formatHoursDecimal(insights.dailyGoalMinutes)}/day",
                        color = colors.textSecondary,
                        fontSize = 10.5.sp
                    )
                }
            }
        }

        // Peak Focus Window Tag Pill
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

        // Native Compose 7-Day Stacked Bar Chart with Daily Goal Dashed Reference Line
        val maxDataMinutes = insights.days.maxOfOrNull { it.productiveMinutes + it.leakMinutes } ?: 0
        val chartMaxMinutes = max(insights.dailyGoalMinutes + 60, max(maxDataMinutes, 240)).toFloat()

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .padding(top = 6.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val chartHeight = size.height
                    val chartWidth = size.width
                    val count = insights.days.size.coerceAtLeast(1)
                    val slotWidth = chartWidth / count
                    val barWidth = (slotWidth * 0.44f).coerceIn(14.dp.toPx(), 26.dp.toPx())
                    val cornerPx = 5.dp.toPx()

                    // Subtle baseline
                    drawLine(
                        color = colors.divider,
                        start = Offset(0f, chartHeight),
                        end = Offset(chartWidth, chartHeight),
                        strokeWidth = 1.dp.toPx()
                    )

                    // Horizontal dashed reference line at dailyStudyGoalMinutes
                    val goalRatio = (insights.dailyGoalMinutes.toFloat() / chartMaxMinutes).coerceIn(0.05f, 0.95f)
                    val goalY = chartHeight * (1f - goalRatio)
                    drawLine(
                        color = goalLineColor.copy(alpha = 0.55f),
                        start = Offset(0f, goalY),
                        end = Offset(chartWidth, goalY),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )

                    // 7 Stacked Bars (Productive bottom, Leak stacked above)
                    insights.days.forEachIndexed { idx, pt ->
                        val centerX = slotWidth * idx + slotWidth / 2f
                        val leftX = centerX - barWidth / 2f

                        val prodH = (pt.productiveMinutes.toFloat() / chartMaxMinutes) * chartHeight
                        val leakH = (pt.leakMinutes.toFloat() / chartMaxMinutes) * chartHeight

                        if (prodH <= 0f && leakH <= 0f) {
                            // Subtle neutral empty slot stub
                            val stubH = 4.dp.toPx()
                            drawRoundRect(
                                color = colors.surfaceVariant,
                                topLeft = Offset(leftX, chartHeight - stubH),
                                size = Size(barWidth, stubH),
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        } else {
                            if (prodH > 0f) {
                                val clampedProdH = prodH.coerceAtLeast(4.dp.toPx())
                                drawRoundRect(
                                    color = productiveColor,
                                    topLeft = Offset(leftX, chartHeight - clampedProdH),
                                    size = Size(barWidth, clampedProdH),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                            }
                            if (leakH > 0f) {
                                val gap = if (prodH > 0f) 2.dp.toPx() else 0f
                                val clampedLeakH = leakH.coerceAtLeast(4.dp.toPx())
                                val topY = (chartHeight - prodH - gap - clampedLeakH).coerceAtLeast(0f)
                                drawRoundRect(
                                    color = leakColor,
                                    topLeft = Offset(leftX, topY),
                                    size = Size(barWidth, clampedLeakH),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                            }
                        }
                    }
                }

                // Goal Reference Label Overlay (top-right subtle badge)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .background(goalLineColor.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Goal ${FocusLogic.formatHoursDecimal(insights.dailyGoalMinutes)}",
                        color = goalLineColor,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Day labels row (aligned with 7 bars)
            Row(modifier = Modifier.fillMaxWidth()) {
                insights.days.forEachIndexed { index, pt ->
                    val isTodayBar = index == insights.days.lastIndex
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = pt.dayShortLabel,
                            color = if (isTodayBar) colors.primaryAccent else colors.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = if (isTodayBar) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // Compact Chart Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendDot("Productive", productiveColor)
                Spacer(modifier = Modifier.width(14.dp))
                ChartLegendDot("Leak", leakColor)
                Spacer(modifier = Modifier.width(14.dp))
                ChartLegendDot("Study Goal", goalLineColor)
            }
        }

        // 3 Compact KPI Tiles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("seven_day_kpi_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InsightKpiTile(
                label = "Avg Study/Day",
                value = FocusLogic.formatHoursDecimal(insights.avgStudyMinutesPerDay),
                accent = colors.safeGreen,
                modifier = Modifier.weight(1f)
            )
            InsightKpiTile(
                label = "Habit Rate",
                value = insights.habitCompletionRatePercent?.let { "$it%" } ?: "--",
                accent = colors.primaryAccent,
                modifier = Modifier.weight(1f)
            )
            InsightKpiTile(
                label = "Total Leak",
                value = FocusLogic.formatHoursDecimal(insights.totalLeakMinutes),
                accent = if (insights.totalLeakMinutes > 0) colors.dangerRed else colors.textSecondary,
                modifier = Modifier.weight(1f)
            )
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
