package com.example.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.AssessmentEntity
import com.example.data.local.entity.MedicalLeaveEntity
import com.example.data.local.entity.SubjectEntity
import com.example.ui.SubjectAttendanceStats
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
private fun dialogTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = CaliperTheme.colors.textPrimary,
    unfocusedTextColor = CaliperTheme.colors.textPrimary,
    focusedBorderColor = CaliperTheme.colors.primaryAccent,
    unfocusedBorderColor = CaliperTheme.colors.border,
    focusedContainerColor = CaliperTheme.colors.surfaceVariant,
    unfocusedContainerColor = CaliperTheme.colors.surfaceVariant,
    focusedLabelColor = CaliperTheme.colors.primaryAccent,
    unfocusedLabelColor = CaliperTheme.colors.textSecondary,
    cursorColor = CaliperTheme.colors.primaryAccent
)

@Composable
fun ExtraClassDialog(
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onConfirm: (subjectId: Long, status: String, isProxy: Boolean, notes: String) -> Unit
) {
    val colors = CaliperTheme.colors
    var selectedSubjectId by remember { mutableLongStateOf(subjects.firstOrNull()?.id ?: 1L) }
    var selectedStatus by remember { mutableStateOf("attended") }
    var isProxy by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Log Extra / Ad-Hoc Class",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Select Subject", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(modifier = Modifier.height(6.dp))

                subjects.forEach { sub ->
                    val isSelected = (sub.id == selectedSubjectId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) colors.primaryAccent.copy(alpha = 0.14f)
                                else colors.surfaceVariant
                            )
                            .border(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) colors.primaryAccent else colors.border,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedSubjectId = sub.id }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { selectedSubjectId = sub.id },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(sub.name, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("${sub.code} • ${sub.facultyName}", color = colors.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Attendance Status", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("attended" to "Attended", "bunked" to "Bunked").forEach { (st, label) ->
                        val isChosen = (selectedStatus == st)
                        val activeColor = if (st == "attended") colors.safeGreen else colors.dangerRed
                        Button(
                            onClick = { selectedStatus = st },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isChosen) activeColor else colors.surfaceVariant,
                                contentColor = if (isChosen) colors.onPrimaryAccent else colors.textPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (selectedStatus == "attended") {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primaryAccent.copy(alpha = 0.10f))
                            .border(0.5.dp, colors.primaryAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(8.dp)
                    ) {
                        Checkbox(
                            checked = isProxy,
                            onCheckedChange = { isProxy = it },
                            colors = CheckboxDefaults.colors(checkedColor = colors.primaryAccent)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text("Marked by Proxy", color = colors.primaryAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Maintains roll sync while tracking physical presence", color = colors.textSecondary, fontSize = 10.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (e.g. Compensatory Lecture)", fontSize = 12.sp) },
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        onConfirm(selectedSubjectId, selectedStatus, isProxy, notes)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_extra_class")
                ) {
                    Text("Add Ad-Hoc Class", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ReconciliationDialog(
    stats: SubjectAttendanceStats,
    onDismiss: () -> Unit,
    onConfirm: (officialAttended: Int, officialTotal: Int) -> Unit
) {
    val colors = CaliperTheme.colors
    var officialAttendedText by remember { mutableStateOf(stats.attended.toString()) }
    var officialTotalText by remember { mutableStateOf(stats.totalConducted.toString()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 480.dp)
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = "Sync with Professor's Register",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${stats.subject.name} (${stats.subject.code})",
                    fontSize = 12.sp,
                    color = colors.primaryAccent,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Enter official roll totals announced by faculty. Caliper applies the exact offset without modifying daily logs.",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = officialAttendedText,
                    onValueChange = { officialAttendedText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Teacher's Roll: Present Count") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = officialTotalText,
                    onValueChange = { officialTotalText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Teacher's Roll: Total Conducted") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(0.5.dp, colors.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = {
                            val att = officialAttendedText.toIntOrNull() ?: stats.attended
                            val tot = officialTotalText.toIntOrNull() ?: stats.totalConducted
                            onConfirm(att, tot)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reconcile_confirm_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.safeGreen,
                            contentColor = colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Reconcile", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun AddEditSubjectDialog(
    initialSubject: SubjectEntity? = null,
    onDismiss: () -> Unit,
    onSave: (SubjectEntity) -> Unit
) {
    val colors = CaliperTheme.colors
    var name by remember { mutableStateOf(initialSubject?.name ?: "") }
    var code by remember { mutableStateOf(initialSubject?.code ?: "") }
    var facultyName by remember { mutableStateOf(initialSubject?.facultyName ?: "") }
    var type by remember { mutableStateOf(initialSubject?.type ?: "theory") }
    var strictness by remember { mutableStateOf(initialSubject?.strictness ?: "moderate") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initialSubject == null) "Add Engineering Subject" else "Edit Subject",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name (e.g. Thermodynamics)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Code (e.g. ME-301)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = facultyName,
                    onValueChange = { facultyName = it },
                    label = { Text("Faculty In-Charge") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))
                Text("Subject Type", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("theory" to "Theory", "lab" to "Lab", "workshop" to "Workshop").forEach { (tp, lbl) ->
                        val isChosen = (type == tp)
                        Button(
                            onClick = { type = tp },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isChosen) colors.primaryAccent else colors.surfaceVariant,
                                contentColor = if (isChosen) colors.onPrimaryAccent else colors.textPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Faculty Strictness", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("strict" to "Strict", "moderate" to "Moderate", "chill" to "Chill").forEach { (st, lbl) ->
                        val isChosen = (strictness == st)
                        val activeColor = when (st) {
                            "strict" -> colors.dangerRed
                            "moderate" -> colors.warnAmber
                            else -> colors.safeGreen
                        }
                        Button(
                            onClick = { strictness = st },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isChosen) activeColor else colors.surfaceVariant,
                                contentColor = if (isChosen) colors.onPrimaryAccent else colors.textPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            val entity = initialSubject?.copy(
                                name = name.trim(),
                                code = code.trim(),
                                facultyName = facultyName.trim(),
                                type = type,
                                strictness = strictness
                            ) ?: SubjectEntity(
                                name = name.trim(),
                                code = code.trim(),
                                facultyName = facultyName.trim(),
                                type = type,
                                strictness = strictness,
                                colorHex = "#00E5FF"
                            )
                            onSave(entity)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_subject_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save Subject", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AddAssessmentDialog(
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (AssessmentEntity) -> Unit
) {
    val colors = CaliperTheme.colors
    var selectedSubjectId by remember { mutableLongStateOf(subjects.firstOrNull()?.id ?: 1L) }
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("sessional_1") }
    var maxMarks by remember { mutableStateOf("30") }
    var obtainedMarks by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("in_progress") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Add Academic Assessment", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (e.g. Sessional 2 or Sheet 5)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text("Category", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(modifier = Modifier.height(6.dp))

                val types = listOf(
                    "sessional_1" to "Sessional 1",
                    "sessional_2" to "Sessional 2",
                    "sessional_3" to "Sessional 3",
                    "ct" to "Class Test",
                    "drawing_sheet" to "Drawing Sheet",
                    "workshop_job" to "Workshop Job"
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    types.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { (tp, lbl) ->
                                val isChosen = (type == tp)
                                Button(
                                    onClick = { type = tp },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isChosen) colors.primaryAccent else colors.surfaceVariant,
                                        contentColor = if (isChosen) colors.onPrimaryAccent else colors.textPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(lbl, fontSize = 11.sp, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = maxMarks,
                        onValueChange = { maxMarks = it },
                        label = { Text("Max Marks") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = dialogTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = obtainedMarks,
                        onValueChange = { obtainedMarks = it },
                        label = { Text("Scored (Opt)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = dialogTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        val maxM = maxMarks.toDoubleOrNull() ?: 30.0
                        val obtM = obtainedMarks.toDoubleOrNull()
                        val stat = if (obtM != null) "appeared" else status
                        val entity = AssessmentEntity(
                            subjectId = selectedSubjectId,
                            title = if (title.isNotBlank()) title.trim() else "Assessment",
                            type = type,
                            maxMarks = maxM,
                            obtainedMarks = obtM,
                            status = stat,
                            dueDate = LocalDate.now().plusDays(7).format(DateTimeFormatter.ISO_LOCAL_DATE)
                        )
                        onSave(entity)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_assessment_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save Assessment", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AddMedicalLeaveDialog(
    onDismiss: () -> Unit,
    onSave: (MedicalLeaveEntity) -> Unit
) {
    val colors = CaliperTheme.colors
    var reason by remember { mutableStateOf("") }
    var doctorName by remember { mutableStateOf("") }
    var refNo by remember { mutableStateOf("") }
    var daysCount by remember { mutableStateOf("3") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Log Medical / HOD Leave Slip", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Diagnosis / Reason (e.g. Viral Fever)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = doctorName,
                    onValueChange = { doctorName = it },
                    label = { Text("Doctor / Hospital (e.g. Beli Hospital)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = refNo,
                    onValueChange = { refNo = it },
                    label = { Text("Application / Slip No. (e.g. IERT/MED/092)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = dialogTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        val today = LocalDate.now()
                        val dtf = DateTimeFormatter.ISO_LOCAL_DATE
                        val days = daysCount.toIntOrNull() ?: 3
                        val entity = MedicalLeaveEntity(
                            startDate = today.minusDays(days.toLong()).format(dtf),
                            endDate = today.format(dtf),
                            reason = if (reason.isNotBlank()) reason.trim() else "Medical Leave",
                            doctorName = if (doctorName.isNotBlank()) doctorName.trim() else "Authorized Medical Practitioner",
                            submittedTo = "HOD Mechanical Engineering, IERT",
                            status = "submitted",
                            refNo = if (refNo.isNotBlank()) refNo.trim() else "IERT/MED/${System.currentTimeMillis() % 1000}"
                        )
                        onSave(entity)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_medical_leave_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.safeGreen,
                        contentColor = colors.onPrimaryAccent
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Submit Application to Vault", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
