package com.example.ui.screens.focus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.SubjectEntity
import com.example.domain.FocusCategory
import com.example.domain.FocusLogic
import com.example.domain.HabitComputedStats
import com.example.domain.HabitDayDot
import com.example.domain.HabitDayDotState
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Focus Sub-Tab A: Habits
 * - Top summary strip (Done today, Consistency %, Best Streak)
 * - Scheduled Today list with 7-day visual dot strip & Alt-day Shift +1 Day action
 * - Collapsible "Off / Rest Today (N)" drawer with optional Bonus Done marking
 */
@Composable
fun FocusHabitsSubTab(
    habits: List<HabitEntity>,
    habitLogs: List<HabitLogEntity>,
    subjects: List<SubjectEntity> = emptyList(),
    onToggleHabit: (habitId: Long, date: String, completed: Boolean, isBonus: Boolean) -> Unit,
    onShiftAlternateHabit: (HabitEntity) -> Unit,
    onEditHabit: (HabitEntity) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onOpenAddSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now() }
    val todayStr = remember(today) { today.format(DateTimeFormatter.ISO_LOCAL_DATE) }

    val activeHabits = remember(habits) { habits.filter { !it.isArchived } }
    val statsMap = remember(activeHabits, habitLogs, today) {
        activeHabits.associate { habit ->
            habit.id to FocusLogic.computeHabitStats(habit, habitLogs, today)
        }
    }

    val scheduledToday = remember(activeHabits, statsMap) {
        activeHabits.filter { statsMap[it.id]?.isScheduledToday == true }
    }
    val restToday = remember(activeHabits, statsMap) {
        activeHabits.filter { statsMap[it.id]?.isScheduledToday != true }
    }

    val doneTodayCount = remember(scheduledToday, statsMap) {
        scheduledToday.count { statsMap[it.id]?.isCompletedToday == true }
    }
    val overallConsistency = remember(activeHabits, statsMap) {
        val totalSched = activeHabits.sumOf { statsMap[it.id]?.totalScheduledDays ?: 0 }
        val totalComp = activeHabits.sumOf { statsMap[it.id]?.completedScheduledDays ?: 0 }
        if (totalSched > 0) ((totalComp * 100.0) / totalSched).toInt().coerceIn(0, 100) else 100
    }
    val bestStreak = remember(activeHabits, statsMap) {
        activeHabits.maxOfOrNull { statsMap[it.id]?.currentStreak ?: 0 } ?: 0
    }

    var showRestDrawer by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 114.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Top Summary Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .testTag("focus_habits_summary_strip"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HabitSummaryStat(
                    value = "$doneTodayCount / ${scheduledToday.size}",
                    label = "Done Today",
                    accent = colors.safeGreen,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(30.dp)
                        .background(colors.divider)
                )
                HabitSummaryStat(
                    value = "$overallConsistency%",
                    label = "Consistency",
                    accent = colors.primaryAccent,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(30.dp)
                        .background(colors.divider)
                )
                HabitSummaryStat(
                    value = "🔥 $bestStreak",
                    label = "Best Streak",
                    accent = colors.warnAmber,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Scheduled Today List
        if (scheduledToday.isEmpty() && restToday.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TrackChanges,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "No Routines Yet",
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Create daily, Sunday-only, or alternate-day habits with automatic midnight reset.",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onOpenAddSheet,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create First Habit", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (scheduledToday.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelfImprovement,
                        contentDescription = null,
                        tint = colors.safeGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Rest Day — No Scheduled Habits",
                            color = colors.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "All your active routines are resting today. Check Off / Rest Today below for bonus logs.",
                            color = colors.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = "SCHEDULED TODAY (${scheduledToday.size})",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                )
            }

            items(scheduledToday, key = { it.id }) { habit ->
                val stats = statsMap[habit.id] ?: return@items
                val subjectCode = subjects.find { it.id == habit.subjectId }?.code
                HabitRowCard(
                    habit = habit,
                    stats = stats,
                    subjectCode = subjectCode,
                    isRestRow = false,
                    onToggle = {
                        onToggleHabit(habit.id, todayStr, !stats.isCompletedToday, false)
                    },
                    onShiftOneDay = if (habit.isAlternateDay && !stats.isCompletedToday) {
                        { onShiftAlternateHabit(habit) }
                    } else null,
                    onEdit = { onEditHabit(habit) },
                    onDelete = { onDeleteHabit(habit.id) }
                )
            }
        }

        // 3. Collapsible "Off / Rest Today (N)" Drawer
        if (restToday.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                        .testTag("focus_rest_habits_drawer")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                showRestDrawer = !showRestDrawer
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Hotel,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Off / Rest Today (${restToday.size})",
                                color = colors.textSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            imageVector = if (showRestDrawer) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle Rest Habits",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = showRestDrawer,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            restToday.forEach { habit ->
                                val stats = statsMap[habit.id] ?: return@forEach
                                val subjectCode = subjects.find { it.id == habit.subjectId }?.code
                                HabitRowCard(
                                    habit = habit,
                                    stats = stats,
                                    subjectCode = subjectCode,
                                    isRestRow = true,
                                    onToggle = {
                                        onToggleHabit(habit.id, todayStr, !stats.isCompletedToday, true)
                                    },
                                    onShiftOneDay = null,
                                    onEdit = { onEditHabit(habit) },
                                    onDelete = { onDeleteHabit(habit.id) }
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
private fun HabitSummaryStat(
    value: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun HabitRowCard(
    habit: HabitEntity,
    stats: HabitComputedStats,
    subjectCode: String?,
    isRestRow: Boolean,
    onToggle: () -> Unit,
    onShiftOneDay: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = CaliperTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    val category = remember(habit.category) { FocusCategory.fromKey(habit.category) }
    val recurrence = remember(habit.daysOfWeekCsv, habit.isAlternateDay) {
        FocusLogic.recurrenceLabel(habit)
    }
    val reminderLabel = remember(habit.reminderTimeMinutes) {
        habit.reminderTimeMinutes?.let { FocusLogic.formatMinuteOfDay(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (isRestRow) colors.surfaceVariant else colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("focus_habit_card_${habit.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Checkbox target (48dp touch comfort via padding)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        if (stats.isCompletedToday) colors.safeGreen
                        else colors.surfaceVariant
                    )
                    .border(
                        width = if (stats.isCompletedToday) 0.dp else 1.3.dp,
                        color = if (stats.isCompletedToday) Color.Transparent else colors.textSecondary.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
                    .clickable(onClick = onToggle)
                    .testTag("focus_habit_check_${habit.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (stats.isCompletedToday) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Completed",
                        tint = if (colors.isDark) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = habit.title,
                    color = if (stats.isCompletedToday) colors.textSecondary else colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (stats.isCompletedToday) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (subjectCode != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = subjectCode,
                                color = colors.primaryAccent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = category.label,
                                color = colors.primaryAccent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(recurrence)
                            if (reminderLabel != null) {
                                append(" • ")
                                append(reminderLabel)
                            }
                        },
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isRestRow && stats.isBonusDoneToday) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.safeGreen.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Bonus Done",
                                color = colors.safeGreen,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Streak Badge
            if (stats.currentStreak > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.warnAmber.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "🔥 ${stats.currentStreak}",
                        color = colors.warnAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Overflow menu (Shift +1 Day for Alt, Edit, Delete)
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("focus_habit_menu_${habit.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Habit Options",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = colors.surfaceVariant
                ) {
                    if (onShiftOneDay != null) {
                        DropdownMenuItem(
                            text = { Text("Shift +1 Day", color = colors.primaryAccent, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onShiftOneDay()
                            }
                        )
                    }
                    if (isRestRow) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (stats.isCompletedToday) "Undo Bonus" else "Mark Bonus Done",
                                    color = colors.safeGreen
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Star, contentDescription = null, tint = colors.safeGreen, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onToggle()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Edit Routine", color = colors.textPrimary) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = colors.dangerRed) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.dangerRed, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }

        // 7-Day Mini Visual Strip (M T W T F S S leading up to today)
        SevenDayHabitStrip(
            dots = stats.last7Days,
            consistencyPercent = stats.consistencyPercent
        )
    }
}

@Composable
private fun SevenDayHabitStrip(
    dots: List<HabitDayDot>,
    consistencyPercent: Int
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.65f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            dots.forEach { dot ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = dot.dayLetter,
                        color = colors.textMuted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    when (dot.state) {
                        HabitDayDotState.DONE -> {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.safeGreen)
                            )
                        }
                        HabitDayDotState.MISSED -> {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colors.dangerRed)
                            )
                        }
                        HabitDayDotState.PENDING_TODAY -> {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .border(1.4.dp, colors.primaryAccent, CircleShape)
                            )
                        }
                        HabitDayDotState.REST -> {
                            Text(
                                text = "–",
                                color = colors.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 10.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = "$consistencyPercent%",
            color = colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
