package com.example.ui.screens.focus

import androidx.compose.animation.AnimatedVisibility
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
import com.example.data.local.entity.TimeCategoryEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.domain.DailyTimeSummary
import com.example.domain.FocusLogic
import com.example.domain.TimeImpactType
import com.example.domain.TimelineBlockItem
import com.example.domain.TimelineRow
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val SleepAccentColor = Color(0xFF6366F1)
val EssentialAccentColor = Color(0xFFF59E0B)
val RechargeAccentColor = Color(0xFF0EA5E9)

/**
 * Focus Sub-Tab C: 24-Hour Life Audit Timeline (v2.4.2).
 * - Date Switcher (Today / previous days)
 * - Expandable 24-Hour Auto-Summary Card (4 groups: Productive, Essential, Sleep, Leak + Discretionary Productive %)
 * - "+ Log Sleep" overnight chip beside "+ Log Block"
 * - Wake-to-Sleep chronological timeline: Overnight sleep at top -> College / Custom Blocks / Cancelled Class Hooks -> Night
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusTimeLogSubTab(
    attendanceLogs: List<AttendanceLogEntity>,
    regularSlots: List<TimetableSlotEntity>,
    extraSlots: List<ExtraSlotEntity>,
    overrides: List<RescheduleOverrideEntity>,
    subjects: List<SubjectEntity>,
    timeBlocks: List<TimeBlockEntity>,
    timeCategories: List<TimeCategoryEntity> = FocusLogic.defaultTimeCategories(),
    habits: List<HabitEntity> = emptyList(),
    habitLogs: List<HabitLogEntity> = emptyList(),
    dailyStudyGoalMinutes: Int = 180,
    dailyRechargeBudgetMinutes: Int = 120,
    use24HourFormat: Boolean = false,
    onUpdateDailyStudyGoal: (Int) -> Unit = {},
    onUpdateDailyRechargeBudget: (Int) -> Unit = {},
    onSaveTimeBlock: (
        date: String,
        startMinute: Int,
        endMinute: Int,
        title: String,
        categoryName: String,
        impactType: String,
        isOvernight: Boolean,
        note: String,
        existingId: Long
    ) -> Unit,
    onDeleteTimeBlock: (blockId: Long) -> Unit,
    onCreateCategory: (name: String, impactType: String, colorHex: String, onCreated: (TimeCategoryEntity) -> Unit) -> Unit = { _, _, _, _ -> },
    onUpdateCategory: (TimeCategoryEntity) -> Unit = {},
    onHideOrDeleteCategory: (TimeCategoryEntity) -> Unit = {},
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

    val summary = remember(selectedDateStr, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks, dailyRechargeBudgetMinutes) {
        FocusLogic.buildDailyTimeSummaryFromBlocks(
            dateStr = selectedDateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes
        )
    }

    val weeklyInsights = remember(today, attendanceLogs, regularSlots, extraSlots, overrides, timeBlocks, habits, habitLogs, dailyStudyGoalMinutes, dailyRechargeBudgetMinutes) {
        FocusLogic.computeSevenDayInsights(
            endDate = today,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeBlocks = timeBlocks,
            habits = habits,
            habitLogs = habitLogs,
            dailyStudyGoalMinutes = dailyStudyGoalMinutes,
            dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes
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

    val categoryLookup = remember(timeCategories) {
        timeCategories.associateBy { it.name.lowercase(Locale.ENGLISH) }
    }

    var showBlockSheet by remember { mutableStateOf(false) }
    var editingBlock by remember { mutableStateOf<TimeBlockEntity?>(null) }
    var prefillStart by remember { mutableStateOf<Int?>(null) }
    var prefillEnd by remember { mutableStateOf<Int?>(null) }
    var prefillCategoryName by remember { mutableStateOf<String?>(null) }
    var prefillOvernight by remember { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var expandBreakdown by remember(selectedDateStr) { mutableStateOf(false) }

    val productiveColor = colors.safeGreen
    val essentialColor = EssentialAccentColor
    val rechargeColor = RechargeAccentColor
    val sleepColor = SleepAccentColor
    val leakColor = colors.dangerRed
    val collegeColor = colors.primaryAccent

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

        // 1B. Compact 7-Day Study Goal & Weekly Summary Pill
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
                        text = "Study Goal ${FocusLogic.formatHoursDecimal(dailyStudyGoalMinutes)} • Recharge ${FocusLogic.formatHoursDecimal(dailyRechargeBudgetMinutes)}",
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

        // 2. Realistic 24-Hour Life Audit Summary Card (Tappable to expand per-tile breakdown)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                    .clickable {
                        if (summary.tileBreakdown.isNotEmpty()) {
                            CaliperSoundManager.playSnap(view)
                            expandBreakdown = !expandBreakdown
                        }
                    }
                    .padding(16.dp)
                    .testTag("timelog_summary_card"),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "24-Hour Life Audit",
                                color = colors.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (summary.tileBreakdown.isNotEmpty()) {
                                Icon(
                                    imageVector = if (expandBreakdown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle breakdown",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = if (summary.hasLoggedData) {
                                "${FocusLogic.formatHoursDecimal(summary.totalLoggedMinutes)} / 24h logged • ${FocusLogic.formatHoursDecimal(summary.untrackedMinutes)} untracked"
                            } else {
                                "0.0h / 24h logged • 24.0h open"
                            },
                            color = colors.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    // Target-First Focus Balance % Pill: Core / (Core + totalDrift)
                    val ratio = summary.focusBalancePercent
                    val pillColor = when {
                        ratio == null -> colors.textSecondary
                        ratio >= 65 -> colors.safeGreen
                        ratio >= 40 -> colors.warnAmber
                        else -> colors.dangerRed
                    }
                    val pillLabel = when {
                        ratio != null -> "$ratio% Balance"
                        summary.isRoutineOnly -> "Routine Only"
                        else -> "--%"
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
                            text = pillLabel,
                            color = pillColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Native Compose 4-Tier Balanced Proportional Stacked Progress Bar
                TimeStackedBar(
                    summary = summary,
                    collegeColor = collegeColor,
                    studyColor = productiveColor,
                    skillsColor = productiveColor,
                    roomColor = essentialColor,
                    rechargeColor = rechargeColor,
                    sleepColor = sleepColor,
                    leakColor = leakColor,
                    barHeight = 10.dp
                )

                // Clean 4-Tier + Drift Totals
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryTotalPill("Core", summary.productiveMinutes, productiveColor)
                    CategoryTotalPill("Essential", summary.effectiveEssentialMinutes, essentialColor)
                    CategoryTotalPill(
                        label = if (summary.overflowDriftMinutes > 0) "Recharge (Cap)" else "Recharge",
                        minutes = summary.normalRechargeMinutes,
                        color = rechargeColor
                    )
                    CategoryTotalPill("Sleep", summary.sleepMinutes, sleepColor)
                    CategoryTotalPill("Drift", summary.totalDriftMinutes, leakColor)
                }

                // Expandable Per-Tile Breakdown
                AnimatedVisibility(visible = expandBreakdown && summary.tileBreakdown.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceVariant.copy(alpha = 0.7f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "PER-TILE BREAKDOWN",
                            color = colors.textMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            summary.tileBreakdown.forEach { (tileName, mins) ->
                                val cat = categoryLookup[tileName.lowercase(Locale.ENGLISH)]
                                val dotColor = when {
                                    tileName == "College" -> collegeColor
                                    cat != null -> parseHexColorSafe(cat.colorHex, colors.primaryAccent)
                                    else -> colors.primaryAccent
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surface)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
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
                                        text = "$tileName ${FocusLogic.formatMinutesCompact(mins)}",
                                        color = colors.textPrimary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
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

        // 3. Day Timeline Section Header + "+ Log Sleep" & "+ Log Block" Action Chips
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
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Dedicated "+ Log Sleep" Action Chip
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(sleepColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
                            .border(0.6.dp, sleepColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingBlock = null
                                prefillCategoryName = "Night Sleep"
                                prefillOvernight = true
                                prefillStart = 23 * 60 + 30
                                prefillEnd = 6 * 60 + 30
                                showBlockSheet = true
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("timelog_add_sleep_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "Log Sleep",
                            tint = sleepColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "+ Log Sleep",
                            color = sleepColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Prominent "+ Log Block" Action Chip
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primaryAccent)
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingBlock = null
                                prefillCategoryName = null
                                prefillOvernight = false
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
        }

        // 4. Chronological Timeline Items + Cancelled Class Gap Hooks + Untracked Gap Indicators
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
                        text = "Your 24-hour timeline is open",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Log last night's sleep, college lectures appear automatically, and tap any custom tile to track your real day.",
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                    UntrackedGapRow(
                        startMinute = 9 * 60,
                        endMinute = 11 * 60,
                        use24HourFormat = use24HourFormat,
                        customLabel = "+ Log Morning Block (${FocusLogic.formatMinuteOfDay(9 * 60, use24HourFormat)} – ${FocusLogic.formatMinuteOfDay(11 * 60, use24HourFormat)})",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            editingBlock = null
                            prefillCategoryName = null
                            prefillOvernight = false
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
                        is TimelineRow.CancelledClassGapRow -> row.key
                        is TimelineRow.GapRow -> "gap_${row.startMinute}_${row.endMinute}"
                    }
                }
            ) { row ->
                when (row) {
                    is TimelineRow.CancelledClassGapRow -> {
                        CancelledClassGapHookRow(
                            subjectName = row.subjectName,
                            startMinute = row.startMinute,
                            endMinute = row.endMinute,
                            use24HourFormat = use24HourFormat,
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingBlock = null
                                prefillCategoryName = null
                                prefillOvernight = false
                                prefillStart = row.startMinute
                                prefillEnd = row.endMinute
                                showBlockSheet = true
                            }
                        )
                    }
                    is TimelineRow.GapRow -> {
                        UntrackedGapRow(
                            startMinute = row.startMinute,
                            endMinute = row.endMinute,
                            use24HourFormat = use24HourFormat,
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingBlock = null
                                prefillCategoryName = null
                                prefillOvernight = false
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
                                    durationMinutes = item.durationMinutes,
                                    isOvernight = false,
                                    use24HourFormat = use24HourFormat,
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
                                val catName = FocusLogic.resolveCategoryName(blk)
                                val impact = FocusLogic.resolveImpactType(blk)
                                val catEntity = categoryLookup[catName.lowercase(Locale.ENGLISH)]
                                val impactFallback = when (impact) {
                                    TimeImpactType.PRODUCTIVE -> productiveColor
                                    TimeImpactType.ESSENTIAL -> essentialColor
                                    TimeImpactType.RECHARGE -> rechargeColor
                                    TimeImpactType.SLEEP -> sleepColor
                                    TimeImpactType.LEAK -> leakColor
                                }
                                val accent = if (impact == TimeImpactType.LEAK && catEntity?.impactType == TimeImpactType.RECHARGE.key) {
                                    leakColor
                                } else {
                                    parseHexColorSafe(catEntity?.colorHex, impactFallback)
                                }
                                val subtitleText = buildString {
                                    if (blk.note.isNotBlank()) {
                                        append(blk.note)
                                    } else {
                                        append(impact.label)
                                        if (item.isOvernight) append(" • Overnight")
                                    }
                                }
                                TimelineBlockCard(
                                    startMinute = blk.startMinute,
                                    endMinute = blk.endMinute,
                                    durationMinutes = item.durationMinutes,
                                    isOvernight = item.isOvernight,
                                    use24HourFormat = use24HourFormat,
                                    title = blk.title,
                                    subtitle = subtitleText,
                                    badgeLabel = catName,
                                    accentColor = accent,
                                    isReadOnly = false,
                                    onEdit = {
                                        CaliperSoundManager.playSnap(view)
                                        editingBlock = blk
                                        prefillCategoryName = null
                                        prefillOvernight = false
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
            categories = timeCategories,
            allTimeBlocks = timeBlocks,
            editingBlock = editingBlock,
            prefillStartMinute = prefillStart,
            prefillEndMinute = prefillEnd,
            prefillCategoryName = prefillCategoryName,
            prefillOvernight = prefillOvernight,
            use24HourFormat = use24HourFormat,
            onDismiss = {
                showBlockSheet = false
                editingBlock = null
                prefillCategoryName = null
                prefillOvernight = false
                prefillStart = null
                prefillEnd = null
            },
            onSave = { startMin, endMin, title, categoryName, impactType, isOvernight, note, existingId ->
                onSaveTimeBlock(selectedDateStr, startMin, endMin, title, categoryName, impactType, isOvernight, note, existingId)
            },
            onDelete = { id -> onDeleteTimeBlock(id) },
            onCreateCategory = onCreateCategory,
            onUpdateCategory = onUpdateCategory,
            onHideOrDeleteCategory = onHideOrDeleteCategory
        )
    }

    if (showGoalDialog) {
        var draftGoalMins by remember(dailyStudyGoalMinutes) { mutableIntStateOf(dailyStudyGoalMinutes) }
        var draftRechargeMins by remember(dailyRechargeBudgetMinutes) { mutableIntStateOf(dailyRechargeBudgetMinutes) }
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Daily Targets & Budget",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Daily Study Goal (Self-Study + Skills)",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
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
                                contentDescription = "Decrease study goal 30 minutes",
                                tint = if (draftGoalMins > 60) colors.primaryAccent else colors.textMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = FocusLogic.formatHoursDecimal(draftGoalMins),
                            color = colors.textPrimary,
                            fontSize = 22.sp,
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
                                contentDescription = "Increase study goal 30 minutes",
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
                                    .background(if (selected) colors.primaryAccent else colors.surfaceVariant)
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        draftGoalMins = preset
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = FocusLogic.formatHoursDecimal(preset),
                                    color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = "Daily Recharge Budget (0.5h – 4.0h)",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Guilt-free leisure allowance. Time beyond this budget counts as overflow drift.",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (draftRechargeMins > 30) {
                                    CaliperSoundManager.playSnap(view)
                                    draftRechargeMins = (draftRechargeMins - 30).coerceAtLeast(30)
                                }
                            },
                            enabled = draftRechargeMins > 30
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RemoveCircleOutline,
                                contentDescription = "Decrease recharge budget 30 minutes",
                                tint = if (draftRechargeMins > 30) RechargeAccentColor else colors.textMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = FocusLogic.formatHoursDecimal(draftRechargeMins),
                            color = RechargeAccentColor,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        IconButton(
                            onClick = {
                                if (draftRechargeMins < 240) {
                                    CaliperSoundManager.playSnap(view)
                                    draftRechargeMins = (draftRechargeMins + 30).coerceAtMost(240)
                                }
                            },
                            enabled = draftRechargeMins < 240
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddCircleOutline,
                                contentDescription = "Increase recharge budget 30 minutes",
                                tint = if (draftRechargeMins < 240) RechargeAccentColor else colors.textMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(60, 90, 120, 180).forEach { preset ->
                            val selected = draftRechargeMins == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) RechargeAccentColor else colors.surfaceVariant)
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        draftRechargeMins = preset
                                    }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = FocusLogic.formatHoursDecimal(preset),
                                    color = if (selected) Color.White else colors.textSecondary,
                                    fontSize = 11.sp,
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
                        onUpdateDailyRechargeBudget(draftRechargeMins)
                        showGoalDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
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
    durationMinutes: Int,
    isOvernight: Boolean,
    use24HourFormat: Boolean,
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Column: Exact Time Range & Duration Chip
        Column(
            modifier = Modifier.width(74.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = FocusLogic.formatMinuteOfDay(startMinute, use24HourFormat) + if (isOvernight) " (prev)" else "",
                color = colors.textPrimary,
                fontSize = if (isOvernight) 9.5.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FocusLogic.formatMinuteOfDay(endMinute, use24HourFormat),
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
                    text = FocusLogic.formatMinutesCompact(durationMinutes),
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
                .width(18.dp)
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
private fun CancelledClassGapHookRow(
    subjectName: String,
    startMinute: Int,
    endMinute: Int,
    use24HourFormat: Boolean,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    val timeRange = "${FocusLogic.formatMinuteOfDay(startMinute, use24HourFormat)} – ${FocusLogic.formatMinuteOfDay(endMinute, use24HourFormat)}"

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.warnAmber.copy(alpha = if (colors.isDark) 0.10f else 0.08f))
            .clickable(onClick = onClick)
            .testTag("timeline_cancelled_gap_${startMinute}_${endMinute}")
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = colors.warnAmber.copy(alpha = 0.55f),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                )
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.warnAmber.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.EventBusy,
                    contentDescription = "Cancelled class slot",
                    tint = colors.warnAmber,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Class Cancelled • $subjectName ($timeRange)",
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Tap to log what you did",
                    color = colors.warnAmber,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.Rounded.AddCircleOutline,
                contentDescription = "Log cancelled slot",
                tint = colors.warnAmber,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun UntrackedGapRow(
    startMinute: Int,
    endMinute: Int,
    use24HourFormat: Boolean = false,
    customLabel: String? = null,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    val gapMins = (endMinute - startMinute).coerceAtLeast(0)
    val label = customLabel ?: "+ Log ${FocusLogic.formatMinuteOfDay(startMinute, use24HourFormat)} – ${FocusLogic.formatMinuteOfDay(endMinute, use24HourFormat)} (${FocusLogic.formatMinutesCompact(gapMins)} untracked)"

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
    modifier: Modifier = Modifier,
    sleepColor: Color = SleepAccentColor,
    rechargeColor: Color = RechargeAccentColor
) {
    val colors = CaliperTheme.colors
    val productiveTotal = summary.productiveMinutes
    val segments = listOf(
        summary.collegeMinutes to collegeColor,
        (productiveTotal - summary.collegeMinutes).coerceAtLeast(0) to studyColor,
        summary.effectiveEssentialMinutes to roomColor,
        summary.normalRechargeMinutes to rechargeColor,
        summary.sleepMinutes to sleepColor,
        summary.totalDriftMinutes to leakColor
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
