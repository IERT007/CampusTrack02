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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.domain.FocusCategory
import com.example.ui.screens.audit.TodoUrgencyBucket
import com.example.ui.screens.audit.prioritizeTodoTasks
import com.example.ui.theme.CaliperTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Focus Sub-Tab B: To-Do
 * - Active / Pending list with subtle red dot + "Overdue since dd MMM" (NO thick red borders)
 * - Collapsible Completed History Log ("Done on dd MMM") so finished tasks are never silently lost
 */
@Composable
fun FocusTodoSubTab(
    tasks: List<TodoTaskEntity>,
    subjects: List<SubjectEntity>,
    onToggleTask: (id: Long, completed: Boolean) -> Unit,
    onEditTask: (TodoTaskEntity) -> Unit = {},
    onDeleteTask: (id: Long) -> Unit,
    onOpenAddSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val ddMmmFormatter = remember { DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH) }

    val prioritizedAll = remember(tasks) { prioritizeTodoTasks(tasks) }
    val activeTasks = remember(prioritizedAll) { prioritizedAll.filter { !it.task.isCompleted } }
    val completedTasks = remember(tasks) {
        tasks.filter { it.isCompleted }
            .sortedByDescending { it.completedAt ?: it.createdAt }
    }

    var showCompletedHistory by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 114.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active / Pending section header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ACTIVE / PENDING (${activeTasks.size})",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                val overdueCount = activeTasks.count { it.bucket == TodoUrgencyBucket.OVERDUE }
                if (overdueCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.dangerRed)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "$overdueCount overdue",
                            color = colors.dangerRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (activeTasks.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                        .clickable { onOpenAddSheet() }
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        tint = colors.safeGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Inbox Clear",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "No pending tasks. Tap + Add to log an assignment, sheet, or chore.",
                            color = colors.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        } else {
            items(activeTasks, key = { it.task.id }) { item ->
                val task = item.task
                val subject = subjects.find { it.id == task.subjectId }
                val category = FocusCategory.fromKey(task.category)
                val isOverdue = item.bucket == TodoUrgencyBucket.OVERDUE
                val dueDateFormatted = remember(task.dueDateTimeMillis) {
                    Instant.ofEpochMilli(task.dueDateTimeMillis)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                        .format(ddMmmFormatter)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            onEditTask(task)
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("focus_todo_active_${task.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Checkbox
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .border(
                                width = 1.3.dp,
                                color = if (isOverdue) colors.dangerRed.copy(alpha = 0.7f) else colors.textSecondary.copy(alpha = 0.45f),
                                shape = CircleShape
                            )
                            .clickable {
                                CaliperSoundManager.playSuccess()
                                CaliperHapticManager.successClick(context)
                                onToggleTask(task.id, true)
                            }
                            .testTag("focus_todo_check_${task.id}"),
                        contentAlignment = Alignment.Center
                    ) {}

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.title,
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isOverdue) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.dangerRed)
                                )
                                Text(
                                    text = "Overdue since $dueDateFormatted",
                                    color = colors.dangerRed,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Text(
                                    text = item.formattedDue,
                                    color = colors.textSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            if (subject != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.primaryAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = subject.code,
                                        color = colors.primaryAccent,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.surfaceVariant)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = category.label,
                                        color = colors.textSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { onDeleteTask(task.id) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete Task",
                            tint = colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Collapsible Completed History Log
        if (completedTasks.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                        .testTag("focus_completed_todo_drawer")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                showCompletedHistory = !showCompletedHistory
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = colors.safeGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Completed History (${completedTasks.size})",
                                color = colors.textSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            imageVector = if (showCompletedHistory) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle Completed History",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = showCompletedHistory,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            completedTasks.forEach { task ->
                                val doneDateFormatted = remember(task.completedAt, task.dueDateTimeMillis) {
                                    val stamp = task.completedAt ?: task.dueDateTimeMillis
                                    Instant.ofEpochMilli(stamp)
                                        .atZone(ZoneId.systemDefault())
                                        .toLocalDate()
                                        .format(ddMmmFormatter)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceVariant)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.safeGreen)
                                            .clickable {
                                                onToggleTask(task.id, false)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Restore Task",
                                            tint = if (colors.isDark) Color.Black else Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.title,
                                            color = colors.textSecondary,
                                            fontSize = 13.sp,
                                            textDecoration = TextDecoration.LineThrough,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Done on $doneDateFormatted • ${FocusCategory.fromKey(task.category).label}",
                                            color = colors.textMuted,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteTask(task.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove History Item",
                                            tint = colors.textMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
