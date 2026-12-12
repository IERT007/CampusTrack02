package com.example.ui.screens.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.ui.MainViewModel
import com.example.ui.theme.CaliperTheme

enum class FocusSubTab(val title: String, val testTag: String) {
    HABITS("Habits", "focus_subtab_habits"),
    TODO("To-Do", "focus_subtab_todo"),
    TIME_LOG("Time Log", "focus_subtab_timelog")
}

/**
 * FocusScreen — CALIPER v2.2.1 Productivity, Habit & Hourly Time-Block Engine
 * Clean ColorOS segmented pill switcher: Habits | To-Do | Time Log
 */
@Composable
fun FocusScreen(
    viewModel: MainViewModel,
    activeSubTab: FocusSubTab,
    onSubTabChange: (FocusSubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val habits by viewModel.habits.collectAsState()
    val habitLogs by viewModel.habitLogs.collectAsState()
    val todoTasks by viewModel.todoTasks.collectAsState()
    val subjects by viewModel.subjects.collectAsState()
    val attendanceLogs by viewModel.logs.collectAsState()
    val slots by viewModel.slots.collectAsState()
    val extraSlots by viewModel.extraSlots.collectAsState()
    val overrides by viewModel.rescheduleOverrides.collectAsState()
    val timeBlocks by viewModel.timeBlocks.collectAsState()
    val timeCategories by viewModel.timeCategories.collectAsState()
    val dailyStudyGoalMinutes by viewModel.dailyStudyGoalMinutes.collectAsState()
    val dailyRechargeBudgetMinutes by viewModel.dailyRechargeBudgetMinutes.collectAsState()
    val is24HourFormat by viewModel.is24HourFormat.collectAsState()

    var showUnifiedAddSheet by remember { mutableStateOf(false) }
    var editingHabit by remember { mutableStateOf<HabitEntity?>(null) }
    var editingTodo by remember { mutableStateOf<TodoTaskEntity?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Focus Header Row + Segmented Pill Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Focus",
                        color = colors.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (activeSubTab) {
                            FocusSubTab.HABITS -> "Recurring routines & daily streaks"
                            FocusSubTab.TODO -> "Tasks, deadlines & history"
                            FocusSubTab.TIME_LOG -> "Chronological hourly time-block log"
                        },
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                }

                if (activeSubTab != FocusSubTab.TIME_LOG) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primaryAccent)
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                editingHabit = null
                                editingTodo = null
                                showUnifiedAddSheet = true
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("focus_add_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add Routine or Task",
                            tint = colors.onPrimaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add",
                            color = colors.onPrimaryAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // ColorOS 3-Way Segmented Pill Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(4.dp)
                    .testTag("focus_segmented_switcher"),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FocusSubTab.entries.forEach { tab ->
                    val isSelected = (tab == activeSubTab)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.primaryAccent else Color.Transparent)
                            .clickable {
                                if (!isSelected) {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    onSubTabChange(tab)
                                }
                            }
                            .padding(vertical = 9.dp)
                            .testTag(tab.testTag),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.title,
                            color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Active Sub-Tab Body
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when (activeSubTab) {
                FocusSubTab.HABITS -> {
                    FocusHabitsSubTab(
                        habits = habits,
                        habitLogs = habitLogs,
                        subjects = subjects,
                        onToggleHabit = { habitId, date, completed, isBonus ->
                            viewModel.toggleHabitDone(habitId, date, completed, isBonus)
                        },
                        onShiftAlternateHabit = { habit ->
                            viewModel.shiftHabitAlternateCycleByOneDay(habit)
                        },
                        onEditHabit = { habit ->
                            editingHabit = habit
                            editingTodo = null
                            showUnifiedAddSheet = true
                        },
                        onDeleteHabit = { id ->
                            viewModel.deleteHabit(id)
                        },
                        onOpenAddSheet = {
                            editingHabit = null
                            editingTodo = null
                            showUnifiedAddSheet = true
                        }
                    )
                }
                FocusSubTab.TODO -> {
                    FocusTodoSubTab(
                        tasks = todoTasks,
                        subjects = subjects,
                        onToggleTask = { id, completed ->
                            viewModel.toggleTodoTaskCompleted(id, completed)
                        },
                        onEditTask = { task ->
                            editingTodo = task
                            editingHabit = null
                            showUnifiedAddSheet = true
                        },
                        onDeleteTask = { id ->
                            viewModel.deleteTodoTask(id)
                        },
                        onOpenAddSheet = {
                            editingHabit = null
                            editingTodo = null
                            showUnifiedAddSheet = true
                        }
                    )
                }
                FocusSubTab.TIME_LOG -> {
                    FocusTimeLogSubTab(
                        attendanceLogs = attendanceLogs,
                        regularSlots = slots,
                        extraSlots = extraSlots,
                        overrides = overrides,
                        subjects = subjects,
                        timeBlocks = timeBlocks,
                        timeCategories = timeCategories,
                        habits = habits,
                        habitLogs = habitLogs,
                        dailyStudyGoalMinutes = dailyStudyGoalMinutes,
                        dailyRechargeBudgetMinutes = dailyRechargeBudgetMinutes,
                        use24HourFormat = is24HourFormat,
                        onUpdateDailyStudyGoal = { minutes ->
                            viewModel.setDailyStudyGoalMinutes(minutes)
                        },
                        onUpdateDailyRechargeBudget = { minutes ->
                            viewModel.setDailyRechargeBudgetMinutes(minutes)
                        },
                        onSaveTimeBlock = { date, startMin, endMin, title, categoryName, impactType, isOvernight, note, existingId ->
                            viewModel.saveTimeBlock(
                                date = date,
                                startMinute = startMin,
                                endMinute = endMin,
                                title = title,
                                existingId = existingId,
                                categoryName = categoryName,
                                impactType = impactType,
                                isOvernight = isOvernight,
                                note = note
                            )
                        },
                        onDeleteTimeBlock = { id ->
                            viewModel.deleteTimeBlock(id)
                        },
                        onCreateCategory = { name, impactType, colorHex, onCreated ->
                            viewModel.addTimeCategory(name, impactType, colorHex, onCreated)
                        },
                        onUpdateCategory = { cat ->
                            viewModel.updateTimeCategory(cat)
                        },
                        onHideOrDeleteCategory = { cat ->
                            viewModel.hideOrDeleteTimeCategory(cat)
                        }
                    )
                }
            }
        }
    }

    if (showUnifiedAddSheet) {
        UnifiedFocusAddSheet(
            subjects = subjects,
            editingHabit = editingHabit,
            editingTodo = editingTodo,
            defaultRepeatOn = (activeSubTab == FocusSubTab.HABITS),
            onDismiss = {
                showUnifiedAddSheet = false
                editingHabit = null
                editingTodo = null
            },
            onSaveHabit = { title, category, daysCsv, isAlt, anchor, existingId, subjectId, reminderMins ->
                viewModel.saveHabit(
                    title = title,
                    category = category,
                    daysOfWeekCsv = daysCsv,
                    isAlternateDay = isAlt,
                    anchorDate = anchor,
                    existingId = existingId,
                    subjectId = subjectId,
                    reminderTimeMinutes = reminderMins
                )
            },
            onSaveTodo = { title, category, subjectId, dueMillis, scheduledDate, hasExplicitTime, existingId ->
                viewModel.addTodoTask(
                    title = title,
                    subjectId = subjectId,
                    dueDateTimeMillis = dueMillis,
                    category = category,
                    scheduledDate = scheduledDate,
                    hasExplicitTime = hasExplicitTime,
                    existingId = existingId
                )
            }
        )
    }
}
