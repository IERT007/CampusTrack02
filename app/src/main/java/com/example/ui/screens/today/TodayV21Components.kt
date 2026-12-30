package com.example.ui.screens.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.ExamEntity
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.HabitLogEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TestRecordEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.domain.DailyTimeSummary
import com.example.domain.FocusCategory
import com.example.domain.FocusLogic
import com.example.ui.SlotDisplayItem
import com.example.ui.screens.audit.TodoUrgencyBucket
import com.example.ui.screens.audit.prioritizeTodoTasks
import com.example.ui.screens.focus.TimeStackedBar
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private sealed interface TodayFocusRowItem {
    data class HabitItem(
        val habit: HabitEntity,
        val categoryLabel: String,
        val subjectCode: String?,
        val reminderTimeLabel: String?,
        val recurrenceLabel: String
    ) : TodayFocusRowItem

    data class TodoItem(
        val task: TodoTaskEntity,
        val subjectCode: String?,
        val formattedDue: String,
        val badgeText: String,
        val isOverdue: Boolean
    ) : TodayFocusRowItem
}

/**
 * Unified Today's Focus Strip on the Today Screen (v2.2.0).
 * Combines up to 3 top pending items for TODAY (today's scheduled Habits + overdue/due-today To-Dos)
 * with direct tactile checkboxes. Header opens the Focus tab; compact '+' opens UnifiedFocusAddSheet.
 * Zero thick red borders — uses only a subtle red indicator dot for overdue items.
 */
@Composable
fun TodaysFocusTodoCard(
    tasks: List<TodoTaskEntity>,
    subjects: List<SubjectEntity>,
    habits: List<HabitEntity> = emptyList(),
    habitLogs: List<HabitLogEntity> = emptyList(),
    onToggleTask: (id: Long, completed: Boolean) -> Unit,
    onToggleHabit: (habitId: Long) -> Unit = {},
    onOpenFullSheet: () -> Unit,
    onQuickAddFocus: () -> Unit = onOpenFullSheet,
    onOpenTodo: () -> Unit = onOpenFullSheet,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")) }
    val todayStr = remember(today) { today.format(DateTimeFormatter.ISO_LOCAL_DATE) }

    val completedHabitIdsToday = remember(habitLogs, todayStr) {
        habitLogs.filter { it.date == todayStr && (it.status == "DONE" || it.status == "BONUS_DONE") }
            .map { it.habitId }
            .toSet()
    }

    val pendingScheduledHabitsToday = remember(habits, completedHabitIdsToday, today) {
        habits.filter { habit ->
            !habit.isArchived &&
                FocusLogic.isHabitScheduledOn(habit, today) &&
                habit.id !in completedHabitIdsToday
        }
    }

    // Show ALL incomplete To-Dos sorted by priority: Overdue -> Due Today -> Upcoming / Undated
    val prioritizedPendingTodos = remember(tasks) {
        prioritizeTodoTasks(tasks).filter { !it.task.isCompleted }
    }

    val overdueCount = remember(prioritizedPendingTodos) {
        prioritizedPendingTodos.count { it.bucket == TodoUrgencyBucket.OVERDUE }
    }

    val visibleTodos = remember(prioritizedPendingTodos, subjects) {
        prioritizedPendingTodos.take(4).map { item ->
            val subj = subjects.find { it.id == item.task.subjectId }
            val isOverdue = item.bucket == TodoUrgencyBucket.OVERDUE
            val isDueToday = item.bucket == TodoUrgencyBucket.DUE_TODAY || item.task.scheduledDate == todayStr
            val chipLabel = when {
                isOverdue -> item.badgeText.ifBlank { "Overdue" }
                isDueToday -> "Today"
                else -> item.badgeText.ifBlank { "Upcoming" }
            }
            Triple(
                TodayFocusRowItem.TodoItem(
                    task = item.task,
                    subjectCode = subj?.code?.takeIf { it.isNotBlank() },
                    formattedDue = item.formattedDue,
                    badgeText = chipLabel,
                    isOverdue = isOverdue
                ),
                isDueToday,
                item.bucket
            )
        }
    }

    val totalPendingTodoCount = prioritizedPendingTodos.size
    val totalPendingAll = totalPendingTodoCount + pendingScheduledHabitsToday.size

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .testTag("todays_focus_todo_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // Header row: left navigates to Focus, right has View all + Quick Add '+'
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            onOpenTodo()
                        }
                        .padding(vertical = 2.dp)
                        .testTag("todays_focus_header"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "Today's Focus",
                        color = colors.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (overdueCount > 0) {
                        Spacer(modifier = Modifier.width(7.dp))
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.dangerRed)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$overdueCount Overdue",
                            color = colors.dangerRed,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    } else if (totalPendingAll > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "($totalPendingAll)",
                            color = colors.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (totalPendingTodoCount > 0) {
                        Text(
                            text = "View all ($totalPendingTodoCount)",
                            color = colors.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    onOpenTodo()
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                .testTag("todays_focus_view_all_todo_btn")
                        )
                    }

                    // Quick '+' pill -> UnifiedFocusAddSheet
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                onQuickAddFocus()
                            }
                            .testTag("todays_focus_quick_add_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Quick Add Task or Habit",
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (visibleTodos.isEmpty() && pendingScheduledHabitsToday.isEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (habits.isEmpty() && tasks.isEmpty()) {
                        "No pending tasks or habits. Tap + to add one."
                    } else {
                        "All tasks & today's habits are complete."
                    },
                    color = colors.textSecondary,
                    fontSize = 11.5.sp
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    visibleTodos.forEachIndexed { index, (item, isDueToday, _) ->
                        val chipTint = when {
                            item.isOverdue -> colors.dangerRed
                            isDueToday -> colors.primaryAccent
                            else -> colors.textSecondary
                        }
                        val chipBg = when {
                            item.isOverdue -> colors.dangerRed.copy(alpha = 0.12f)
                            isDueToday -> colors.primaryAccent.copy(alpha = 0.12f)
                            else -> colors.surfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    CaliperSoundManager.playSuccess()
                                    CaliperHapticManager.successClick(context)
                                    onToggleTask(item.task.id, true)
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                .testTag("focus_todo_row_${item.task.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceVariant)
                                    .border(
                                        1.2.dp,
                                        if (item.isOverdue) colors.dangerRed.copy(alpha = 0.75f)
                                        else colors.textSecondary.copy(alpha = 0.45f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {}

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (item.isOverdue) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(colors.dangerRed)
                                        )
                                    }
                                    Text(
                                        text = item.task.title,
                                        color = colors.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (item.subjectCode != null) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(colors.primaryAccent.copy(alpha = 0.12f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = item.subjectCode,
                                                color = colors.primaryAccent,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Text(
                                        text = buildString {
                                            if (item.subjectCode == null) {
                                                append("${FocusCategory.fromKey(item.task.category).label} • ")
                                            }
                                            append(item.formattedDue.ifBlank { "No due date" })
                                        },
                                        color = if (item.isOverdue) colors.dangerRed.copy(alpha = 0.85f) else colors.textSecondary,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(chipBg)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = item.badgeText,
                                    color = chipTint,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        if (index < visibleTodos.lastIndex || pendingScheduledHabitsToday.isNotEmpty()) {
                            HorizontalDivider(
                                color = colors.border,
                                thickness = 0.5.dp
                            )
                        }
                    }

                    // Keep up to 2 pending habits due today accessible directly below To-Dos
                    val visibleHabits = pendingScheduledHabitsToday.take(2)
                    visibleHabits.forEachIndexed { hIdx, habit ->
                        val subj = subjects.find { it.id == habit.subjectId }
                        val reminderLabel = habit.reminderTimeMinutes?.let { FocusLogic.formatMinuteOfDay(it) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    CaliperSoundManager.playSuccess()
                                    CaliperHapticManager.successClick(context)
                                    onToggleHabit(habit.id)
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                .testTag("focus_habit_row_${habit.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceVariant)
                                    .border(
                                        1.3.dp,
                                        colors.primaryAccent.copy(alpha = 0.7f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {}

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = habit.title,
                                    color = colors.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        if (subj != null && subj.code.isNotBlank()) append("${subj.code} • ")
                                        append(FocusCategory.fromKey(habit.category).label)
                                        append(" • ")
                                        append(FocusLogic.recurrenceLabel(habit))
                                        if (reminderLabel != null) append(" • $reminderLabel")
                                    },
                                    color = colors.textSecondary,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.primaryAccent.copy(alpha = 0.12f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (habit.isAlternateDay) "Alt" else "Habit",
                                    color = colors.primaryAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        if (hIdx < visibleHabits.lastIndex) {
                            HorizontalDivider(
                                color = colors.border,
                                thickness = 0.5.dp
                            )
                        }
                    }

                    if (pendingScheduledHabitsToday.size > 2) {
                        Text(
                            text = "+${pendingScheduledHabitsToday.size - 2} more habit(s) in Focus",
                            color = colors.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onOpenFullSheet() }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact Upcoming Exam Countdown Card with inline expandable Exam Date Sheet.
 * Displays the nearest upcoming exam (date >= today IST) and expands to list all upcoming exams.
 */
@Composable
fun UpcomingExamCountdownCard(
    upcomingExams: List<ExamEntity>,
    today: LocalDate,
    onAddExam: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (upcomingExams.isEmpty()) return

    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    var expanded by remember { mutableStateOf(false) }

    val sortedWithCountdown = remember(upcomingExams, today) {
        val dateFmt = DateTimeFormatter.ofPattern("dd MMM", java.util.Locale.ENGLISH)
        upcomingExams
            .sortedWith(compareBy({ it.date }, { it.startTime }))
            .map { exam ->
                val examDate = runCatching { LocalDate.parse(exam.date) }.getOrNull()
                val daysLeft = examDate?.let { ChronoUnit.DAYS.between(today, it) } ?: 0L
                val shortDate = examDate?.format(dateFmt) ?: exam.date
                Triple(exam, daysLeft.coerceAtLeast(0L), shortDate)
            }
    }

    val (nearestExam, nearestDays, nearestShortDate) = sortedWithCountdown.first()
    val nearestLabel = when (nearestDays) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "$nearestDays Days Left"
    }
    val urgencyColor = when {
        nearestDays <= 3L -> colors.dangerRed
        nearestDays <= 10L -> colors.warnAmber
        else -> colors.primaryAccent
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .testTag("upcoming_exam_countdown_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    CaliperSoundManager.playSnap(view)
                    CaliperHapticManager.tick(context)
                    expanded = !expanded
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(urgencyColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = urgencyColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Next Exam: ${nearestExam.subjectName}",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$nearestLabel ($nearestShortDate • ${nearestExam.startTime})",
                        color = urgencyColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceVariant)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${sortedWithCountdown.size}",
                        color = colors.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse exam sheet" else "Expand exam sheet",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(color = colors.border, thickness = 0.5.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EXAM DATE SHEET",
                        color = colors.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    TextButton(
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            onAddExam()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("exam_sheet_add_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Add Exam",
                            color = colors.primaryAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                sortedWithCountdown.forEachIndexed { idx, (exam, daysLeft, shortDate) ->
                    val pillText = when (daysLeft) {
                        0L -> "Today"
                        1L -> "1d"
                        else -> "${daysLeft}d"
                    }
                    val pillColor = when {
                        daysLeft <= 3L -> colors.dangerRed
                        daysLeft <= 10L -> colors.warnAmber
                        else -> colors.primaryAccent
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceVariant)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = exam.subjectName,
                                color = colors.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$shortDate • ${exam.startTime}–${exam.endTime} • ${exam.room}",
                                color = colors.textSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(pillColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = pillText,
                                color = pillColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    if (idx < sortedWithCountdown.lastIndex) {
                        Spacer(modifier = Modifier.height(0.dp))
                    }
                }
            }
        }
    }
}

/**
 * Compact Daily Time Pulse Bar rendered below the schedule on TodayScreen (v2.2.0).
 * Displays a thin proportional 5-bucket bar, concise hours summary, and "+ Log" jump pill.
 */
@Composable
fun DailyTimePulseBar(
    summary: DailyTimeSummary,
    onLogClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .clickable {
                CaliperSoundManager.playSnap(view)
                CaliperHapticManager.tick(context)
                onLogClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("today_daily_time_pulse_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timelapse,
                    contentDescription = null,
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Daily Time Pulse",
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                    .clickable {
                        CaliperSoundManager.playSnap(view)
                        CaliperHapticManager.tick(context)
                        onLogClick()
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("today_time_pulse_log_btn")
            ) {
                Text(
                    text = "+ Log",
                    color = colors.primaryAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        TimeStackedBar(
            summary = summary,
            collegeColor = colors.primaryAccent,
            studyColor = colors.safeGreen,
            skillsColor = colors.safeGreen,
            roomColor = com.example.ui.screens.focus.EssentialAccentColor,
            rechargeColor = com.example.ui.screens.focus.RechargeAccentColor,
            sleepColor = com.example.ui.screens.focus.SleepAccentColor,
            leakColor = colors.dangerRed,
            barHeight = 6.dp
        )

        val summaryLine = if (summary.totalLoggedMinutes == 0) {
            "No time logged yet — tap + Log to audit today's 24 hours"
        } else {
            val parts = buildList {
                if (summary.productiveMinutes > 0) add("Core ${FocusLogic.formatHoursDecimal(summary.productiveMinutes)}")
                if (summary.effectiveEssentialMinutes > 0) add("Ess ${FocusLogic.formatHoursDecimal(summary.effectiveEssentialMinutes)}")
                if (summary.normalRechargeMinutes > 0) add("Rech ${FocusLogic.formatHoursDecimal(summary.normalRechargeMinutes)}")
                if (summary.sleepMinutes > 0) add("Sleep ${FocusLogic.formatHoursDecimal(summary.sleepMinutes)}")
                if (summary.totalDriftMinutes > 0) add("Drift ${FocusLogic.formatHoursDecimal(summary.totalDriftMinutes)}")
            }
            parts.joinToString(" • ")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summaryLine,
                color = colors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val ratio = summary.focusBalancePercent
            if (ratio != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$ratio% Bal",
                    color = when {
                        ratio >= 65 -> colors.safeGreen
                        ratio >= 40 -> colors.warnAmber
                        else -> colors.dangerRed
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            } else if (summary.isRoutineOnly) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Routine",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "--%",
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Slim Expandable Lecture Card (~76.dp collapsed) — ColorOS Minimal Redesign.
 * Collapsed: Left vertical status bar, start time, bold Subject Title, subtle 1-line subtitle (Room • Faculty),
 * and single right-side Quick-Mark pill (✓ or current status chip).
 * Expanded (auto-expanded ONLY if LIVE): Slim 4-segment pill bar (Present | Bunk | Cancel | Off)
 * + compact action row (⇄ Substitute, Shift Time, Class Test, Edit, Delete).
 */
@Composable
fun SlimExpandableLectureCard(
    item: SlotDisplayItem,
    testRecord: TestRecordEntity?,
    onEditClick: (() -> Unit)? = null,
    onDeleteSlot: (() -> Unit)? = null,
    onSubstituteClick: (() -> Unit)? = null,
    onRescheduleClick: (() -> Unit)? = null,
    onRevertReschedule: (() -> Unit)? = null,
    onEnterMarksClick: ((TestRecordEntity) -> Unit)? = null,
    onUndo: (() -> Unit)? = null,
    onStatusChange: (status: String, isProxy: Boolean, notes: String?) -> Unit,
    onSaveTest: (testName: String, marksObtained: Double?, maxMarks: Double) -> Unit,
    onDeleteTest: (testId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val currentLog = item.currentLog
    val currentStatus = currentLog?.status
    val isProxy = currentLog?.isProxy ?: false
    val isExtraClass = item.slot.roomNo.contains("Extra", ignoreCase = true) || item.isDateSpecificExtra
    val isSubstituteExtra = item.slot.roomNo.contains("Substitute", ignoreCase = true)

    // Auto-expand ONLY the currently LIVE ongoing class; all others start clean & slim
    var isExpanded by remember(item.slot.id, item.isOngoing) { mutableStateOf(item.isOngoing) }
    var isTestEditorOpen by remember { mutableStateOf(false) }
    var marksObtainedInput by remember(testRecord) { mutableStateOf(testRecord?.marksObtained?.toString() ?: "") }
    var maxMarksInput by remember(testRecord) { mutableStateOf(testRecord?.maxMarks?.toString() ?: "20") }

    val statusBarColor = when {
        currentStatus == "attended" -> colors.safeGreen
        currentStatus == "bunked" -> colors.dangerRed
        currentStatus == "cancelled_by_faculty" -> colors.warnAmber
        currentStatus == "college_off" -> colors.offSlate
        item.isOngoing -> colors.primaryAccent
        else -> colors.textSecondary.copy(alpha = 0.28f)
    }

    val statusPillLabel = when (currentStatus) {
        "attended" -> if (isProxy) "Proxy" else "Present"
        "bunked" -> "Bunked"
        "cancelled_by_faculty" -> "Cancelled"
        "college_off" -> "Off"
        else -> null
    }

    val subtitleText = buildString {
        append(item.slot.roomNo)
        val faculty = item.subject?.facultyName?.takeIf { it.isNotBlank() }
        if (faculty != null) {
            append(" • ")
            append(faculty)
        }
        val notes = currentLog?.notes?.takeIf { it.startsWith("Replaced by", ignoreCase = true) }
        if (notes != null) {
            append(" • ")
            append(notes)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .clickable {
                CaliperSoundManager.playSnap(view)
                isExpanded = !isExpanded
            }
            .testTag("lecture_card_${item.slot.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // --- Collapsed Primary Row (~52dp inner + 24dp vertical padding = ~76dp total) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Vertical Status Bar
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusBarColor)
                )

                Spacer(modifier = Modifier.width(12.dp))

                // Start Time Column
                Column(
                    modifier = Modifier.width(48.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = item.slot.startTime,
                        color = if (item.isOngoing) colors.primaryAccent else colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (item.isOngoing) {
                        Text(
                            text = "LIVE",
                            color = colors.primaryAccent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp
                        )
                    } else if (isSubstituteExtra) {
                        Text(
                            text = "SUB",
                            color = colors.primaryAccent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (isExtraClass) {
                        Text(
                            text = "EXTRA",
                            color = colors.primaryAccent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (item.isRescheduled) {
                        Text(
                            text = "SHIFT",
                            color = colors.warnAmber,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = item.slot.endTime,
                            color = colors.textSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Subject Title & 1-Line Subtitle
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.subject?.name ?: "Scheduled Lecture",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitleText,
                        color = colors.textSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Right-Side Single Quick-Mark Pill (✓ when unmarked, or Status Chip when marked)
                if (statusPillLabel == null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                            .clickable {
                                CaliperSoundManager.playSuccess()
                                CaliperHapticManager.successClick(context)
                                onStatusChange("attended", false, null)
                            }
                            .testTag("quick_mark_present_${item.slot.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Quick Mark Present",
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(statusBarColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                isExpanded = !isExpanded
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = statusPillLabel,
                            color = statusBarColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Compact Test Score Ribbon if a test is recorded on this slot
            if (testRecord != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val isPending = testRecord.marksObtained == null
                val pct = if (!isPending && testRecord.maxMarks > 0) {
                    ((testRecord.marksObtained ?: 0.0) / testRecord.maxMarks) * 100.0
                } else 0.0
                val testColor = when {
                    isPending -> colors.warnAmber
                    pct >= 75.0 -> colors.safeGreen
                    pct >= 50.0 -> colors.warnAmber
                    else -> colors.dangerRed
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .clickable { onEnterMarksClick?.invoke(testRecord) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.Assignment,
                            contentDescription = null,
                            tint = testColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPending) {
                                "${testRecord.testName} • Marks Pending"
                            } else {
                                "${testRecord.testName}: ${testRecord.marksObtained}/${testRecord.maxMarks} (${String.format("%.0f", pct)}%)"
                            },
                            color = colors.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isPending) "Enter" else "Edit",
                            color = testColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove Test",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { onDeleteTest(testRecord.id) }
                        )
                    }
                }
            }

            // --- Smooth Inline Expanded Controls ---
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(10.dp))

                    // Slim 4-Segment Pill Bar (Present | Bunk | Cancel | Off)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceVariant)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        SegmentStatusPill(
                            label = "Present",
                            isSelected = currentStatus == "attended",
                            activeColor = colors.safeGreen,
                            activeTextColor = if (colors.isDark) Color.Black else Color.White,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                CaliperSoundManager.playSuccess()
                                CaliperHapticManager.successClick(context)
                                onStatusChange("attended", isProxy, currentLog?.notes)
                            }
                        )
                        SegmentStatusPill(
                            label = "Bunk",
                            isSelected = currentStatus == "bunked",
                            activeColor = colors.dangerRed,
                            activeTextColor = Color.White,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                CaliperSoundManager.playThud()
                                CaliperHapticManager.bunkDoubleTap(context)
                                onStatusChange("bunked", false, currentLog?.notes)
                            }
                        )
                        SegmentStatusPill(
                            label = "Cancel",
                            isSelected = currentStatus == "cancelled_by_faculty",
                            activeColor = colors.warnAmber,
                            activeTextColor = if (colors.isDark) Color.Black else Color.White,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                CaliperSoundManager.playPip()
                                CaliperHapticManager.tick(context)
                                onStatusChange("cancelled_by_faculty", false, "Faculty absent")
                            }
                        )
                        SegmentStatusPill(
                            label = "Off",
                            isSelected = currentStatus == "college_off",
                            activeColor = colors.offSlate,
                            activeTextColor = Color.White,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                onStatusChange("college_off", false, "College closure")
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Compact Secondary Action Row (⇄ Substitute | Class Test | Shift | Edit | Delete | Undo)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onSubstituteClick != null && !item.isDateSpecificExtra) {
                            CompactActionChip(
                                icon = Icons.Rounded.SwapHoriz,
                                label = "Substitute",
                                tint = colors.primaryAccent,
                                testTag = "substitute_slot_${item.slot.id}",
                                onClick = {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    onSubstituteClick()
                                }
                            )
                        }

                        CompactActionChip(
                            icon = Icons.Rounded.EditNote,
                            label = if (testRecord != null) "Update Test" else "Class Test",
                            tint = colors.textPrimary,
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                isTestEditorOpen = !isTestEditorOpen
                            }
                        )

                        if (onRescheduleClick != null) {
                            CompactActionChip(
                                icon = Icons.Rounded.Schedule,
                                label = if (item.isRescheduled) "Shifted" else "Shift",
                                tint = if (item.isRescheduled) colors.warnAmber else colors.textPrimary,
                                onClick = {
                                    CaliperSoundManager.playSnap(view)
                                    onRescheduleClick()
                                }
                            )
                        }

                        if (item.isRescheduled && onRevertReschedule != null) {
                            CompactActionChip(
                                icon = Icons.Rounded.Restore,
                                label = "Revert",
                                tint = colors.primaryAccent,
                                onClick = { onRevertReschedule() }
                            )
                        }

                        if (onUndo != null && currentLog != null) {
                            CompactActionChip(
                                icon = Icons.Rounded.Undo,
                                label = "Undo",
                                tint = colors.warnAmber,
                                onClick = {
                                    CaliperSoundManager.playSnap(view)
                                    onUndo()
                                }
                            )
                        }

                        if (onEditClick != null) {
                            CompactActionChip(
                                icon = Icons.Rounded.Edit,
                                label = "Edit",
                                tint = colors.textPrimary,
                                onClick = {
                                    CaliperSoundManager.playSnap(view)
                                    onEditClick()
                                }
                            )
                        }

                        if (onDeleteSlot != null) {
                            CompactActionChip(
                                icon = Icons.Rounded.DeleteOutline,
                                label = "Delete",
                                tint = colors.dangerRed,
                                testTag = "delete_slot_${item.slot.id}",
                                onClick = onDeleteSlot
                            )
                        }
                    }

                    // Inline Class Test Editor
                    AnimatedVisibility(visible = isTestEditorOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceVariant)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = marksObtainedInput,
                                    onValueChange = { marksObtainedInput = it },
                                    label = { Text("Marks (blank=Pending)", fontSize = 10.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = maxMarksInput,
                                    onValueChange = { maxMarksInput = it },
                                    label = { Text("Max", fontSize = 10.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.width(84.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { isTestEditorOpen = false }) {
                                    Text("Cancel", color = colors.textSecondary, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = {
                                        val maxVal = maxMarksInput.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 20.0
                                        val obtVal = marksObtainedInput.trim().toDoubleOrNull()
                                        onSaveTest("Class Test", obtVal, maxVal)
                                        isTestEditorOpen = false
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.primaryAccent,
                                        contentColor = colors.onPrimaryAccent
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                ) {
                                    Text("Save Test", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentStatusPill(
    label: String,
    isSelected: Boolean,
    activeColor: Color,
    activeTextColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (isSelected) activeColor else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) activeTextColor else colors.textSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * Compact Quick Mark Bottom Sheet replacing bulky boxed All Present / Mass Bunk / College Off cards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMarkBottomSheet(
    dateLabel: String,
    onDismiss: () -> Unit,
    onMarkAllPresent: () -> Unit,
    onMarkMassBunk: () -> Unit,
    onMarkCollegeOff: () -> Unit,
    onOpenTimetable: () -> Unit,
    onOpenHolidays: () -> Unit
) {
    val colors = CaliperTheme.colors
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Quick Mark",
                color = colors.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Apply a bulk attendance state for $dateLabel",
                color = colors.textSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            QuickMarkActionRow(
                icon = Icons.Rounded.DoneAll,
                title = "All Present",
                subtitle = "Mark every scheduled period as attended",
                accent = colors.safeGreen,
                testTag = "quick_mark_all_present",
                onClick = {
                    CaliperSoundManager.playSuccess()
                    CaliperHapticManager.successClick(context)
                    onMarkAllPresent()
                    onDismiss()
                }
            )

            QuickMarkActionRow(
                icon = Icons.Rounded.DoNotDisturbOn,
                title = "Mass Bunk",
                subtitle = "Mark all scheduled periods as bunked",
                accent = colors.dangerRed,
                testTag = "quick_mark_mass_bunk",
                onClick = {
                    CaliperSoundManager.playThud()
                    CaliperHapticManager.bunkDoubleTap(context)
                    onMarkMassBunk()
                    onDismiss()
                }
            )

            QuickMarkActionRow(
                icon = Icons.Rounded.EventBusy,
                title = "College Off",
                subtitle = "Institutional closure or holiday (zero penalty)",
                accent = colors.offSlate,
                testTag = "quick_mark_college_off",
                onClick = {
                    CaliperSoundManager.playSnap()
                    CaliperHapticManager.tick(context)
                    onMarkCollegeOff()
                    onDismiss()
                }
            )

            HorizontalDivider(
                color = colors.border,
                thickness = 0.5.dp,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable {
                            onDismiss()
                            onOpenTimetable()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Weekly Slots",
                        color = colors.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable {
                            onDismiss()
                            onOpenHolidays()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Holidays",
                        color = colors.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickMarkActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = colors.textSecondary, fontSize = 11.5.sp)
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * One-Tap Substitute Dialog:
 * Pick replacement subject from existing subjects + scope ("Only This Day" vs "This Day Onward").
 */
@Composable
fun SubstituteLectureDialog(
    item: SlotDisplayItem,
    selectedDate: String,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onConfirmOnlyThisDay: (SubjectEntity) -> Unit,
    onConfirmThisDayOnward: (SubjectEntity) -> Unit
) {
    val colors = CaliperTheme.colors
    val candidateSubjects = remember(subjects, item.slot.subjectId) {
        subjects.filter { it.id != item.slot.subjectId }.ifEmpty { subjects }
    }
    var selectedSubjectId by remember(candidateSubjects) {
        mutableLongStateOf(candidateSubjects.firstOrNull()?.id ?: -1L)
    }
    var applyOnward by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text(
                    text = "Substitute Lecture",
                    color = colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Replacing ${item.subject?.name ?: "Class"} (${item.slot.startTime}–${item.slot.endTime})",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Replacement Subject",
                    color = colors.textSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    candidateSubjects.forEach { sub ->
                        val isSelected = sub.id == selectedSubjectId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.primaryAccent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { selectedSubjectId = sub.id }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedSubjectId = sub.id },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${sub.code} — ${sub.name}",
                                    color = if (isSelected) colors.primaryAccent else colors.textPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = sub.facultyName,
                                    color = colors.textSecondary,
                                    fontSize = 10.5.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Apply Scope",
                    color = colors.textSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScopeOptionCard(
                        title = "Only This Day ($selectedDate)",
                        subtitle = "Original class marked Cancelled (zero penalty); replacement added for today only.",
                        selected = !applyOnward,
                        testTag = "substitute_scope_today",
                        onClick = { applyOnward = false }
                    )
                    ScopeOptionCard(
                        title = "This Day Onward",
                        subtitle = "Updates recurring weekly slot from $selectedDate forward. Past history stays untouched.",
                        selected = applyOnward,
                        testTag = "substitute_scope_onward",
                        onClick = { applyOnward = true }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val replacement = candidateSubjects.find { it.id == selectedSubjectId } ?: return@Button
                    if (applyOnward) {
                        onConfirmThisDayOnward(replacement)
                    } else {
                        onConfirmOnlyThisDay(replacement)
                    }
                    onDismiss()
                },
                enabled = candidateSubjects.any { it.id == selectedSubjectId },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("confirm_substitute_btn")
            ) {
                Text("Confirm", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun ScopeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.primaryAccent.copy(alpha = 0.12f) else colors.surfaceVariant)
            .border(
                width = if (selected) 1.dp else 0.5.dp,
                color = if (selected) colors.primaryAccent else colors.border,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            )
        }
    }
}

/**
 * Exam Day Hero Card — displayed on scheduled Exam Dates (suppresses regular weekly lectures).
 */
@Composable
fun ExamDayHeroCard(
    exam: ExamEntity,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val countdownLabel = remember(exam.date, exam.startTime, exam.endTime) {
        computeExamCountdown(exam.date, exam.startTime, exam.endTime)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("exam_day_hero_${exam.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primaryAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = exam.examType.uppercase(),
                            color = colors.primaryAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceVariant)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = countdownLabel,
                            color = colors.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete Exam",
                            tint = colors.dangerRed.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = exam.subjectName,
                color = colors.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "${exam.startTime} – ${exam.endTime}",
                        color = colors.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.MeetingRoom,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = exam.room,
                        color = colors.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Regular classes suspended • Exams do not impact attendance %",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
        }
    }
}

private fun computeExamCountdown(dateStr: String, startTimeStr: String, endTimeStr: String): String {
    return try {
        val now = LocalDateTime.now()
        val examDate = LocalDate.parse(dateStr, DateTimeFormatter.ISO_LOCAL_DATE)
        val start = LocalTime.parse(startTimeStr)
        val end = try { LocalTime.parse(endTimeStr) } catch (_: Exception) { start.plusHours(3) }
        val startDateTime = LocalDateTime.of(examDate, start)
        val endDateTime = LocalDateTime.of(examDate, end)

        when {
            now.isAfter(endDateTime) -> "Completed"
            !now.isBefore(startDateTime) && !now.isAfter(endDateTime) -> "In Progress"
            examDate.isEqual(now.toLocalDate()) -> {
                val mins = ChronoUnit.MINUTES.between(now, startDateTime).coerceAtLeast(1L)
                val hrs = mins / 60L
                val rem = mins % 60L
                if (hrs > 0) "Starts in ${hrs}h ${rem}m" else "Starts in ${rem}m"
            }
            else -> {
                val days = ChronoUnit.DAYS.between(now.toLocalDate(), examDate)
                if (days == 1L) "Tomorrow" else "In $days days"
            }
        }
    } catch (_: Exception) {
        dateStr
    }
}

/**
 * Shared Add/Edit Exam Dialog (usable from Today screen and Settings Exam Schedule).
 */
@Composable
fun AddEditExamDialog(
    initialDate: String,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSaveExam: (date: String, subjectName: String, startTime: String, endTime: String, room: String, examType: String) -> Unit
) {
    val colors = CaliperTheme.colors
    var examDate by remember { mutableStateOf(initialDate) }
    var subjectName by remember { mutableStateOf(subjects.firstOrNull()?.name ?: "") }
    var startTime by remember { mutableStateOf("09:30") }
    var endTime by remember { mutableStateOf("12:30") }
    var room by remember { mutableStateOf("Exam Hall A") }
    var examType by remember { mutableStateOf("End-Sem") }

    val examTypes = listOf("End-Sem", "Mid-Sem", "Practical", "Viva")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Schedule Exam",
                color = colors.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = examDate,
                    onValueChange = { examDate = it },
                    label = { Text("Exam Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = subjectName,
                    onValueChange = { subjectName = it },
                    label = { Text("Subject / Paper Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (subjects.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        subjects.forEach { sub ->
                            val selected = subjectName.equals(sub.name, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                    .clickable { subjectName = sub.name }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = sub.code.ifBlank { sub.name },
                                    color = if (selected) colors.primaryAccent else colors.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    examTypes.forEach { type ->
                        val selected = examType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.primaryAccent else colors.surfaceVariant)
                                .clickable { examType = type }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = type,
                                color = if (selected) colors.onPrimaryAccent else colors.textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        label = { Text("Start") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        label = { Text("End") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    label = { Text("Exam Hall / Room") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (subjectName.isNotBlank() && examDate.isNotBlank()) {
                        onSaveExam(examDate, subjectName, startTime, endTime, room, examType)
                        onDismiss()
                    }
                },
                enabled = subjectName.isNotBlank() && examDate.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_exam_btn")
            ) {
                Text("Save Exam", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
