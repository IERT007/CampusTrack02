package com.example.ui.screens.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.example.data.local.entity.TimetableSlotEntity
import com.example.domain.DailyTimeSummary
import com.example.domain.FocusLogic
import com.example.domain.TimeLogBucket
import com.example.domain.TimelineBlockItem
import com.example.domain.TimelineRow
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Focus Sub-Tab C: Chronological Hourly Time-Block Log (v2.2.1).
 * - Date Switcher (Today / previous days)
 * - Top 24-Hour Auto-Summary Card (auto College lectures + TimeBlockEntity buckets + Fixed Zero-State)
 * - Vertical Chronological Day Timeline merging Auto College Blocks & Manual TimeBlocks
 * - Smart tappable Untracked Gap Indicators (>= 30m) pre-filling Add Block start/end times
 */
@Composable
fun FocusTimeLogSubTab(
    attendanceLogs: List<AttendanceLogEntity>,
    regularSlots: List<TimetableSlotEntity>,
    extraSlots: List<ExtraSlotEntity>,
    overrides: List<RescheduleOverrideEntity>,
    subjects: List<SubjectEntity>,
    timeBlocks: List<TimeBlockEntity>,
    habits: List<HabitEntity> = emptyList(),
    habitLogs: List<HabitLogEntity> = emptyList(),
    dailyStudyGoalMinutes: Int = 180,
    onUpdateDailyStudyGoal: (Int) -> Unit = {},
    onSaveTimeBlock: (date: String, startMinute: Int, endMinute: Int, title: String, bucket: String, existingId: Long) -> Unit,
    onDeleteTimeBlock: (blockId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now() }
    val isoFormatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val displayFormatter = remember { DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH) }

    var selectedDate by remember { mutableStateOf(today) }
    val selectedDateStr = remember(selectedDate) { selectedDate.format(isoFormatter) }
    val isToday = selectedDate.isEqual(today)
    val dateHeadingLabel = remember(selectedDate, isToday) {
        if (isToday) "Today, ${selectedDate.format(DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH))}"
        else selectedDate.format(displayFormatter)
    }

    val summary = remember(selectedDateStr, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks) {
        FocusLogic.buildDailyTimeSummaryFromBlocks(
            dateStr = selectedDateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks
        )
    }

    val weeklyInsights = remember(today, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks, habits, habitLogs, dailyStudyGoalMinutes) {
        FocusLogic.computeSevenDayInsights(
            endDate = today,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks,
            habits = habits,
            habitLogs = habitLogs,
            dailyStudyGoalMinutes = dailyStudyGoalMinutes
        )
    }

    val timelineRows = remember(selectedDateStr, attendanceLogs, regularSlots, extraSlots, overrides, subjects, timeBlocks) {
        FocusLogic.buildTimelineRows(
            dateStr = selectedDateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            subjects = subjects,
            timeBlocks = timeBlocks
        )
    }

    var showBlockSheet by remember { mutableStateOf(false) }
    var editingBlock by remember { mutableStateOf<TimeBlockEntity?>(null) }
    var prefillStart by remember { mutableStateOf<Int?>(null) }
    var prefillEnd by remember { mutableStateOf<Int?>(null) }
    var showGoalDialog by remember { mutableStateOf(false) }

    val collegeColor = colors.primaryAccent
    val studyColor = colors.safeGreen
    val skillsColor = colors.warnAmber
    val roomColor = colors.offSlate
    val leakColor = colors.dangerRed

    val encouragementText = remember(summary, dailyStudyGoalMinutes) {
        FocusLogic.buildEncouragementMessage(summary, dailyStudyGoalMinutes)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 114.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Date Switcher
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("timelog_date_switcher"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        selectedDate = selectedDate.minusDays(1)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Previous Day",
                        tint = colors.textPrimary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        if (!isToday) {
                            CaliperSoundManager.playSnap(view)
                            selectedDate = today
                        }
                    }
                ) {
                    Text(
                        text = dateHeadingLabel,
                        color = colors.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!isToday) {
                        Text(
                            text = "Tap to return to Today",
                            color = colors.primaryAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                IconButton(
                    onClick = {
                        if (!isToday) {
                            CaliperSoundManager.playSnap(view)
                            selectedDate = selectedDate.plusDays(1)
                        }
                    },
                    enabled = !isToday,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Next Day",
                        tint = if (isToday) colors.textMuted.copy(alpha = 0.4f) else colors.textPrimary
                    )
                }
            }
        }

        // 1B. Compact 7-Day Study Goal & Weekly Summary Pill (tappable to edit goal)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                    .clickable {
                        CaliperSoundManager.playSnap(view)
                        CaliperHapticManager.tick(context)
                        showGoalDialog = true
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("timelog_study_goal_pill"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TrackChanges,
                        contentDescription = "Daily Study Goal",
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Goal: ${FocusLogic.formatHoursDecimal(dailyStudyGoalMinutes)}/day • 7d Avg: ${FocusLogic.formatHoursDecimal(weeklyInsights.avgStudyMinutesPerDay)}",
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.primaryAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Adjust",
                        color = colors.primaryAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Top 24-Hour Auto-Summary Card (Fixed Zero-State Bug)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .testTag("timelog_summary_card"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "24-Hour Auto-Summary",
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (summary.hasLoggedData) {
                                "${FocusLogic.formatMinutesCompact(summary.totalLoggedMinutes)} logged • ${FocusLogic.formatMinutesCompact(summary.productiveMinutes)} productive"
                            } else {
                                "No blocks or lectures logged yet"
                            },
                            color = colors.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    // Fixed Zero-State Pill: "--% • No Data" when totalLoggedMinutes == 0
                    val ratio = summary.productiveRatioPercent
                    val pillColor = when {
                        ratio == null -> colors.textSecondary
                        ratio >= 65 -> colors.safeGreen
                        ratio >= 40 -> colors.warnAmber
                        else -> colors.dangerRed
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (ratio == null) colors.surfaceVariant
                                else pillColor.copy(alpha = 0.14f)
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("timelog_productive_pill")
                    ) {
                        Text(
                            text = if (ratio == null) "No Data" else "$ratio% Productive",
                            color = pillColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Native Compose Proportional Stacked Progress Bar
                TimeStackedBar(
                    summary = summary,
                    collegeColor = collegeColor,
                    studyColor = studyColor,
                    skillsColor = skillsColor,
                    roomColor = roomColor,
                    leakColor = leakColor,
                    barHeight = 10.dp
                )

                // Crisp Category Total Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryTotalPill("College", summary.collegeMinutes, collegeColor)
                    CategoryTotalPill("Study", summary.selfStudyMinutes, studyColor)
                    CategoryTotalPill("Skills", summary.skillsMinutes, skillsColor)
                    CategoryTotalPill("Room", summary.roomMinutes, roomColor)
                    CategoryTotalPill("Leak", summary.timepassMinutes, leakColor)
                }

                // Grounded Encouragement Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Insights,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = encouragementText,
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 3. Day Timeline Section Header + Prominent "+ Log Block" Button
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DAY TIMELINE",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primaryAccent)
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            editingBlock = null
                            prefillStart = null
                            prefillEnd = null
                            showBlockSheet = true
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("timelog_add_block_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Log Time Block",
                        tint = colors.onPrimaryAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Log Block",
                        color = colors.onPrimaryAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. Chronological Timeline Items + Untracked Gap Indicators
        if (timelineRows.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timeline,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Your timeline is open",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Present college lectures appear here automatically. Log self-study, skills, room routines, or leaks in 2 seconds.",
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                    UntrackedGapRow(
                        startMinute = 9 * 60,
                        endMinute = 11 * 60,
                        customLabel = "+ Log Morning Block (09:00 AM – 11:00 AM)",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            editingBlock = null
                            prefillStart = 9 * 60
                            prefillEnd = 11 * 60
                            showBlockSheet = true
                        }
                    )
                }
            }
        } else {
            items(
                items = timelineRows,
                key = { row ->
                    when (row) {
                        is TimelineRow.BlockRow -> when (val b = row.item) {
                            is TimelineBlockItem.AutoCollegeBlock -> b.key
                            is TimelineBlockItem.ManualTimeBlock -> "manual_${b.block.id}"
                        }
                        is TimelineRow.GapRow -> "gap_${row.startMinute}_${row.endMinute}"
                    }
                }
            ) { row ->
                when (row) {
                    is TimelineRow.GapRow -> {
                        UntrackedGapRow(
                            startMinute = row.startMinute,
                            endMinute = row.endMinute,
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingBlock = null
                                prefillStart = row.startMinute
                                prefillEnd = row.endMinute
                                showBlockSheet = true
                            }
                        )
                    }
                    is TimelineRow.BlockRow -> {
                        when (val item = row.item) {
                            is TimelineBlockItem.AutoCollegeBlock -> {
                                TimelineBlockCard(
                                    startMinute = item.startMinute,
                                    endMinute = item.endMinute,
                                    title = item.subjectName,
                                    subtitle = if (item.isEstimatedTime) "${item.roomNo} • Est. 1h 30m" else item.roomNo,
                                    badgeLabel = "Auto • Attendance",
                                    accentColor = collegeColor,
                                    isReadOnly = true,
                                    onEdit = null,
                                    onDelete = null,
                                    testTag = "timeline_auto_${item.key}"
                                )
                            }
                            is TimelineBlockItem.ManualTimeBlock -> {
                                val blk = item.block
                                val bucketEnum = TimeLogBucket.entries.find { it.key == blk.bucket } ?: TimeLogBucket.SELF_STUDY
                                val accent = when (bucketEnum) {
                                    TimeLogBucket.SELF_STUDY -> studyColor
                                    TimeLogBucket.SKILLS -> skillsColor
                                    TimeLogBucket.ROOM -> roomColor
                                    TimeLogBucket.TIMEPASS -> leakColor
                                }
                                val pillLabel = when (bucketEnum) {
                                    TimeLogBucket.SELF_STUDY -> "Self-Study"
                                    TimeLogBucket.SKILLS -> "Skills"
                                    TimeLogBucket.ROOM -> "Room"
                                    TimeLogBucket.TIMEPASS -> "Timepass"
                                }
                                TimelineBlockCard(
                                    startMinute = blk.startMinute,
                                    endMinute = blk.endMinute,
                                    title = blk.title,
                                    subtitle = bucketEnum.subtitle,
                                    badgeLabel = pillLabel,
                                    accentColor = accent,
                                    isReadOnly = false,
                                    onEdit = {
                                        CaliperSoundManager.playSnap(view)
                                        editingBlock = blk
                                        prefillStart = null
                                        prefillEnd = null
                                        showBlockSheet = true
                                    },
                                    onDelete = { onDeleteTimeBlock(blk.id) },
                                    testTag = "timeline_manual_${blk.id}"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBlockSheet) {
        TimeBlockAddEditSheet(
            dateLabel = dateHeadingLabel,
            editingBlock = editingBlock,
            prefillStartMinute = prefillStart,
            prefillEndMinute = prefillEnd,
            onDismiss = {
                showBlockSheet = false
                editingBlock = null
                prefillStart = null
                prefillEnd = null
            },
            onSave = { startMin, endMin, title, bucket, existingId ->
                onSaveTimeBlock(selectedDateStr, startMin, endMin, title, bucket, existingId)
            },
            onDelete = { id -> onDeleteTimeBlock(id) }
        )
    }

    if (showGoalDialog) {
        var draftGoalMins by remember(dailyStudyGoalMinutes) { mutableStateOf(dailyStudyGoalMinutes) }
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            containerColor = colors.surfaceVariant,
            title = {
                Text(
                    text = "Daily Study Goal",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Target combined Self-Study + Skills duration per day. Used in Audit Calendar and 7-Day Insights.",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (draftGoalMins > 60) {
                                    CaliperSoundManager.playSnap(view)
                                    draftGoalMins = (draftGoalMins - 30).coerceAtLeast(60)
                                }
                            },
                            enabled = draftGoalMins > 60
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RemoveCircleOutline,
                                contentDescription = "Decrease 30 minutes",
                                tint = if (draftGoalMins > 60) colors.primaryAccent else colors.textMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = FocusLogic.formatHoursDecimal(draftGoalMins),
                            color = colors.textPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        IconButton(
                            onClick = {
                                if (draftGoalMins < 480) {
                                    CaliperSoundManager.playSnap(view)
                                    draftGoalMins = (draftGoalMins + 30).coerceAtMost(480)
                                }
                            },
                            enabled = draftGoalMins < 480
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddCircleOutline,
                                contentDescription = "Increase 30 minutes",
                                tint = if (draftGoalMins < 480) colors.primaryAccent else colors.textMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(120, 180, 240, 360).forEach { preset ->
                            val selected = draftGoalMins == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.primaryAccent else colors.surface)
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        draftGoalMins = preset
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = FocusLogic.formatHoursDecimal(preset),
                                    color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDailyStudyGoal(draftGoalMins)
                        showGoalDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Goal", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoalDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun CategoryTotalPill(
    label: String,
    minutes: Int,
    color: Color
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$label ${FocusLogic.formatHoursDecimal(minutes)}",
            color = if (minutes > 0) colors.textPrimary else colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = if (minutes > 0) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun TimelineBlockCard(
    startMinute: Int,
    endMinute: Int,
    title: String,
    subtitle: String,
    badgeLabel: String,
    accentColor: Color,
    isReadOnly: Boolean,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    testTag: String
) {
    val colors = CaliperTheme.colors
    val duration = (endMinute - startMinute).coerceAtLeast(0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Column: Exact Time Range & Duration Chip
        Column(
            modifier = Modifier.width(68.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = FocusLogic.formatMinuteOfDay(startMinute),
                color = colors.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = FocusLogic.formatMinuteOfDay(endMinute),
                color = colors.textSecondary,
                fontSize = 10.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = FocusLogic.formatMinutesCompact(duration),
                    color = accentColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Center Vertical Timeline Spine & Node Dot
        Box(
            modifier = Modifier
                .width(20.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(colors.divider)
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor)
                    .border(2.dp, colors.background, CircleShape)
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Right Tonal Activity Card
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                .then(if (!isReadOnly && onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            color = accentColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = subtitle,
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isReadOnly && onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete Block",
                        tint = colors.textMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UntrackedGapRow(
    startMinute: Int,
    endMinute: Int,
    customLabel: String? = null,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    val gapMins = (endMinute - startMinute).coerceAtLeast(0)
    val label = customLabel ?: "+ Log ${FocusLogic.formatMinuteOfDay(startMinute)} – ${FocusLogic.formatMinuteOfDay(endMinute)} (${FocusLogic.formatMinutesCompact(gapMins)} untracked)"

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("timeline_gap_${startMinute}_${endMinute}")
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = colors.border,
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                )
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AddCircleOutline,
                contentDescription = null,
                tint = colors.primaryAccent,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = colors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TimeStackedBar(
    summary: DailyTimeSummary,
    collegeColor: Color,
    studyColor: Color,
    skillsColor: Color,
    roomColor: Color,
    leakColor: Color,
    barHeight: Dp,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val segments = listOf(
        summary.collegeMinutes to collegeColor,
        summary.selfStudyMinutes to studyColor,
        summary.skillsMinutes to skillsColor,
        summary.roomMinutes to roomColor,
        summary.timepassMinutes to leakColor
    ).filter { it.first > 0 }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(CircleShape)
            .background(colors.surfaceVariant),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (segments.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surfaceVariant)
            )
        } else {
            val total = segments.sumOf { it.first }.coerceAtLeast(1)
            segments.forEach { (mins, color) ->
                val weight = (mins.toFloat() / total.toFloat()).coerceAtLeast(0.02f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}
