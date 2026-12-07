package com.example.ui.screens.audit

import com.example.data.local.entity.TodoTaskEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class TodoUrgencyBucket(val sortOrder: Int) {
    OVERDUE(0),
    DUE_TODAY(1),
    UPCOMING(2),
    COMPLETED(3)
}

data class PrioritizedTodoItem(
    val task: TodoTaskEntity,
    val bucket: TodoUrgencyBucket,
    val badgeText: String,
    val formattedDue: String
)

/**
 * Auto-Urgency Sorting Engine (v2.2.1):
 * Legacy duplicate TodoBottomSheet popup has been removed; all creation/editing is unified in
 * UnifiedFocusAddSheet and Focus -> To-Do.
 *
 * 1. Overdue & Incomplete (oldest overdue first) -> "Overdue"
 * 2. Due Today & Incomplete (soonest time first) -> "Due Today" or "Due in Xh/Xm"
 * 3. Upcoming & Incomplete (chronological by dueDateTimeMillis) -> "Tomorrow" / "In Xd"
 * 4. Completed (pushed to bottom)
 */
fun prioritizeTodoTasks(
    tasks: List<TodoTaskEntity>,
    nowMillis: Long = System.currentTimeMillis()
): List<PrioritizedTodoItem> {
    val zone = ZoneId.systemDefault()
    val nowDateTime = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDateTime()
    val today = nowDateTime.toLocalDate()
    val tomorrow = today.plusDays(1)
    val timeFormatter = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    val dateOnlyFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
    val dateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM • hh:mm a", Locale.ENGLISH)

    return tasks.map { task ->
        val dueDateTime = Instant.ofEpochMilli(task.dueDateTimeMillis).atZone(zone).toLocalDateTime()
        val dueDate = dueDateTime.toLocalDate()

        val formattedDue = if (task.hasExplicitTime) {
            when {
                dueDate.isEqual(today) -> "Today • ${dueDateTime.format(timeFormatter)}"
                dueDate.isEqual(tomorrow) -> "Tomorrow • ${dueDateTime.format(timeFormatter)}"
                else -> dueDateTime.format(dateTimeFormatter)
            }
        } else {
            when {
                dueDate.isEqual(today) -> "Today"
                dueDate.isEqual(tomorrow) -> "Tomorrow"
                else -> dueDate.format(dateOnlyFormatter)
            }
        }

        val isOverdue = when {
            task.isCompleted -> false
            task.hasExplicitTime -> task.dueDateTimeMillis < nowMillis
            else -> dueDate.isBefore(today)
        }

        val (bucket, badge) = when {
            task.isCompleted -> TodoUrgencyBucket.COMPLETED to "Done"
            isOverdue -> TodoUrgencyBucket.OVERDUE to "Overdue"
            dueDate.isEqual(today) -> {
                if (task.hasExplicitTime) {
                    val minsLeft = ChronoUnit.MINUTES.between(nowDateTime, dueDateTime).coerceAtLeast(1L)
                    val hoursLeft = minsLeft / 60L
                    val label = if (hoursLeft >= 1L) "Due in ${hoursLeft}h" else "Due in ${minsLeft}m"
                    TodoUrgencyBucket.DUE_TODAY to label
                } else {
                    TodoUrgencyBucket.DUE_TODAY to "Today"
                }
            }
            else -> {
                val daysLeft = ChronoUnit.DAYS.between(today, dueDate).coerceAtLeast(1L)
                val label = if (daysLeft == 1L) "Tomorrow" else "In ${daysLeft}d"
                TodoUrgencyBucket.UPCOMING to label
            }
        }

        PrioritizedTodoItem(
            task = task,
            bucket = bucket,
            badgeText = badge,
            formattedDue = formattedDue
        )
    }.sortedWith(
        compareBy<PrioritizedTodoItem> { it.bucket.sortOrder }
            .thenBy { if (it.bucket == TodoUrgencyBucket.COMPLETED) -it.task.dueDateTimeMillis else it.task.dueDateTimeMillis }
    )
}
