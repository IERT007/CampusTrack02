package com.example.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.ui.components.triggerHapticFeedback
import com.example.ui.theme.CaliperTheme

@Composable
fun WeeklyTimetableEditorDialog(
    slots: List<TimetableSlotEntity>,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSaveSlot: (TimetableSlotEntity) -> Unit,
    onDeleteSlot: (Long) -> Unit,
    onAddNewSubject: (SubjectEntity) -> Unit
) {
    val context = LocalContext.current
    val colors = CaliperTheme.colors
    var selectedDayOfWeek by remember { mutableIntStateOf(1) }
    var showAddForm by remember { mutableStateOf(false) }
    var showNewSubjectDialog by remember { mutableStateOf(false) }

    var formSubjectId by remember(subjects) { mutableLongStateOf(subjects.firstOrNull()?.id ?: 0L) }
    var formStartTime by remember { mutableStateOf("09:00") }
    var formEndTime by remember { mutableStateOf("10:00") }
    var formRoomNo by remember { mutableStateOf("LT-4") }

    val daysList = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat")

    val currentDaySlots = remember(slots, selectedDayOfWeek) {
        slots.filter { it.dayOfWeek == selectedDayOfWeek }
            .sortedBy { it.startTime }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedBorderColor = colors.primaryAccent,
        unfocusedBorderColor = colors.border,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        focusedLabelColor = colors.primaryAccent,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.primaryAccent
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f)
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.EditCalendar,
                                contentDescription = null,
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Weekly Timetable Manager",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Configure recurring slots for Mon–Sat",
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Day of Week Selector Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    daysList.forEach { (dayInt, label) ->
                        val isSelected = (selectedDayOfWeek == dayInt)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 50.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.primaryAccent else Color.Transparent)
                                .clickable {
                                    triggerHapticFeedback(context, false)
                                    selectedDayOfWeek = dayInt
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label.uppercase(),
                                color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${daysList.find { it.first == selectedDayOfWeek }?.second} Schedule (${currentDaySlots.size} slots)",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )

                    Button(
                        onClick = {
                            if (subjects.isEmpty()) {
                                showNewSubjectDialog = true
                            } else {
                                if (formSubjectId == 0L) {
                                    formSubjectId = subjects.first().id
                                }
                                showAddForm = !showAddForm
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showAddForm) colors.dangerRed.copy(alpha = 0.14f) else colors.primaryAccent,
                            contentColor = if (showAddForm) colors.dangerRed else colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("toggle_add_slot_form_btn")
                    ) {
                        Icon(
                            imageVector = if (showAddForm) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (showAddForm) "Cancel" else "Add Slot",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showAddForm) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(0.5.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Add New Timetable Slot",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )

                                    Text("Select Subject", fontSize = 11.sp, color = colors.textSecondary)

                                    if (subjects.isEmpty()) {
                                        Button(
                                            onClick = { showNewSubjectDialog = true },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.safeGreen,
                                                contentColor = colors.onPrimaryAccent
                                            ),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("+ Create Subject First", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            subjects.forEach { sub ->
                                                val isChosen = (formSubjectId == sub.id)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (isChosen) colors.primaryAccent.copy(alpha = 0.14f)
                                                            else colors.surface
                                                        )
                                                        .border(
                                                            width = if (isChosen) 1.dp else 0.5.dp,
                                                            color = if (isChosen) colors.primaryAccent else colors.border,
                                                            shape = RoundedCornerShape(10.dp)
                                                        )
                                                        .clickable { formSubjectId = sub.id }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(
                                                        selected = isChosen,
                                                        onClick = { formSubjectId = sub.id },
                                                        colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text(sub.name, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                        Text("${sub.code} • ${sub.facultyName}", color = colors.textSecondary, fontSize = 10.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Text("Start & End Time (24h HH:mm)", fontSize = 11.sp, color = colors.textSecondary)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = formStartTime,
                                            onValueChange = { formStartTime = it },
                                            label = { Text("Start Time", fontSize = 11.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = textFieldColors,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("slot_start_time_input")
                                        )

                                        OutlinedTextField(
                                            value = formEndTime,
                                            onValueChange = { formEndTime = it },
                                            label = { Text("End Time", fontSize = 11.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = textFieldColors,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("slot_end_time_input")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            "09:00" to "10:00",
                                            "10:00" to "11:00",
                                            "11:15" to "12:15",
                                            "12:15" to "13:15",
                                            "14:00" to "16:00"
                                        ).forEach { (st, et) ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.surface)
                                                    .border(0.5.dp, colors.border, RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        formStartTime = st
                                                        formEndTime = et
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text("$st-$et", color = colors.primaryAccent, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = formRoomNo,
                                        onValueChange = { formRoomNo = it },
                                        label = { Text("Room No / Venue (e.g. LT-4, CAD Lab)", fontSize = 11.sp) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = textFieldColors,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("slot_room_no_input")
                                    )

                                    Button(
                                        onClick = {
                                            if (formSubjectId > 0 && formStartTime.isNotBlank() && formEndTime.isNotBlank()) {
                                                val newSlot = TimetableSlotEntity(
                                                    dayOfWeek = selectedDayOfWeek,
                                                    startTime = formStartTime.trim(),
                                                    endTime = formEndTime.trim(),
                                                    roomNo = formRoomNo.trim().ifEmpty { "Room 101" },
                                                    subjectId = formSubjectId
                                                )
                                                onSaveSlot(newSlot)
                                                showAddForm = false
                                                triggerHapticFeedback(context, false)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.primaryAccent,
                                            contentColor = colors.onPrimaryAccent
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("save_new_slot_btn")
                                    ) {
                                        Text("Save Recurring Slot", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (currentDaySlots.isEmpty() && !showAddForm) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(0.5.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EventBusy,
                                        contentDescription = null,
                                        tint = colors.primaryAccent,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "No Slots on ${daysList.find { it.first == selectedDayOfWeek }?.second}",
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Tap 'Add Slot' to configure a lecture or lab period for this day.",
                                        color = colors.textSecondary,
                                        fontSize = 11.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    items(currentDaySlots, key = { it.id }) { slot ->
                        val sub = subjects.find { it.id == slot.subjectId }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surfaceVariant,
                            border = BorderStroke(0.5.dp, colors.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${slot.startTime} - ${slot.endTime}",
                                            color = colors.primaryAccent,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.surface)
                                                .border(0.5.dp, colors.border, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(slot.roomNo, color = colors.textSecondary, fontSize = 10.sp)
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = sub?.name ?: "Subject #${slot.subjectId}",
                                        color = colors.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${sub?.code ?: ""} • ${sub?.facultyName ?: ""}",
                                        color = colors.textSecondary,
                                        fontSize = 11.sp
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        triggerHapticFeedback(context, true)
                                        onDeleteSlot(slot.id)
                                    },
                                    modifier = Modifier.testTag("delete_slot_${slot.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Slot",
                                        tint = colors.dangerRed
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceVariant,
                        contentColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showNewSubjectDialog) {
        AddEditSubjectDialog(
            onDismiss = { showNewSubjectDialog = false },
            onSave = { newSub ->
                onAddNewSubject(newSub)
                showNewSubjectDialog = false
            }
        )
    }
}
