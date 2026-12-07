package com.example.ui.screens.subjects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHardwareEngine
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.ui.MainViewModel
import com.example.ui.SubjectAttendanceStats
import com.example.ui.components.GlassCard
import com.example.ui.components.SlimVernierPrecisionBar
import com.example.ui.dialogs.AddEditSubjectDialog
import com.example.ui.dialogs.EditSlotDialog
import com.example.ui.theme.CaliperTheme

/**
 * SafeZoneScreen — CALIPER v2.1 ColorOS Minimal 2-Column Bento Grid
 * 1. Clean Overall Telemetry Card with Slots & Simulator actions, Vernier 75% bar, and 3-column metrics.
 * 2. Filter chips & + Subject button.
 * 3. 2-Column Bento Grid of borderless tonal tiles (Code+Name, %, Ratio, +N Safe / -N Risk pill).
 * 4. Tapping any tile opens SubjectDetailBottomSheet with Faculty, strictness, breakdown, Edit & Delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafeZoneScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val statsList by viewModel.subjectStats.collectAsState()
    val summary by viewModel.globalSummary.collectAsState()
    val allSlots by viewModel.slots.collectAsState()
    val subjects by viewModel.subjects.collectAsState()

    var filterMode by remember { mutableStateOf("all") }
    var selectedDetailStat by remember { mutableStateOf<SubjectAttendanceStats?>(null) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var subjectToDelete by remember { mutableStateOf<SubjectEntity?>(null) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }

    // On-Demand Modal Bottom Sheets
    var showSlotEditorBottomSheet by remember { mutableStateOf(false) }
    var showBunkSimulatorSheet by remember { mutableStateOf(false) }
    var selectedWeekDay by remember { mutableIntStateOf(1) }
    var editingSlotItem by remember { mutableStateOf<TimetableSlotEntity?>(null) }
    var showCreateSlotDialog by remember { mutableStateOf(false) }

    val totalSafeBunks = remember(statsList) { statsList.sumOf { it.bunksAvailable } }
    val totalSavedClasses = summary.totalFacultyCancelled + summary.totalCollegeOff
    val isOverallSafe = summary.overallPercentage >= 75.0
    val statusColor = if (isOverallSafe) colors.safeGreen else colors.dangerRed

    val filteredStats = remember(statsList, filterMode) {
        when (filterMode) {
            "risk" -> statsList.filter { it.percentage < 75.0 }
            "theory" -> statsList.filter { it.subject.type.equals("theory", ignoreCase = true) }
            "practical" -> statsList.filter { !it.subject.type.equals("theory", ignoreCase = true) }
            else -> statsList
        }
    }

    val bentoRows = remember(filteredStats) { filteredStats.chunked(2) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ==========================================
        // SECTION 1: OVERALL TELEMETRY HERO CARD
        // ==========================================
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overall_telemetry_header_card"),
                innerPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = String.format("%.1f%%", summary.overallPercentage),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            color = statusColor
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.14f))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (isOverallSafe) "Safe" else "At Risk",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Clean Tonal [Slots] Pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceVariant)
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    showSlotEditorBottomSheet = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("open_slots_sheet_btn"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = "Slots",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Slots",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }

                        // Clean Tonal [Simulator] Pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    showBunkSimulatorSheet = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("open_bunk_simulator_btn"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Simulator",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Simulator",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryAccent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                SlimVernierPrecisionBar(
                    percentage = summary.overallPercentage.toFloat(),
                    showHeader = false,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0%", fontSize = 9.5.sp, color = colors.textMuted)
                    Text("75% Cutoff", fontSize = 9.5.sp, color = colors.textSecondary, fontWeight = FontWeight.Medium)
                    Text("100%", fontSize = 9.5.sp, color = colors.textMuted)
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom 3-Column Metrics inside subtle tonal tray
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Attended", fontSize = 10.sp, color = colors.textSecondary)
                        Text(
                            text = "${summary.totalAttended} / ${summary.totalConducted}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Safe Margin", fontSize = 10.sp, color = colors.textSecondary)
                        Text(
                            text = if (totalSafeBunks > 0) "+$totalSafeBunks Bunks" else "0 Margin",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (totalSafeBunks > 0) colors.safeGreen else colors.dangerRed
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text("Saved", fontSize = 10.sp, color = colors.textSecondary)
                        Text(
                            text = "$totalSavedClasses Classes",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }

        // ==========================================
        // SECTION 2: FILTER CHIPS & + ADD SUBJECT
        // ==========================================
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    val filters = listOf(
                        "all" to "All (${statsList.size})",
                        "risk" to "Risk (${summary.atRiskSubjectCount + summary.criticalSubjectCount})",
                        "theory" to "Theory",
                        "practical" to "Labs"
                    )

                    filters.forEach { (key, label) ->
                        val isSelected = (filterMode == key)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) colors.primaryAccent else colors.surface
                                )
                                .border(
                                    0.5.dp,
                                    if (isSelected) Color.Transparent else colors.border,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    filterMode = key
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        showAddSubjectDialog = true
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                        .testTag("add_subject_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add Subject",
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // ==========================================
        // SECTION 3: 2-COLUMN BENTO SUBJECT GRID
        // ==========================================
        if (bentoRows.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), innerPadding = 24.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = if (statsList.isEmpty()) "No Subjects Added" else "No Matching Subjects",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (statsList.isEmpty()) "Tap + to register your semester courses." else "Try another filter above.",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            items(bentoRows, key = { row -> row.joinToString("_") { it.subject.id.toString() } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SubjectBentoTile(
                        stat = pair[0],
                        modifier = Modifier.weight(1f),
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            selectedDetailStat = pair[0]
                        }
                    )
                    if (pair.size > 1) {
                        SubjectBentoTile(
                            stat = pair[1],
                            modifier = Modifier.weight(1f),
                            onClick = {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                selectedDetailStat = pair[1]
                            }
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    // =========================================================================
    // SUBJECT DETAIL MODAL BOTTOM SHEET (Opens on tapping any Bento tile)
    // =========================================================================
    selectedDetailStat?.let { detailStat ->
        val liveStat = statsList.find { it.subject.id == detailStat.subject.id } ?: detailStat
        SubjectDetailBottomSheet(
            stat = liveStat,
            onDismiss = { selectedDetailStat = null },
            onEdit = {
                selectedDetailStat = null
                editingSubject = liveStat.subject
            },
            onDelete = {
                selectedDetailStat = null
                subjectToDelete = liveStat.subject
            }
        )
    }

    // =========================================================================
    // ON-DEMAND BUNK SIMULATOR MODAL BOTTOM SHEET
    // =========================================================================
    if (showBunkSimulatorSheet) {
        var simulatorMode by remember { mutableStateOf("overall") }
        var selectedSubjectId by remember(statsList) {
            mutableLongStateOf(statsList.firstOrNull()?.subject?.id ?: -1L)
        }
        var simulatedBunkCount by remember { mutableFloatStateOf(0f) }

        val activeStat = statsList.find { it.subject.id == selectedSubjectId } ?: statsList.firstOrNull()
        val baseAttended = if (simulatorMode == "overall") summary.totalAttended else (activeStat?.attended ?: 0)
        val baseConducted = if (simulatorMode == "overall") summary.totalConducted else (activeStat?.totalConducted ?: 0)
        val basePct = if (simulatorMode == "overall") summary.overallPercentage else (activeStat?.percentage ?: 100.0)

        val bunksInt = simulatedBunkCount.toInt()
        val projectedConducted = baseConducted + bunksInt
        val projectedPct = if (projectedConducted > 0) {
            (baseAttended.toDouble() / projectedConducted.toDouble()) * 100.0
        } else 100.0
        val projectedSafe = projectedPct >= 75.0
        val simAccent = if (projectedSafe) colors.safeGreen else colors.dangerRed

        ModalBottomSheet(
            onDismissRequest = { showBunkSimulatorSheet = false },
            containerColor = colors.surface,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("bunk_simulator_sheet")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Bunk Simulator",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Project post-bunk attendance impact",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    IconButton(onClick = { showBunkSimulatorSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .padding(3.dp)
                ) {
                    listOf("overall" to "Overall", "subject" to "Subject-Wise").forEach { (modeKey, modeLabel) ->
                        val isActive = (simulatorMode == modeKey)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (isActive) colors.primaryAccent else Color.Transparent)
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    simulatorMode = modeKey
                                    simulatedBunkCount = 0f
                                }
                                .padding(vertical = 8.dp)
                                .testTag("sim_mode_$modeKey"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = modeLabel,
                                color = if (isActive) colors.onPrimaryAccent else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (simulatorMode == "subject" && statsList.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        statsList.forEach { stat ->
                            val isChosen = (stat.subject.id == activeStat?.subject?.id)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isChosen) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        selectedSubjectId = stat.subject.id
                                        simulatedBunkCount = 0f
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Column {
                                    Text(
                                        text = stat.subject.code,
                                        color = if (isChosen) colors.primaryAccent else colors.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${String.format("%.1f", stat.percentage)}%",
                                        color = if (stat.percentage >= 75.0) colors.safeGreen else colors.dangerRed,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceVariant)
                        .padding(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (simulatorMode == "overall") "Projected Aggregate" else (activeStat?.subject?.name ?: "Subject"),
                                color = colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.primaryAccent.copy(alpha = 0.16f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "+$bunksInt Bunk${if (bunksInt == 1) "" else "s"}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryAccent
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = String.format("%.1f%%", projectedPct),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Black,
                                    color = simAccent
                                )
                                if (bunksInt > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = String.format("(%.1f%%)", projectedPct - basePct),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.dangerRed,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (projectedSafe) "Eligible (≥75%)" else "At Risk (<75%)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = simAccent
                                )
                                Text(
                                    text = "$baseAttended / $projectedConducted conducted",
                                    fontSize = 10.5.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        SlimVernierPrecisionBar(
                            percentage = projectedPct.toFloat(),
                            showHeader = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Slider(
                    value = simulatedBunkCount,
                    onValueChange = { newVal ->
                        if (newVal.toInt() != bunksInt) {
                            CaliperHapticManager.tick(context)
                        }
                        simulatedBunkCount = newVal
                    },
                    valueRange = 0f..15f,
                    steps = 14,
                    colors = SliderDefaults.colors(
                        thumbColor = simAccent,
                        activeTrackColor = simAccent,
                        inactiveTrackColor = colors.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0 Bunks", fontSize = 10.5.sp, color = colors.textSecondary)
                    Text("+7 Lectures", fontSize = 10.5.sp, color = colors.textSecondary)
                    Text("+15 Max", fontSize = 10.5.sp, color = colors.textSecondary)
                }
            }
        }
    }

    // =========================================================================
    // WEEKDAY SLOT EDITOR BOTTOM SHEET
    // =========================================================================
    if (showSlotEditorBottomSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSlotEditorBottomSheet = false },
            containerColor = colors.surface,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .heightIn(min = 360.dp, max = 560.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Weekly Timetable",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Manage recurring weekday slots",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }

                    Button(
                        onClick = { showCreateSlotDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Slot", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val days = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    days.forEach { (dayNum, dayLabel) ->
                        val isChosen = (selectedWeekDay == dayNum)
                        val slotCount = allSlots.count { it.dayOfWeek == dayNum }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isChosen) colors.primaryAccent else colors.surfaceVariant)
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    selectedWeekDay = dayNum
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = dayLabel,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isChosen) colors.onPrimaryAccent else colors.textPrimary
                                )
                                Text(
                                    text = "$slotCount",
                                    fontSize = 9.5.sp,
                                    color = if (isChosen) colors.onPrimaryAccent.copy(alpha = 0.8f) else colors.textSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val daySlots = allSlots.filter { it.dayOfWeek == selectedWeekDay }.sortedBy { it.startTime }

                if (daySlots.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = colors.offSlate, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No slots scheduled", color = colors.textSecondary, fontSize = 13.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(daySlots, key = { it.id }) { slot ->
                            val sub = subjects.find { it.id == slot.subjectId }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${slot.startTime} – ${slot.endTime} • ${slot.roomNo}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryAccent
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sub?.name ?: "Unknown Subject",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    if (!slot.effectiveFromDate.isNullOrBlank() || !slot.effectiveUntilDate.isNullOrBlank()) {
                                        Text(
                                            text = buildString {
                                                if (!slot.effectiveFromDate.isNullOrBlank()) append("From ${slot.effectiveFromDate}")
                                                if (!slot.effectiveUntilDate.isNullOrBlank()) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append("Until ${slot.effectiveUntilDate}")
                                                }
                                            },
                                            fontSize = 10.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { editingSlotItem = slot },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Slot", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            CaliperHardwareEngine.playSound(CaliperHardwareEngine.THUD)
                                            CaliperHardwareEngine.pulseHaptic(context, true)
                                            viewModel.deleteSlot(slot.id)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Slot", tint = colors.dangerRed, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSubjectDialog) {
        AddEditSubjectDialog(
            initialSubject = null,
            onDismiss = { showAddSubjectDialog = false },
            onSave = { newSub ->
                viewModel.saveSubject(newSub)
                showAddSubjectDialog = false
            }
        )
    }

    if (editingSubject != null) {
        AddEditSubjectDialog(
            initialSubject = editingSubject,
            onDismiss = { editingSubject = null },
            onSave = { updatedSub ->
                viewModel.saveSubject(updatedSub)
                editingSubject = null
            }
        )
    }

    if (subjectToDelete != null) {
        val sub = subjectToDelete!!
        AlertDialog(
            onDismissRequest = { subjectToDelete = null },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Delete ${sub.code}?",
                    fontWeight = FontWeight.Bold,
                    color = colors.dangerRed
                )
            },
            text = {
                Text(
                    text = "Delete ${sub.name} and all associated timetable slots, attendance logs, and test marks? This cannot be undone.",
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteSubjectCascade(sub)
                        subjectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.dangerRed),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { subjectToDelete = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (editingSlotItem != null) {
        val targetSlot = editingSlotItem!!
        EditSlotDialog(
            slot = targetSlot,
            subjects = subjects,
            onDismissRequest = { editingSlotItem = null },
            onSaveSlot = { updatedSlot ->
                viewModel.saveSlot(updatedSlot)
                editingSlotItem = null
            },
            onDeleteSlot = { slotId ->
                viewModel.deleteSlot(slotId)
                editingSlotItem = null
            }
        )
    }

    if (showCreateSlotDialog) {
        val initialSlot = remember(selectedWeekDay, subjects) {
            TimetableSlotEntity(
                id = 0L,
                dayOfWeek = selectedWeekDay,
                startTime = "08:00",
                endTime = "09:00",
                roomNo = "LT-4",
                subjectId = subjects.firstOrNull()?.id ?: 1L
            )
        }
        EditSlotDialog(
            slot = initialSlot,
            subjects = subjects,
            onDismissRequest = { showCreateSlotDialog = false },
            onSaveSlot = { newSlot ->
                viewModel.saveSlot(newSlot)
                showCreateSlotDialog = false
            },
            onDeleteSlot = { showCreateSlotDialog = false }
        )
    }
}

/**
 * Clean 2-Column Bento Subject Tile (4 crisp elements only):
 * 1. Subject Code + Short Name
 * 2. Percentage (highlighted)
 * 3. Ratio (e.g. 27/27)
 * 4. Soft-tinted status pill (+9 Safe or -2 Risk)
 */
@Composable
private fun SubjectBentoTile(
    stat: SubjectAttendanceStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val isSafe = stat.percentage >= 75.0
    val statusColor = if (isSafe) colors.safeGreen else colors.dangerRed
    val pillText = if (isSafe) "+${stat.bunksAvailable} Safe" else "-${stat.classesNeeded} Risk"

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("subject_bento_tile_${stat.subject.id}")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Code + Short Name
            Column {
                Text(
                    text = stat.subject.code.ifBlank { "SUB" },
                    color = colors.primaryAccent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stat.subject.name,
                    color = colors.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
            }

            // 2. Highlighted Percentage + 3. Ratio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "${String.format("%.1f", stat.percentage)}%",
                    color = statusColor,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "${stat.attended}/${stat.totalConducted}",
                    color = colors.textSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            // 4. Soft-Tinted Status Pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusColor.copy(alpha = if (colors.isDark) 0.14f else 0.11f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = pillText,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Clean Subject Detail Bottom Sheet (opened by tapping any 2-column Bento tile).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubjectDetailBottomSheet(
    stat: SubjectAttendanceStats,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = CaliperTheme.colors
    val isSafe = stat.percentage >= 75.0
    val statusColor = if (isSafe) colors.safeGreen else colors.dangerRed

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
                .padding(bottom = 28.dp)
                .testTag("subject_detail_sheet_${stat.subject.id}"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${stat.subject.code} • ${stat.subject.type.uppercase()}",
                        color = colors.primaryAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stat.subject.name,
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${stat.subject.facultyName} • Strictness: ${stat.subject.strictness.replaceFirstChar { it.uppercase() }}",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }

                Text(
                    text = "${String.format("%.1f", stat.percentage)}%",
                    color = statusColor,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black
                )
            }

            SlimVernierPrecisionBar(
                percentage = stat.percentage.toFloat(),
                showHeader = false,
                modifier = Modifier.fillMaxWidth()
            )

            // 4-Metric Clean Breakdown
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant)
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                DetailStatCol("Attended", "${stat.attended}", colors.safeGreen)
                DetailStatCol("Bunked", "${stat.bunked}", colors.dangerRed)
                DetailStatCol("Cancelled", "${stat.facultyCancelled}", colors.warnAmber)
                DetailStatCol("Conducted", "${stat.totalConducted}", colors.textPrimary)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(statusColor.copy(alpha = 0.11f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (isSafe) {
                        "Safe Zone maintained — you can skip up to ${stat.bunksAvailable} more class${if (stat.bunksAvailable == 1) "" else "es"} and stay ≥75%."
                    } else {
                        "Below 75% cutoff — attend the next ${stat.classesNeeded} consecutive class${if (stat.classesNeeded == 1) "" else "es"} to recover."
                    },
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_edit_subject_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceVariant,
                        contentColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_delete_subject_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.dangerRed.copy(alpha = 0.14f),
                        contentColor = colors.dangerRed
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DetailStatCol(label: String, value: String, valueColor: Color) {
    val colors = CaliperTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text = label, color = colors.textSecondary, fontSize = 10.5.sp)
    }
}
