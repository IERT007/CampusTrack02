package com.example.ui.screens.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.example.domain.FocusCategory
import com.example.domain.FocusLogic
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Alarm-Style Unified Add/Edit Modal Bottom Sheet (v2.2.0).
 * - Typing title triggers local auto-category detection (STUDY, COLLEGE, ROOM, HEALTH, GENERAL).
 * - Single-row alarm-style day selector (M T W T F S S + Alt) & slim Repeat switch.
 * - Routes to HabitEntity when Repeat/Alt is ON, or one-time TodoTaskEntity when Repeat is OFF.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedFocusAddSheet(
    editingHabit: HabitEntity? = null,
    defaultRepeatOn: Boolean = true,
    onDismiss: () -> Unit,
    onSaveHabit: (
        title: String,
        category: String,
        daysOfWeekCsv: String,
        isAlternateDay: Boolean,
        anchorDate: String,
        existingId: Long
    ) -> Unit,
    onSaveTodo: (
        title: String,
        category: String,
        dueDateTimeMillis: Long,
        scheduledDate: String
    ) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now() }
    val isoFormatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }

    var title by remember(editingHabit) { mutableStateOf(editingHabit?.title ?: "") }
    var manualCategoryOverride by remember(editingHabit) {
        mutableStateOf(editingHabit != null)
    }
    var selectedCategory by remember(editingHabit) {
        mutableStateOf(
            if (editingHabit != null) FocusCategory.fromKey(editingHabit.category)
            else FocusCategory.GENERAL
        )
    }

    var selectedDays by remember(editingHabit, defaultRepeatOn) {
        mutableStateOf(
            when {
                editingHabit != null -> FocusLogic.parseDaysOfWeek(editingHabit.daysOfWeekCsv)
                defaultRepeatOn -> setOf(1, 2, 3, 4, 5, 6, 7)
                else -> setOf(today.dayOfWeek.value)
            }
        )
    }
    var isAlternateDay by remember(editingHabit) {
        mutableStateOf(editingHabit?.isAlternateDay ?: false)
    }
    var isRepeatEnabled by remember(editingHabit, defaultRepeatOn) {
        mutableStateOf(if (editingHabit != null) true else defaultRepeatOn)
    }

    // Auto-detect category as user types unless manually overridden
    LaunchedEffect(title, manualCategoryOverride) {
        if (!manualCategoryOverride) {
            selectedCategory = FocusLogic.detectAutoCategory(title)
        }
    }

    val effectiveRepeat = isRepeatEnabled || isAlternateDay
    val dayPills = remember {
        listOf(
            1 to "M",
            2 to "T",
            3 to "W",
            4 to "T",
            5 to "F",
            6 to "S",
            7 to "S"
        )
    }

    val schedulePreviewText = remember(effectiveRepeat, isAlternateDay, selectedDays, today) {
        when {
            isAlternateDay -> "Repeats every 2nd day (1-on / 1-off) starting today"
            effectiveRepeat -> {
                val sorted = selectedDays.sorted()
                when {
                    sorted.isEmpty() -> "Select at least one day to repeat"
                    sorted.size == 7 -> "Repeats daily (Mon–Sun)"
                    sorted == listOf(1, 2, 3, 4, 5) -> "Repeats weekdays (Mon–Fri)"
                    sorted == listOf(6, 7) -> "Repeats weekends (Sat–Sun)"
                    else -> {
                        val names = mapOf(
                            1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu",
                            5 to "Fri", 6 to "Sat", 7 to "Sun"
                        )
                        "Repeats every ${sorted.mapNotNull { names[it] }.joinToString(", ")}"
                    }
                }
            }
            else -> {
                val targetDate = if (selectedDays.isNotEmpty()) {
                    val nearest = selectedDays
                        .map { FocusLogic.nextOccurrenceOfWeekday(it, today) }
                        .minOrNull() ?: today
                    nearest
                } else {
                    today
                }
                val label = when {
                    targetDate.isEqual(today) -> "Today"
                    targetDate.isEqual(today.plusDays(1)) -> "Tomorrow"
                    else -> targetDate.format(DateTimeFormatter.ofPattern("EEE, dd MMM"))
                }
                "One-time To-Do • Scheduled for $label"
            }
        }
    }

    val canSave = title.isNotBlank() && (!effectiveRepeat || isAlternateDay || selectedDays.isNotEmpty())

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
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (editingHabit != null) "Edit Routine" else if (effectiveRepeat) "New Routine" else "New Task",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (effectiveRepeat) "Alarm-style recurring habit" else "One-time focus task",
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Title input
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = {
                    Text(
                        text = "e.g., Thermal numericals, Laundry, Pushups...",
                        color = colors.textMuted,
                        fontSize = 13.5.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primaryAccent,
                    unfocusedBorderColor = colors.border,
                    focusedContainerColor = colors.surfaceVariant,
                    unfocusedContainerColor = colors.surfaceVariant,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focus_unified_title_input")
            )

            // Auto-detected Category Chips Row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (manualCategoryOverride) "Category" else "Auto-detected Category",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    FocusCategory.entries.forEach { cat ->
                        val isSelected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) colors.primaryAccent
                                    else colors.surfaceVariant
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = if (isSelected) colors.primaryAccent else colors.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    selectedCategory = cat
                                    manualCategoryOverride = true
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("focus_cat_chip_${cat.key}")
                        ) {
                            Text(
                                text = cat.label,
                                color = if (isSelected) colors.onPrimaryAccent else colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Alarm-Style Single-Row Day Pills + Alt Pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceVariant)
                    .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (isAlternateDay) 0.4f else 1f),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        dayPills.forEach { (isoDay, letter) ->
                            val isSelected = !isAlternateDay && (isoDay in selectedDays)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isAlternateDay -> colors.surface
                                            isSelected -> colors.primaryAccent
                                            else -> colors.surface
                                        }
                                    )
                                    .border(
                                        width = 0.5.dp,
                                        color = if (isSelected) colors.primaryAccent else colors.border,
                                        shape = CircleShape
                                    )
                                    .clickable(enabled = !isAlternateDay) {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        selectedDays = if (effectiveRepeat) {
                                            if (isoDay in selectedDays) selectedDays - isoDay
                                            else selectedDays + isoDay
                                        } else {
                                            // One-time task: single upcoming day selection
                                            if (selectedDays == setOf(isoDay)) emptySet()
                                            else setOf(isoDay)
                                        }
                                    }
                                    .testTag("focus_day_pill_$isoDay"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter,
                                    color = if (isSelected) colors.onPrimaryAccent else colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Compact Alt pill (1-on / 1-off alternate day mode)
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isAlternateDay) colors.primaryAccent else colors.surface)
                            .border(
                                width = 0.6.dp,
                                color = if (isAlternateDay) colors.primaryAccent else colors.border,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                isAlternateDay = !isAlternateDay
                                if (isAlternateDay) {
                                    isRepeatEnabled = true
                                }
                            }
                            .padding(horizontal = 11.dp)
                            .testTag("focus_alt_day_pill"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Alt",
                            color = if (isAlternateDay) colors.onPrimaryAccent else colors.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

                // Single slim Repeat Switch (ON / OFF)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = if (effectiveRepeat) colors.primaryAccent else colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(9.dp))
                        Column {
                            Text(
                                text = "Repeat",
                                color = colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = schedulePreviewText,
                                color = colors.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Switch(
                        checked = effectiveRepeat,
                        enabled = editingHabit == null,
                        onCheckedChange = { checked ->
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            isRepeatEnabled = checked
                            if (!checked) {
                                isAlternateDay = false
                                if (selectedDays.size > 1) {
                                    selectedDays = setOf(today.dayOfWeek.value)
                                }
                            } else if (selectedDays.isEmpty()) {
                                selectedDays = setOf(1, 2, 3, 4, 5, 6, 7)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onPrimaryAccent,
                            checkedTrackColor = colors.primaryAccent,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.surface
                        ),
                        modifier = Modifier.testTag("focus_repeat_switch")
                    )
                }
            }

            // Primary Save Action
            Button(
                onClick = {
                    if (!canSave) return@Button
                    val cleanTitle = title.trim()
                    if (effectiveRepeat) {
                        val csv = if (isAlternateDay) {
                            "1,2,3,4,5,6,7"
                        } else {
                            selectedDays.sorted().joinToString(",")
                        }
                        val anchor = when {
                            isAlternateDay && editingHabit?.isAlternateDay == true -> editingHabit.anchorDate
                            isAlternateDay -> today.format(isoFormatter)
                            editingHabit != null -> editingHabit.anchorDate
                            else -> today.format(isoFormatter)
                        }
                        onSaveHabit(
                            cleanTitle,
                            selectedCategory.key,
                            csv,
                            isAlternateDay,
                            anchor,
                            editingHabit?.id ?: 0L
                        )
                    } else {
                        val targetDate = if (selectedDays.isNotEmpty()) {
                            selectedDays
                                .map { FocusLogic.nextOccurrenceOfWeekday(it, today) }
                                .minOrNull() ?: today
                        } else {
                            today
                        }
                        val dueMillis = targetDate
                            .atTime(LocalTime.of(23, 59))
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                        onSaveTodo(
                            cleanTitle,
                            selectedCategory.key,
                            dueMillis,
                            targetDate.format(isoFormatter)
                        )
                    }
                    onDismiss()
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("focus_unified_save_btn")
            ) {
                Text(
                    text = when {
                        editingHabit != null -> "Update Routine"
                        effectiveRepeat -> "Save Habit"
                        else -> "Save To-Do"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
