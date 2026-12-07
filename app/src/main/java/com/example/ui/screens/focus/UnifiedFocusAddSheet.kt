package com.example.ui.screens.focus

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.domain.FocusCategory
import com.example.domain.FocusLogic
import com.example.ui.theme.CaliperTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Single Unified Add/Edit Bottom Sheet for To-Dos and Habits (v2.2.1).
 * Used across Today, Focus -> To-Do, and Focus -> Habits:
 * 1. Title input with local auto-category keyword detection.
 * 2. Always-visible Date Picker pill + Optional Time Picker pill (with clear action).
 * 3. Category chips + optional Subject Tag chips (None + active semester subject codes).
 * 4. Progressive-disclosure Repeat switch:
 *    - OFF -> hides weekday pills, saves one-time To-Do for exact Date + optional Time + Subject.
 *    - ON  -> reveals alarm-style M T W T F S S + Alt pills, saves Habit with Date as anchorDate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedFocusAddSheet(
    subjects: List<SubjectEntity> = emptyList(),
    editingHabit: HabitEntity? = null,
    editingTodo: TodoTaskEntity? = null,
    defaultRepeatOn: Boolean = false,
    onDismiss: () -> Unit,
    onSaveHabit: (
        title: String,
        category: String,
        daysOfWeekCsv: String,
        isAlternateDay: Boolean,
        anchorDate: String,
        existingId: Long,
        subjectId: Long?,
        reminderTimeMinutes: Int?
    ) -> Unit,
    onSaveTodo: (
        title: String,
        category: String,
        subjectId: Long?,
        dueDateTimeMillis: Long,
        scheduledDate: String,
        hasExplicitTime: Boolean,
        existingId: Long
    ) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now() }
    val isoFormatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val displayDateFormatter = remember { DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH) }

    val initialDate: LocalDate = remember(editingHabit, editingTodo, today) {
        when {
            editingHabit != null -> runCatching { LocalDate.parse(editingHabit.anchorDate, isoFormatter) }.getOrElse { today }
            editingTodo != null -> {
                editingTodo.scheduledDate?.let { runCatching { LocalDate.parse(it, isoFormatter) }.getOrNull() }
                    ?: Instant.ofEpochMilli(editingTodo.dueDateTimeMillis)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
            }
            else -> today
        }
    }

    val initialTimeMinutes: Int? = remember(editingHabit, editingTodo) {
        when {
            editingHabit != null -> editingHabit.reminderTimeMinutes
            editingTodo != null && editingTodo.hasExplicitTime -> {
                val lt = Instant.ofEpochMilli(editingTodo.dueDateTimeMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalTime()
                lt.hour * 60 + lt.minute
            }
            else -> null
        }
    }

    var title by remember(editingHabit, editingTodo) {
        mutableStateOf(editingHabit?.title ?: editingTodo?.title ?: "")
    }
    var manualCategoryOverride by remember(editingHabit, editingTodo) {
        mutableStateOf(editingHabit != null || editingTodo != null)
    }
    var selectedCategory by remember(editingHabit, editingTodo) {
        mutableStateOf(
            when {
                editingHabit != null -> FocusCategory.fromKey(editingHabit.category)
                editingTodo != null -> FocusCategory.fromKey(editingTodo.category)
                else -> FocusCategory.GENERAL
            }
        )
    }
    var selectedSubjectId by remember(editingHabit, editingTodo) {
        mutableStateOf<Long?>(editingHabit?.subjectId ?: editingTodo?.subjectId)
    }

    var selectedDate by remember(editingHabit, editingTodo) { mutableStateOf(initialDate) }
    var selectedTimeMinutes by remember(editingHabit, editingTodo) { mutableStateOf(initialTimeMinutes) }

    var isRepeatEnabled by remember(editingHabit, editingTodo, defaultRepeatOn) {
        mutableStateOf(
            when {
                editingHabit != null -> true
                editingTodo != null -> false
                else -> defaultRepeatOn
            }
        )
    }
    var isAlternateDay by remember(editingHabit) {
        mutableStateOf(editingHabit?.isAlternateDay ?: false)
    }
    var selectedDays by remember(editingHabit) {
        mutableStateOf(
            if (editingHabit != null) FocusLogic.parseDaysOfWeek(editingHabit.daysOfWeekCsv)
            else setOf(1, 2, 3, 4, 5, 6, 7)
        )
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    // Auto-detect category as user types unless manually overridden
    LaunchedEffect(title, manualCategoryOverride) {
        if (!manualCategoryOverride) {
            selectedCategory = FocusLogic.detectAutoCategory(title)
        }
    }

    val effectiveRepeat = isRepeatEnabled || isAlternateDay
    val isEditingExisting = editingHabit != null || editingTodo != null

    val dayPills = remember {
        listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
    }

    val schedulePreviewText = remember(effectiveRepeat, isAlternateDay, selectedDays, selectedDate, selectedTimeMinutes, today) {
        val dateText = when {
            selectedDate.isEqual(today) -> "Today"
            selectedDate.isEqual(today.plusDays(1)) -> "Tomorrow"
            else -> selectedDate.format(displayDateFormatter)
        }
        val timeSuffix = selectedTimeMinutes?.let { " at ${FocusLogic.formatMinuteOfDay(it)}" } ?: ""

        when {
            isAlternateDay -> "Every 2nd day (1-on / 1-off) from $dateText$timeSuffix"
            effectiveRepeat -> {
                val sorted = selectedDays.sorted()
                when {
                    sorted.isEmpty() -> "Select at least one day to repeat"
                    sorted.size == 7 -> "Daily from $dateText$timeSuffix"
                    sorted == listOf(1, 2, 3, 4, 5) -> "Weekdays (Mon–Fri)$timeSuffix"
                    sorted == listOf(6, 7) -> "Weekends (Sat–Sun)$timeSuffix"
                    else -> {
                        val names = mapOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
                        "Every ${sorted.mapNotNull { names[it] }.joinToString(", ")}$timeSuffix"
                    }
                }
            }
            else -> "One-time To-Do • $dateText$timeSuffix"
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
                .verticalScroll(rememberScrollState())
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
                        text = when {
                            editingHabit != null -> "Edit Habit"
                            editingTodo != null -> "Edit To-Do"
                            effectiveRepeat -> "New Habit"
                            else -> "New To-Do"
                        },
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (effectiveRepeat) "Recurring routine with streak tracking" else "Scheduled task with optional time & subject",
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

            // 1. Title Input
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = {
                    Text(
                        text = "e.g., Thermal numericals, Lab file, Pushups...",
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

            // 2. Always-Visible Date & Optional Time Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left Pill: Date Picker (defaults to Today)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .border(0.6.dp, colors.border, RoundedCornerShape(14.dp))
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            showDatePicker = true
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                        .testTag("focus_unified_date_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = "Select Date",
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (effectiveRepeat) "Start Date" else "Date",
                            color = colors.textMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = selectedDate.format(displayDateFormatter),
                            color = colors.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Right Pill: Optional Time Picker
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .border(
                            width = 0.6.dp,
                            color = if (selectedTimeMinutes != null) colors.primaryAccent.copy(alpha = 0.55f) else colors.border,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            showTimePicker = true
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                        .testTag("focus_unified_time_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = "Optional Time",
                        tint = if (selectedTimeMinutes != null) colors.primaryAccent else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Time",
                            color = colors.textMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = selectedTimeMinutes?.let { FocusLogic.formatMinuteOfDay(it) } ?: "Optional time",
                            color = if (selectedTimeMinutes != null) colors.textPrimary else colors.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selectedTimeMinutes != null) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selectedTimeMinutes != null) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear Time",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    selectedTimeMinutes = null
                                }
                                .testTag("focus_unified_clear_time_btn")
                        )
                    }
                }
            }

            // 3A. Auto-Detected Category Chips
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
                                .background(if (isSelected) colors.primaryAccent else colors.surfaceVariant)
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

            // 3B. Optional Subject Tag Chips (None + Active Semester Subject Codes)
            if (subjects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Subject Tag (Optional)",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        val isNoneSelected = selectedSubjectId == null
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isNoneSelected) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                .border(
                                    width = 0.5.dp,
                                    color = if (isNoneSelected) colors.primaryAccent else colors.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    selectedSubjectId = null
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                                .testTag("focus_subject_chip_none")
                        ) {
                            Text(
                                text = "None",
                                color = if (isNoneSelected) colors.primaryAccent else colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isNoneSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }

                        subjects.forEach { subject ->
                            val isSelected = selectedSubjectId == subject.id
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) colors.primaryAccent else colors.surfaceVariant)
                                    .border(
                                        width = 0.5.dp,
                                        color = if (isSelected) colors.primaryAccent else colors.border,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        selectedSubjectId = if (isSelected) null else subject.id
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                                    .testTag("focus_subject_chip_${subject.code}")
                            ) {
                                Text(
                                    text = subject.code,
                                    color = if (isSelected) colors.onPrimaryAccent else colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // 4. Optional Repeat Section (Clean Progressive Disclosure)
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
                        enabled = !isEditingExisting,
                        onCheckedChange = { checked ->
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            isRepeatEnabled = checked
                            if (!checked) {
                                isAlternateDay = false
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

                // Reveal alarm-style M T W T F S S + Alt bar ONLY when Repeat is ON
                AnimatedVisibility(
                    visible = effectiveRepeat,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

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
                                                selectedDays = if (isoDay in selectedDays) {
                                                    selectedDays - isoDay
                                                } else {
                                                    selectedDays + isoDay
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
                    }
                }
            }

            // Primary Save Action
            Button(
                onClick = {
                    if (!canSave) return@Button
                    val cleanTitle = title.trim()
                    val dateIso = selectedDate.format(isoFormatter)
                    if (effectiveRepeat) {
                        val csv = if (isAlternateDay) {
                            "1,2,3,4,5,6,7"
                        } else {
                            selectedDays.sorted().joinToString(",")
                        }
                        onSaveHabit(
                            cleanTitle,
                            selectedCategory.key,
                            csv,
                            isAlternateDay,
                            dateIso,
                            editingHabit?.id ?: 0L,
                            selectedSubjectId,
                            selectedTimeMinutes
                        )
                    } else {
                        val hasTime = selectedTimeMinutes != null
                        val dueLocalTime = selectedTimeMinutes?.let {
                            LocalTime.of((it / 60).coerceIn(0, 23), (it % 60).coerceIn(0, 59))
                        } ?: LocalTime.of(23, 59)

                        val dueMillis = selectedDate
                            .atTime(dueLocalTime)
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()

                        onSaveTodo(
                            cleanTitle,
                            selectedCategory.key,
                            selectedSubjectId,
                            dueMillis,
                            dateIso,
                            hasTime,
                            editingTodo?.id ?: 0L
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
                        editingHabit != null -> "Update Habit"
                        editingTodo != null -> "Update To-Do"
                        effectiveRepeat -> "Save Habit"
                        else -> "Save To-Do"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    // Material 3 Date Picker Dialog
    if (showDatePicker) {
        val initialMillis = remember(selectedDate) {
            selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Select", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            },
            colors = DatePickerDefaults.colors(containerColor = colors.surface)
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Material 3 Optional Time Picker Dialog
    if (showTimePicker) {
        val defaultMin = selectedTimeMinutes ?: (18 * 60) // 6:00 PM default when opening picker
        val timePickerState = rememberTimePickerState(
            initialHour = (defaultMin / 60).coerceIn(0, 23),
            initialMinute = (defaultMin % 60).coerceIn(0, 59),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Pick Time",
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedTimeMinutes = timePickerState.hour * 60 + timePickerState.minute
                        showTimePicker = false
                    }
                ) {
                    Text("Set Time", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    if (selectedTimeMinutes != null) {
                        TextButton(
                            onClick = {
                                selectedTimeMinutes = null
                                showTimePicker = false
                            }
                        ) {
                            Text("Clear", color = colors.dangerRed)
                        }
                    }
                    TextButton(onClick = { showTimePicker = false }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            }
        )
    }
}
