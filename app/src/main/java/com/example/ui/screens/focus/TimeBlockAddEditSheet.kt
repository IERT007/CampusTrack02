package com.example.ui.screens.focus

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
import com.example.data.local.entity.TimeBlockEntity
import com.example.domain.FocusLogic
import com.example.domain.TimeLogBucket
import com.example.ui.theme.CaliperTheme
import java.time.LocalTime

/**
 * Fast Add / Edit Time Block Sheet (v2.2.1).
 * - Bucket selector (Self-Study, Skills, Room, Timepass)
 * - Activity Title input + bucket-aware quick suggestion chips
 * - Start Time & End Time pickers + Quick Duration Pills (+30m, +1h, +1.5h, +2h)
 * - Validates endMinute > startMinute and <= 1440 (24:00)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeBlockAddEditSheet(
    dateLabel: String,
    editingBlock: TimeBlockEntity? = null,
    prefillStartMinute: Int? = null,
    prefillEndMinute: Int? = null,
    onDismiss: () -> Unit,
    onSave: (startMinute: Int, endMinute: Int, title: String, bucket: String, existingId: Long) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val defaultStart = remember(editingBlock, prefillStartMinute) {
        when {
            editingBlock != null -> editingBlock.startMinute
            prefillStartMinute != null -> prefillStartMinute.coerceIn(0, 1410)
            else -> {
                val now = LocalTime.now()
                val roundedHourStart = ((now.hour * 60 + now.minute) / 30) * 30 - 60
                roundedHourStart.coerceIn(7 * 60, 22 * 60)
            }
        }
    }
    val defaultEnd = remember(editingBlock, prefillEndMinute, defaultStart) {
        when {
            editingBlock != null -> editingBlock.endMinute
            prefillEndMinute != null && prefillEndMinute > defaultStart -> prefillEndMinute.coerceAtMost(1440)
            else -> (defaultStart + 60).coerceAtMost(1440)
        }
    }

    var selectedBucket by remember(editingBlock) {
        mutableStateOf(
            TimeLogBucket.entries.find { it.key == editingBlock?.bucket } ?: TimeLogBucket.SELF_STUDY
        )
    }
    var title by remember(editingBlock) { mutableStateOf(editingBlock?.title ?: "") }
    var startMinute by remember(defaultStart) { mutableIntStateOf(defaultStart) }
    var endMinute by remember(defaultEnd) { mutableIntStateOf(defaultEnd) }

    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    val bucketAccent = when (selectedBucket) {
        TimeLogBucket.SELF_STUDY -> colors.safeGreen
        TimeLogBucket.SKILLS -> colors.warnAmber
        TimeLogBucket.ROOM -> colors.offSlate
        TimeLogBucket.TIMEPASS -> colors.dangerRed
    }

    val durationMinutes = endMinute - startMinute
    val isValidRange = startMinute in 0..1439 && endMinute in 1..1440 && endMinute > startMinute
    val suggestions = remember(selectedBucket) { FocusLogic.quickSuggestionsForBucket(selectedBucket) }
    val quickDurations = remember {
        listOf(
            "+30m" to 30,
            "+1h" to 60,
            "+1.5h" to 90,
            "+2h" to 120
        )
    }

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
                        text = if (editingBlock != null) "Edit Time Block" else "Log Time Block",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = dateLabel,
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

            // 1. Bucket Selector (4 Clean Pills)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Category Bucket",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TimeLogBucket.entries.forEach { bucket ->
                        val isSelected = selectedBucket == bucket
                        val pillAccent = when (bucket) {
                            TimeLogBucket.SELF_STUDY -> colors.safeGreen
                            TimeLogBucket.SKILLS -> colors.warnAmber
                            TimeLogBucket.ROOM -> colors.offSlate
                            TimeLogBucket.TIMEPASS -> colors.dangerRed
                        }
                        val shortLabel = when (bucket) {
                            TimeLogBucket.SELF_STUDY -> "Self-Study"
                            TimeLogBucket.SKILLS -> "Skills"
                            TimeLogBucket.ROOM -> "Room"
                            TimeLogBucket.TIMEPASS -> "Timepass"
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) pillAccent.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
                                    else colors.surfaceVariant
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) pillAccent else colors.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    selectedBucket = bucket
                                }
                                .padding(vertical = 9.dp)
                                .testTag("timeblock_bucket_${bucket.key}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortLabel,
                                color = if (isSelected) pillAccent else colors.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 2. Activity Title + Quick Suggestions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = {
                        Text(
                            text = "What did you work on?",
                            color = colors.textMuted,
                            fontSize = 13.5.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = bucketAccent,
                        unfocusedBorderColor = colors.border,
                        focusedContainerColor = colors.surfaceVariant,
                        unfocusedContainerColor = colors.surfaceVariant,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeblock_title_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { chipText ->
                        val isMatch = title.equals(chipText, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isMatch) bucketAccent.copy(alpha = 0.16f)
                                    else colors.surfaceVariant
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = if (isMatch) bucketAccent else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    title = chipText
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = chipText,
                                color = if (isMatch) bucketAccent else colors.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 3. Start & End Time Pickers + Quick Duration Pills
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimeBlockPickerPill(
                        label = "Start",
                        value = FocusLogic.formatMinuteOfDay(startMinute),
                        accent = bucketAccent,
                        testTag = "timeblock_start_picker",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            pickingStart = true
                        },
                        modifier = Modifier.weight(1f)
                    )

                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )

                    TimeBlockPickerPill(
                        label = "End",
                        value = FocusLogic.formatMinuteOfDay(endMinute),
                        accent = if (isValidRange) bucketAccent else colors.dangerRed,
                        testTag = "timeblock_end_picker",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            pickingEnd = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quick Duration Pills (+30m, +1h, +1.5h, +2h)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickDurations.forEach { (label, mins) ->
                        val targetEnd = startMinute + mins
                        val fitsDay = targetEnd <= 1440
                        val isActive = isValidRange && durationMinutes == mins
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        !fitsDay -> colors.surface.copy(alpha = 0.5f)
                                        isActive -> bucketAccent.copy(alpha = 0.2f)
                                        else -> colors.surface
                                    }
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = if (isActive) bucketAccent else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = fitsDay) {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    endMinute = targetEnd
                                }
                                .padding(vertical = 8.dp)
                                .testTag("timeblock_dur_$mins"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = when {
                                    !fitsDay -> colors.textMuted
                                    isActive -> bucketAccent
                                    else -> colors.textPrimary
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Duration summary or validation hint
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isValidRange) {
                            "Duration: ${FocusLogic.formatMinutesCompact(durationMinutes)}"
                        } else {
                            "End time must be after start time (max 24:00)"
                        },
                        color = if (isValidRange) colors.textSecondary else colors.dangerRed,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 4. Save / Delete Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editingBlock != null && onDelete != null) {
                    OutlinedButton(
                        onClick = {
                            onDelete(editingBlock.id)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.dangerRed.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.dangerRed),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("timeblock_delete_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                    }
                }

                Button(
                    onClick = {
                        if (!isValidRange) return@Button
                        val finalTitle = title.trim().ifBlank { selectedBucket.label }
                        onSave(
                            startMinute,
                            endMinute,
                            finalTitle,
                            selectedBucket.key,
                            editingBlock?.id ?: 0L
                        )
                        onDismiss()
                    },
                    enabled = isValidRange,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = bucketAccent,
                        contentColor = if (colors.isDark && selectedBucket != TimeLogBucket.TIMEPASS && selectedBucket != TimeLogBucket.ROOM) Color.Black else Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("timeblock_save_btn")
                ) {
                    Text(
                        text = if (editingBlock != null) "Update Block" else "Save Time Block",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (pickingStart) {
        val state = rememberTimePickerState(
            initialHour = (startMinute / 60).coerceIn(0, 23),
            initialMinute = (startMinute % 60).coerceIn(0, 59),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { pickingStart = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Start Time", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newStart = (state.hour * 60 + state.minute).coerceIn(0, 1439)
                        val prevDuration = (endMinute - startMinute).coerceIn(30, 180)
                        startMinute = newStart
                        if (endMinute <= newStart) {
                            endMinute = (newStart + prevDuration).coerceAtMost(1440)
                        }
                        pickingStart = false
                    }
                ) {
                    Text("Set", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (pickingEnd) {
        val safeEnd = if (endMinute >= 1440) 23 * 60 + 59 else endMinute
        val state = rememberTimePickerState(
            initialHour = (safeEnd / 60).coerceIn(0, 23),
            initialMinute = (safeEnd % 60).coerceIn(0, 59),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { pickingEnd = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("End Time", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = state.hour * 60 + state.minute
                        // Treat 00:00 as 24:00 (1440) if startMinute > 0
                        endMinute = if (picked == 0 && startMinute > 0) 1440 else picked
                        pickingEnd = false
                    }
                ) {
                    Text("Set", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingEnd = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun TimeBlockPickerPill(
    label: String,
    value: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(0.6.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            color = colors.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
