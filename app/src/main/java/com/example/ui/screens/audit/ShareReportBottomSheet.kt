package com.example.ui.screens.audit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.core.content.FileProvider
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.domain.FocusLogic
import com.example.report.CaliperPdfReportGenerator
import com.example.report.CaliperTextReportGenerator
import com.example.report.ReportConfig
import com.example.report.ReportPeriodType
import com.example.ui.MainViewModel
import com.example.ui.theme.CaliperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Caliper v2.4.3 — Export & Share Report Studio Bottom Sheet.
 * Supports Single Day, Weekly, and Monthly periods, privacy section toggles,
 * live preview, native A4 PDF sharing/saving, and clean AI/chat text sharing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareReportBottomSheet(
    viewModel: MainViewModel,
    initialDate: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val scope = rememberCoroutineScope()

    val activeSemester by viewModel.activeSemester.collectAsState()
    val aiAuditState by viewModel.aiDeepAuditState.collectAsState()
    val hasAiAudit = !aiAuditState.reportText.isNullOrBlank()
    val semesterName = activeSemester?.name ?: "Active Semester"

    var periodType by remember { mutableStateOf(ReportPeriodType.WEEKLY) }
    var selectedDay by remember { mutableStateOf(initialDate) }
    var weekOffset by remember { mutableIntStateOf(0) } // 0 = current week (Mon..Sun)
    var selectedMonth by remember { mutableStateOf(YearMonth.from(initialDate)) }

    var includeAttendance by remember { mutableStateOf(true) }
    var includeTimeBreakdown by remember { mutableStateOf(true) }
    var includeHabitsAndTodos by remember { mutableStateOf(true) }
    var includeActivityHighlights by remember { mutableStateOf(true) }
    var includeLatestAiAudit by remember { mutableStateOf(hasAiAudit) }

    var isExportingPdf by remember { mutableStateOf(false) }

    val dayFormatter = remember { DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH) }
    val shortFmt = remember { DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH) }
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH) }

    val (windowLabel, startDate, endDate) = remember(periodType, selectedDay, weekOffset, selectedMonth) {
        when (periodType) {
            ReportPeriodType.SINGLE_DAY -> {
                Triple(selectedDay.format(dayFormatter), selectedDay, selectedDay)
            }
            ReportPeriodType.WEEKLY -> {
                val baseMonday = LocalDate.now()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .plusWeeks(weekOffset.toLong())
                val sunday = baseMonday.plusDays(6)
                val label = "Week of ${baseMonday.format(shortFmt)} – ${sunday.format(shortFmt)}, ${sunday.year}"
                Triple(label, baseMonday, sunday)
            }
            ReportPeriodType.MONTHLY -> {
                val first = selectedMonth.atDay(1)
                val last = selectedMonth.atEndOfMonth()
                Triple(selectedMonth.format(monthFmt), first, last)
            }
        }
    }

    val config = remember(
        periodType,
        includeAttendance,
        includeTimeBreakdown,
        includeHabitsAndTodos,
        includeActivityHighlights,
        includeLatestAiAudit,
        hasAiAudit
    ) {
        ReportConfig(
            periodType = periodType,
            includeAttendance = includeAttendance,
            includeTimeBreakdown = includeTimeBreakdown,
            includeHabitsAndTodos = includeHabitsAndTodos,
            includeActivityHighlights = includeActivityHighlights,
            includeLatestAiAudit = includeLatestAiAudit && hasAiAudit
        )
    }

    val snapshot = remember(windowLabel, startDate, endDate) {
        viewModel.buildAuditSnapshotForWindow(
            periodLabel = windowLabel,
            startDate = startDate,
            endDate = endDate
        )
    }

    // SAF Launcher for "Save PDF to Phone"
    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isExportingPdf = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        CaliperPdfReportGenerator.writePdfToOutputStream(
                            outputStream = out,
                            snapshot = snapshot,
                            config = config,
                            semesterName = semesterName,
                            latestAiAuditText = aiAuditState.reportText,
                            aiAuditProviderBadge = aiAuditState.providerBadge
                        )
                    } ?: error("Cannot open output stream")
                }.isSuccess
            }
            isExportingPdf = false
            if (ok) {
                CaliperSoundManager.playSuccess()
                CaliperHapticManager.successClick(context)
                Toast.makeText(context, "PDF report saved to phone", Toast.LENGTH_SHORT).show()
            } else {
                CaliperSoundManager.playThud()
                Toast.makeText(context, "Could not save PDF report", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceVariant,
        scrimColor = Color.Black.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
                .testTag("share_report_bottom_sheet")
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
                            .clip(CircleShape)
                            .background(colors.primaryAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Export & Share Report",
                            color = colors.textPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Clean A4 PDF or AI-ready summary • Zero raw JSON",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Period Switcher (Single Day | Weekly | Monthly)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ReportPeriodType.entries.forEach { pt ->
                    val selected = (periodType == pt)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) colors.primaryAccent else Color.Transparent)
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                periodType = pt
                            }
                            .padding(vertical = 8.dp)
                            .testTag("report_period_${pt.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pt.label,
                            color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Period Stepper (< Prev | Window Label | Next >)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        when (periodType) {
                            ReportPeriodType.SINGLE_DAY -> selectedDay = selectedDay.minusDays(1)
                            ReportPeriodType.WEEKLY -> weekOffset -= 1
                            ReportPeriodType.MONTHLY -> selectedMonth = selectedMonth.minusMonths(1)
                        }
                    },
                    modifier = Modifier.testTag("report_period_prev")
                ) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous period", tint = colors.textPrimary)
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = windowLabel,
                        color = colors.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "${snapshot.daysWithTimeLogs}/${snapshot.rangeDays} logged days",
                        color = colors.textSecondary,
                        fontSize = 10.sp
                    )
                }

                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        when (periodType) {
                            ReportPeriodType.SINGLE_DAY -> selectedDay = selectedDay.plusDays(1)
                            ReportPeriodType.WEEKLY -> weekOffset += 1
                            ReportPeriodType.MONTHLY -> selectedMonth = selectedMonth.plusMonths(1)
                        }
                    },
                    modifier = Modifier.testTag("report_period_next")
                ) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next period", tint = colors.textPrimary)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. Live On-Screen Preview Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(12.dp)
                    .testTag("report_live_preview_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LIVE REPORT PREVIEW",
                        color = colors.primaryAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp
                    )
                    Text(
                        text = "Focus Balance ${snapshot.focusBalancePercent?.let { "$it%" } ?: "--%"}",
                        color = colors.safeGreen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PreviewKpiChip(
                        label = "Attendance",
                        value = String.format(Locale.ENGLISH, "%.1f%%", snapshot.overallAttendancePercent),
                        accent = if (snapshot.overallAttendancePercent >= 75.0) colors.safeGreen else colors.dangerRed,
                        modifier = Modifier.weight(1f)
                    )
                    PreviewKpiChip(
                        label = "Core",
                        value = FocusLogic.formatMinutesCompact(snapshot.coreGrowthMinutes),
                        accent = colors.primaryAccent,
                        modifier = Modifier.weight(1f)
                    )
                    PreviewKpiChip(
                        label = "Avg Sleep",
                        value = snapshot.avgSleepMinutesPerLoggedNight?.let { FocusLogic.formatMinutesCompact(it) } ?: "--",
                        accent = Color(0xFF6366F1),
                        modifier = Modifier.weight(1f)
                    )
                    PreviewKpiChip(
                        label = "Habits",
                        value = snapshot.habitCompletionPercent?.let { "$it%" } ?: "--%",
                        accent = colors.safeGreen,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Recharge ${FocusLogic.formatMinutesCompact(snapshot.normalRechargeMinutes)} • " +
                        "Essential ${FocusLogic.formatMinutesCompact(snapshot.essentialMinutes)} • " +
                        "Drift ${FocusLogic.formatMinutesCompact(snapshot.totalDriftMinutes)} • " +
                        "${snapshot.completedTodosInRange.size} Tasks Done",
                    color = colors.textSecondary,
                    fontSize = 10.5.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. Privacy Section Toggles
            Text(
                text = "INCLUDED SECTIONS",
                color = colors.textSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                ReportToggleRow(
                    title = "Attendance & Academics",
                    subtitle = "Subject ledger, 75% safe/risk margins & exams",
                    checked = includeAttendance,
                    onCheckedChange = { includeAttendance = it }
                )
                HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                ReportToggleRow(
                    title = "4-Tier Time & Sleep Breakdown",
                    subtitle = "Core, Essential, Recharge budget, Sleep & Drift",
                    checked = includeTimeBreakdown,
                    onCheckedChange = { includeTimeBreakdown = it }
                )
                HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                ReportToggleRow(
                    title = "Habits & To-Do Summary",
                    subtitle = "Scheduled streaks & completed tasks",
                    checked = includeHabitsAndTodos,
                    onCheckedChange = { includeHabitsAndTodos = it }
                )
                HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                ReportToggleRow(
                    title = "Activity Log Highlights",
                    subtitle = if (periodType == ReportPeriodType.SINGLE_DAY) "Chronological day timeline" else "Day-by-day summary table",
                    checked = includeActivityHighlights,
                    onCheckedChange = { includeActivityHighlights = it }
                )
                HorizontalDivider(color = colors.border, thickness = 0.5.dp)
                ReportToggleRow(
                    title = "Include Latest AI Deep Audit",
                    subtitle = if (hasAiAudit) (aiAuditState.providerBadge ?: "Latest verified audit ready") else "Run AI Deep Audit first to include",
                    checked = includeLatestAiAudit && hasAiAudit,
                    enabled = hasAiAudit,
                    onCheckedChange = { includeLatestAiAudit = it }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5. Export Actions: PDF Row + Text Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (isExportingPdf) return@Button
                        scope.launch {
                            isExportingPdf = true
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    CaliperPdfReportGenerator.savePdfToCacheForSharing(
                                        context = context,
                                        snapshot = snapshot,
                                        config = config,
                                        semesterName = semesterName,
                                        latestAiAuditText = aiAuditState.reportText,
                                        aiAuditProviderBadge = aiAuditState.providerBadge
                                    )
                                }
                            }
                            isExportingPdf = false
                            result.fold(
                                onSuccess = { pdfFile ->
                                    CaliperSoundManager.playSuccess()
                                    CaliperHapticManager.successClick(context)
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        pdfFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, "Caliper Report — $windowLabel")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Caliper PDF Report"))
                                },
                                onFailure = { err ->
                                    CaliperSoundManager.playThud()
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "Failed to generate PDF report",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                    },
                    enabled = !isExportingPdf,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("report_share_pdf_button")
                ) {
                    if (isExportingPdf) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimaryAccent
                        )
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share PDF", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        val suggestedName = CaliperTextReportGenerator.buildSafeFileName(snapshot, config.periodType)
                        savePdfLauncher.launch(suggestedName)
                    },
                    enabled = !isExportingPdf,
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("report_save_pdf_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Save PDF", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                        .clickable {
                            val text = CaliperTextReportGenerator.generateTextReport(
                                snapshot = snapshot,
                                config = config,
                                semesterName = semesterName,
                                latestAiAuditText = aiAuditState.reportText,
                                aiAuditProviderBadge = aiAuditState.providerBadge
                            )
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Caliper Report", text))
                            CaliperSoundManager.playSuccess()
                            CaliperHapticManager.tick(context)
                            Toast.makeText(context, "Report text copied for AI / Chat", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("report_copy_text_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Copy Text (AI/Chat)",
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                        .clickable {
                            val text = CaliperTextReportGenerator.generateTextReport(
                                snapshot = snapshot,
                                config = config,
                                semesterName = semesterName,
                                latestAiAuditText = aiAuditState.reportText,
                                aiAuditProviderBadge = aiAuditState.providerBadge
                            )
                            CaliperSoundManager.playSnap(view)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Caliper Report — $windowLabel")
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Caliper Text Report"))
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("report_share_text_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = colors.safeGreen, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share Text",
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewKpiChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 9.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ReportToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = CaliperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) colors.textPrimary else colors.textMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 10.5.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onPrimaryAccent,
                checkedTrackColor = colors.primaryAccent
            )
        )
    }
}
