package com.example.ui.screens.today

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.CustomActivityEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TestRecordEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.ui.MainViewModel
import com.example.ui.SlotDisplayItem
import com.example.ui.components.GlassCard
import com.example.ui.dialogs.EditSlotDialog
import com.example.ui.dialogs.HolidayManagerDialog
import com.example.ui.dialogs.RetroactiveDatePickerDialog
import com.example.ui.dialogs.WeeklyTimetableEditorDialog
import com.example.ui.screens.focus.FocusSubTab
import com.example.ui.screens.focus.UnifiedFocusAddSheet
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * TodayScreen — CALIPER v2.2 ColorOS Minimal Daily Operations Console
 * Clean 7-day strip, Unified Today's Focus card (Habits + To-Dos), Exam Day Hero mode,
 * Compact Quick Mark sheet, Slim Expandable Lecture Cards, and Daily Time Pulse bar.
 */
@Composable
fun TodayScreen(
    viewModel: MainViewModel,
    onOpenFocus: (FocusSubTab) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val selectedDateStr by viewModel.selectedDate.collectAsState()
    val slotItems by viewModel.currentDaySlots.collectAsState()
    val currentHoliday by viewModel.currentHoliday.collectAsState()
    val holidayRanges by viewModel.holidayRanges.collectAsState()
    val hasAutoVault by viewModel.hasAutoVault.collectAsState()
    val allSlots by viewModel.slots.collectAsState()
    val subjects by viewModel.subjects.collectAsState()
    val testRecords by viewModel.testRecords.collectAsState()
    val customActivities by viewModel.currentDayActivities.collectAsState()
    val orphanExtraLogs by viewModel.currentDayOrphanExtraLogs.collectAsState()
    val todoTasks by viewModel.todoTasks.collectAsState()
    val habits by viewModel.habits.collectAsState()
    val habitLogs by viewModel.habitLogs.collectAsState()
    val dailyTimeSummary by viewModel.selectedDateTimeSummary.collectAsState()
    val allExams by viewModel.exams.collectAsState()
    val currentDayExams by viewModel.currentDayExams.collectAsState()

    val semesterStartDate by viewModel.semesterStartDate.collectAsState()
    val semesterEndDate by viewModel.semesterEndDate.collectAsState()

    var showExtraClassDialog by remember { mutableStateOf(false) }
    var showAddExamDialog by remember { mutableStateOf(false) }
    var showQuickMarkSheet by remember { mutableStateOf(false) }
    var showUnifiedFocusAddSheet by remember { mutableStateOf(false) }
    var showWeeklyTimetableDialog by remember { mutableStateOf(false) }
    var showHolidayManagerDialog by remember { mutableStateOf(false) }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var showSemesterDatesDialog by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<TimetableSlotEntity?>(null) }
    var substitutingSlot by remember { mutableStateOf<SlotDisplayItem?>(null) }
    var reschedulingSlot by remember { mutableStateOf<SlotDisplayItem?>(null) }
    var enteringMarksForTest by remember { mutableStateOf<Pair<TestRecordEntity, String>?>(null) }
    var extraSlotPendingDelete by remember { mutableStateOf<SlotDisplayItem?>(null) }
    var showMarkedTray by remember { mutableStateOf(false) }

    var showNotificationPermissionBanner by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        showNotificationPermissionBanner = !isGranted
        if (isGranted) {
            viewModel.scheduleAllLectureAlerts()
            viewModel.scheduleAllDeadlineAlerts()
        }
    }

    val today = remember { LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")) }
    val todayStr = remember { today.format(DateTimeFormatter.ISO_LOCAL_DATE) }
    val isToday = (selectedDateStr == todayStr)

    val parsedSelectedDate = remember(selectedDateStr) {
        try {
            LocalDate.parse(selectedDateStr, DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (_: Exception) {
            today
        }
    }

    val isPreSemester = selectedDateStr < semesterStartDate
    val isPostSemester = selectedDateStr > semesterEndDate
    val isExamDay = currentDayExams.isNotEmpty()
    val examDatesSet = remember(allExams) { allExams.map { it.date }.toSet() }
    val upcomingExams = remember(allExams, todayStr) {
        allExams
            .filter { it.date >= todayStr }
            .sortedWith(compareBy({ it.date }, { it.startTime }))
    }

    val dayName = remember(parsedSelectedDate) {
        parsedSelectedDate.format(DateTimeFormatter.ofPattern("EEEE"))
    }
    val formattedDate = remember(parsedSelectedDate) {
        parsedSelectedDate.format(DateTimeFormatter.ofPattern("EEE, dd MMM"))
    }

    val upcomingSlots = remember(slotItems) { slotItems.filter { it.currentLog == null } }
    val markedSlots = remember(slotItems) { slotItems.filter { it.currentLog != null } }
    val totalMarkedCount = markedSlots.size + orphanExtraLogs.size
    val totalPeriodsCount = slotItems.size + orphanExtraLogs.size

    val dateStripList = remember(today) {
        (-14..21).map { offset ->
            val date = today.plusDays(offset.toLong())
            val dateStr = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val dayLabel = date.format(DateTimeFormatter.ofPattern("EEE"))
            val dayNum = date.dayOfMonth
            Triple(date, dateStr, Pair(dayLabel, dayNum))
        }
    }
    val dateStripLazyState = rememberLazyListState()

    LaunchedEffect(selectedDateStr) {
        val selectedIndex = dateStripList.indexOfFirst { it.second == selectedDateStr }
        if (selectedIndex >= 0) {
            val targetIndex = (selectedIndex - 2).coerceAtLeast(0)
            dateStripLazyState.animateScrollToItem(targetIndex)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Auto-Vault Restore Banner (if DB empty)
        if (hasAutoVault && subjects.isEmpty() && allSlots.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), innerPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Local Backup Available",
                                color = colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Restore your saved timetable and attendance logs.",
                                color = colors.textSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = { viewModel.restoreFromAutoVault {} },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Restore", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Notification Permission Banner (Android 13+)
        if (showNotificationPermissionBanner) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Enable lecture & deadline reminders",
                            color = colors.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    TextButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    ) {
                        Text("Allow", color = colors.primaryAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 1. Clean Borderless 7-Day Week Strip & Date Navigation Row
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                showDatePickerDialog = true
                            }
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .testTag("today_date_jump_btn")
                    ) {
                        Text(
                            text = formattedDate,
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Jump to Date",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isToday) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.primaryAccent.copy(alpha = 0.14f))
                                    .clickable { viewModel.resetToToday() }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("jump_to_today_btn")
                            ) {
                                Text(
                                    text = "Today",
                                    color = colors.primaryAccent,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .border(0.5.dp, colors.border, RoundedCornerShape(12.dp))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    showSemesterDatesDialog = true
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Term",
                                color = colors.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Borderless Clean Date Strip
                LazyRow(
                    state = dateStripLazyState,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(dateStripList, key = { it.second }) { (_, dateStr, labelPair) ->
                        val (dayLabel, dayNum) = labelPair
                        val isSelected = (dateStr == selectedDateStr)
                        val isTodayTile = (dateStr == todayStr)
                        val hasExam = dateStr in examDatesSet

                        Column(
                            modifier = Modifier
                                .width(46.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    when {
                                        isSelected -> colors.primaryAccent
                                        isTodayTile -> colors.surface
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { viewModel.setSelectedDate(dateStr) }
                                .padding(vertical = 8.dp)
                                .testTag("date_strip_$dateStr"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = dayLabel.take(3),
                                color = if (isSelected) colors.onPrimaryAccent.copy(alpha = 0.85f) else colors.textSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = dayNum.toString(),
                                color = if (isSelected) colors.onPrimaryAccent else colors.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected || isTodayTile) FontWeight.Bold else FontWeight.Medium
                            )
                            // Subtle indicator dot (Exam or Today)
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            hasExam && isSelected -> colors.onPrimaryAccent
                                            hasExam -> colors.warnAmber
                                            isTodayTile && !isSelected -> colors.primaryAccent
                                            else -> Color.Transparent
                                        }
                                    )
                            )
                        }
                    }
                }
            }
        }

        // 2. Unified Today's Focus Strip (Habits + To-Dos)
        item {
            TodaysFocusTodoCard(
                tasks = todoTasks,
                subjects = subjects,
                habits = habits,
                habitLogs = habitLogs,
                onToggleTask = { id, completed ->
                    viewModel.toggleTodoTaskCompleted(id, completed)
                },
                onToggleHabit = { habitId ->
                    viewModel.toggleHabitDone(habitId, todayStr, true, false)
                },
                onOpenFullSheet = { onOpenFocus(FocusSubTab.HABITS) },
                onQuickAddFocus = { showUnifiedFocusAddSheet = true },
                onOpenTodo = { onOpenFocus(FocusSubTab.TODO) }
            )
        }

        // 2b. Upcoming Exam Countdown Card (inline expandable Exam Date Sheet)
        if (upcomingExams.isNotEmpty()) {
            item {
                UpcomingExamCountdownCard(
                    upcomingExams = upcomingExams,
                    today = today,
                    onAddExam = { showAddExamDialog = true }
                )
            }
        }

        // 3. Holiday Banner (if declared)
        val holiday = currentHoliday
        if (holiday != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.BeachAccess,
                            contentDescription = null,
                            tint = colors.warnAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = holiday.title,
                                color = colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${holiday.startDate} to ${holiday.endDate} • Holiday",
                                color = colors.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    TextButton(onClick = { viewModel.applyHolidayToCurrentDay(holiday.title) }) {
                        Text("Apply Off", color = colors.warnAmber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 4. Compact Schedule Header ("Monday • X Classes") + Quick Mark Pill + "+ Event" Pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isExamDay -> "$dayName • ${currentDayExams.size} Exam${if (currentDayExams.size > 1) "s" else ""}"
                        isPostSemester -> "$dayName • Exam Period"
                        else -> "$dayName • $totalPeriodsCount ${if (totalPeriodsCount == 1) "Class" else "Classes"}"
                    },
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isExamDay && totalPeriodsCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surface)
                                .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    showQuickMarkSheet = true
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("quick_mark_pill_btn")
                        ) {
                            Text(
                                text = "Quick Mark",
                                color = colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.primaryAccent.copy(alpha = if (colors.isDark) 0.16f else 0.12f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                showExtraClassDialog = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("add_extra_event_btn")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add Event",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Event",
                                color = colors.primaryAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 5. EXAM DAY MODE: Show Exam Day Hero Cards (regular weekly lectures suppressed)
        if (isExamDay) {
            items(currentDayExams, key = { "exam_${it.id}" }) { exam ->
                ExamDayHeroCard(
                    exam = exam,
                    onDelete = { viewModel.deleteExam(exam.id) }
                )
            }
        } else if (isPostSemester) {
            // Post-semester exam prep hero card
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), innerPadding = 18.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.School,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Semester Classes Concluded",
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Regular timetable is paused after $semesterEndDate. Schedule semester exams to track halls and countdowns.",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = { showAddExamDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAccent,
                                contentColor = colors.onPrimaryAccent
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Schedule Exam", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (isPreSemester && slotItems.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), innerPadding = 18.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Before Semester Start",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Regular classes begin on $semesterStartDate.",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (slotItems.isEmpty() && customActivities.isEmpty() && orphanExtraLogs.isEmpty()) {
            // Empty day / Sunday
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), innerPadding = 20.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EventAvailable,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = if (parsedSelectedDate.dayOfWeek.value == 7) "Sunday • Off Day" else "No Classes Scheduled",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap + Event to add an extra class, exam, or activity.",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // 6. Custom 1-Day Activities
        if (customActivities.isNotEmpty()) {
            items(customActivities, key = { "activity_${it.id}" }) { activity ->
                CustomActivityCard(
                    activity = activity,
                    onDelete = { viewModel.deleteCustomActivity(activity.id) }
                )
            }
        }

        // 7. Pending / Unmarked Lecture Cards (Slim Expandable)
        items(upcomingSlots, key = { "slot_${it.slot.id}" }) { item ->
            val slotTest = testRecords.find { it.slotId == item.slot.id && it.date == selectedDateStr }
            val isExtra = item.slot.roomNo.contains("Extra", ignoreCase = true) || item.isDateSpecificExtra
            SlimExpandableLectureCard(
                item = item,
                testRecord = slotTest,
                onEditClick = if (!item.isDateSpecificExtra) { { editingSlot = item.slot } } else null,
                onSubstituteClick = if (!item.isDateSpecificExtra) { { substitutingSlot = item } } else null,
                onDeleteSlot = {
                    CaliperHapticManager.tick(context)
                    if (item.isDateSpecificExtra) {
                        if (item.currentLog != null) {
                            CaliperSoundManager.playSnap(view)
                            extraSlotPendingDelete = item
                        } else {
                            CaliperSoundManager.playThud()
                            viewModel.deleteDateSpecificExtraSlot(
                                extraSlotId = item.extraSlotId ?: -item.slot.id,
                                deleteAttendanceLog = true
                            )
                        }
                    } else {
                        CaliperSoundManager.playThud()
                        viewModel.deleteSlot(item.slot.id)
                    }
                },
                onRescheduleClick = { reschedulingSlot = item },
                onRevertReschedule = if (item.isRescheduled) {
                    { viewModel.revertSlotReschedule(item.slot.id, selectedDateStr) }
                } else null,
                onEnterMarksClick = { record ->
                    enteringMarksForTest = record to (item.subject?.name ?: "Class Test")
                },
                onStatusChange = { status, isProxy, notes ->
                    viewModel.setSlotAttendance(
                        slotId = item.slot.id,
                        subjectId = item.slot.subjectId,
                        status = status,
                        isProxy = isProxy,
                        isExtraClass = isExtra,
                        notes = notes ?: if (isExtra) "Extra Class" else null
                    )
                },
                onSaveTest = { name, obtained, max ->
                    viewModel.saveSlotTestRecord(
                        subjectId = item.slot.subjectId,
                        date = selectedDateStr,
                        slotId = item.slot.id,
                        testName = name,
                        marksObtained = obtained,
                        maxMarks = max
                    )
                },
                onDeleteTest = { testId -> viewModel.deleteTestRecord(testId) }
            )
        }

        // 8. Marked Periods Expandable Tray (Home-Audit Synchronized, includes Orphan Extra Logs)
        if (markedSlots.isNotEmpty() || orphanExtraLogs.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                        .clickable {
                            CaliperSoundManager.playSnap(view)
                            showMarkedTray = !showMarkedTray
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                        .testTag("marked_periods_tray_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (showMarkedTray) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Marked Periods ($totalMarkedCount/$totalPeriodsCount)",
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = if (showMarkedTray) "Hide" else "Review",
                        color = colors.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (showMarkedTray) {
                items(markedSlots, key = { "marked_${it.slot.id}" }) { item ->
                    val slotTest = testRecords.find { it.slotId == item.slot.id && it.date == selectedDateStr }
                    val isExtra = item.slot.roomNo.contains("Extra", ignoreCase = true) || item.isDateSpecificExtra
                    SlimExpandableLectureCard(
                        item = item,
                        testRecord = slotTest,
                        onEditClick = if (!item.isDateSpecificExtra) { { editingSlot = item.slot } } else null,
                        onSubstituteClick = if (!item.isDateSpecificExtra) { { substitutingSlot = item } } else null,
                        onDeleteSlot = {
                            CaliperHapticManager.tick(context)
                            if (item.isDateSpecificExtra) {
                                if (item.currentLog != null) {
                                    CaliperSoundManager.playSnap(view)
                                    extraSlotPendingDelete = item
                                } else {
                                    CaliperSoundManager.playThud()
                                    viewModel.deleteDateSpecificExtraSlot(
                                        extraSlotId = item.extraSlotId ?: -item.slot.id,
                                        deleteAttendanceLog = true
                                    )
                                }
                            } else {
                                CaliperSoundManager.playThud()
                                viewModel.deleteSlot(item.slot.id)
                            }
                        },
                        onRescheduleClick = { reschedulingSlot = item },
                        onRevertReschedule = if (item.isRescheduled) {
                            { viewModel.revertSlotReschedule(item.slot.id, selectedDateStr) }
                        } else null,
                        onEnterMarksClick = { record ->
                            enteringMarksForTest = record to (item.subject?.name ?: "Class Test")
                        },
                        onUndo = {
                            CaliperHapticManager.tick(context)
                            viewModel.undoSlotAttendance(item.slot.id)
                        },
                        onStatusChange = { status, isProxy, notes ->
                            viewModel.setSlotAttendance(
                                slotId = item.slot.id,
                                subjectId = item.slot.subjectId,
                                status = status,
                                isProxy = isProxy,
                                isExtraClass = isExtra,
                                notes = notes ?: if (isExtra) "Extra Class" else null
                            )
                        },
                        onSaveTest = { name, obtained, max ->
                            viewModel.saveSlotTestRecord(
                                subjectId = item.slot.subjectId,
                                date = selectedDateStr,
                                slotId = item.slot.id,
                                testName = name,
                                marksObtained = obtained,
                                maxMarks = max
                            )
                        },
                        onDeleteTest = { testId -> viewModel.deleteTestRecord(testId) }
                    )
                }

                // Orphan Extra Class Logs (Home-Audit sync)
                items(orphanExtraLogs, key = { "orphan_extra_${it.first.id}" }) { (log, subject) ->
                    OrphanExtraLogCard(
                        log = log,
                        subject = subject,
                        onUndoOrDelete = {
                            CaliperSoundManager.playThud()
                            CaliperHapticManager.tick(context)
                            viewModel.deleteAttendanceLog(log)
                        }
                    )
                }
            }
        }

        // Compact Daily Time Pulse Bar (v2.2.0)
        item {
            Spacer(modifier = Modifier.height(2.dp))
            DailyTimePulseBar(
                summary = dailyTimeSummary,
                onLogClick = { onOpenFocus(FocusSubTab.TIME_LOG) }
            )
        }
    }

    // --- Modals & Bottom Sheets ---
    if (showQuickMarkSheet) {
        QuickMarkBottomSheet(
            dateLabel = formattedDate,
            onDismiss = { showQuickMarkSheet = false },
            onMarkAllPresent = { viewModel.markWholeDayPresent() },
            onMarkMassBunk = { viewModel.markMassBunkOrOff("mass_bunk") },
            onMarkCollegeOff = { viewModel.markMassBunkOrOff("college_holiday") },
            onOpenTimetable = { showWeeklyTimetableDialog = true },
            onOpenHolidays = { showHolidayManagerDialog = true }
        )
    }

    if (showUnifiedFocusAddSheet) {
        UnifiedFocusAddSheet(
            subjects = subjects,
            editingHabit = null,
            editingTodo = null,
            defaultRepeatOn = false,
            onDismiss = { showUnifiedFocusAddSheet = false },
            onSaveHabit = { title, category, daysCsv, isAlt, anchor, existingId, subjectId, reminderMins ->
                viewModel.saveHabit(
                    title = title,
                    category = category,
                    daysOfWeekCsv = daysCsv,
                    isAlternateDay = isAlt,
                    anchorDate = anchor,
                    existingId = existingId,
                    subjectId = subjectId,
                    reminderTimeMinutes = reminderMins
                )
            },
            onSaveTodo = { title, category, subjectId, dueMillis, scheduledDate, hasExplicitTime, existingId ->
                viewModel.addTodoTask(
                    title = title,
                    subjectId = subjectId,
                    dueDateTimeMillis = dueMillis,
                    category = category,
                    scheduledDate = scheduledDate,
                    hasExplicitTime = hasExplicitTime,
                    existingId = existingId
                )
            }
        )
    }

    if (showExtraClassDialog) {
        AddExtraEventDialog(
            subjects = subjects,
            selectedDate = selectedDateStr,
            onDismiss = { showExtraClassDialog = false },
            onConfirmExtraClass = { subId, startTime, endTime, roomNo, tag ->
                viewModel.saveDateSpecificExtraSlot(
                    date = selectedDateStr,
                    subjectId = subId,
                    startTime = startTime,
                    endTime = endTime,
                    roomNo = roomNo.ifBlank { "LT-Extra" },
                    tag = tag.ifBlank { "Extra Class" }
                )
                showExtraClassDialog = false
            },
            onConfirmCustomActivity = { title, startTime, endTime, loc, countAttendance ->
                viewModel.saveCustomActivity(selectedDateStr, title, startTime, endTime, loc, countAttendance)
                showExtraClassDialog = false
            },
            onConfirmExam = { date, subjectName, startTime, endTime, room, examType ->
                viewModel.saveExam(date, subjectName, startTime, endTime, room, examType)
                showExtraClassDialog = false
            }
        )
    }

    if (showAddExamDialog) {
        AddEditExamDialog(
            initialDate = selectedDateStr,
            subjects = subjects,
            onDismiss = { showAddExamDialog = false },
            onSaveExam = { date, subjectName, startTime, endTime, room, examType ->
                viewModel.saveExam(date, subjectName, startTime, endTime, room, examType)
            }
        )
    }

    substitutingSlot?.let { item ->
        SubstituteLectureDialog(
            item = item,
            selectedDate = selectedDateStr,
            subjects = subjects,
            onDismiss = { substitutingSlot = null },
            onConfirmOnlyThisDay = { replacement ->
                viewModel.substituteSlotOnlyThisDay(item.slot, replacement)
            },
            onConfirmThisDayOnward = { replacement ->
                viewModel.substituteSlotThisDayOnward(item.slot, replacement)
            }
        )
    }

    if (showWeeklyTimetableDialog) {
        WeeklyTimetableEditorDialog(
            slots = allSlots,
            subjects = subjects,
            onDismiss = { showWeeklyTimetableDialog = false },
            onSaveSlot = { slot -> viewModel.saveSlot(slot) },
            onDeleteSlot = { slotId -> viewModel.deleteSlot(slotId) },
            onAddNewSubject = { newSub -> viewModel.saveSubject(newSub) }
        )
    }

    if (showHolidayManagerDialog) {
        HolidayManagerDialog(
            holidayRanges = holidayRanges,
            onDismiss = { showHolidayManagerDialog = false },
            onSaveHoliday = { range -> viewModel.saveHolidayRange(range) },
            onDeleteHoliday = { id -> viewModel.deleteHolidayRange(id) }
        )
    }

    if (showDatePickerDialog) {
        RetroactiveDatePickerDialog(
            initialDate = selectedDateStr,
            onDismiss = { showDatePickerDialog = false },
            onDateSelected = { dateStr -> viewModel.setSelectedDate(dateStr) }
        )
    }

    if (showSemesterDatesDialog) {
        SemesterDatesDialog(
            currentStartDate = semesterStartDate,
            currentEndDate = semesterEndDate,
            onDismiss = { showSemesterDatesDialog = false },
            onSave = { sDate, eDate ->
                viewModel.setSemesterDates(sDate, eDate)
                showSemesterDatesDialog = false
            }
        )
    }

    editingSlot?.let { slot ->
        EditSlotDialog(
            slot = slot,
            subjects = subjects,
            onDismissRequest = { editingSlot = null },
            onSaveSlot = { updatedSlot ->
                viewModel.updateTimetableSlot(updatedSlot)
                editingSlot = null
            },
            onDeleteSlot = { slotId ->
                viewModel.deleteTimetableSlot(slotId)
                editingSlot = null
            }
        )
    }

    reschedulingSlot?.let { item ->
        SingleDayRescheduleDialog(
            item = item,
            date = selectedDateStr,
            onDismiss = { reschedulingSlot = null },
            onConfirmReschedule = { newStartTime, newEndTime, newRoomNo ->
                viewModel.rescheduleSlotForDay(
                    slotId = item.slot.id,
                    date = selectedDateStr,
                    newStartTime = newStartTime,
                    newEndTime = newEndTime,
                    newRoomNo = newRoomNo
                )
                reschedulingSlot = null
            }
        )
    }

    enteringMarksForTest?.let { (testRecord, subName) ->
        EnterMarksDialog(
            testRecord = testRecord,
            subjectName = subName,
            onDismiss = { enteringMarksForTest = null },
            onSaveMarks = { marks ->
                viewModel.updateTestRecordMarks(testRecord.id, marks)
                enteringMarksForTest = null
            }
        )
    }

    // 2-Option Confirmation Dialog when deleting an ExtraSlotEntity that already has a recorded AttendanceLogEntity
    extraSlotPendingDelete?.let { pendingItem ->
        val extraId = pendingItem.extraSlotId ?: -pendingItem.slot.id
        val subName = pendingItem.subject?.name ?: "Extra Class"
        val loggedStatusLabel = when (pendingItem.currentLog?.status) {
            "attended" -> "Present"
            "bunked" -> "Bunked"
            "cancelled_by_faculty" -> "Cancelled"
            "college_off" -> "College Off"
            else -> "Recorded"
        }

        AlertDialog(
            onDismissRequest = { extraSlotPendingDelete = null },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Remove Extra Class",
                    color = colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "$subName (${pendingItem.slot.startTime}–${pendingItem.slot.endTime}) is marked $loggedStatusLabel.",
                        color = colors.textSecondary,
                        fontSize = 12.5.sp
                    )

                    Button(
                        onClick = {
                            viewModel.deleteDateSpecificExtraSlot(extraSlotId = extraId, deleteAttendanceLog = true)
                            extraSlotPendingDelete = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_extra_slot_and_attendance_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.dangerRed.copy(alpha = 0.14f),
                            contentColor = colors.dangerRed
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Delete Slot & Attendance", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            viewModel.deleteDateSpecificExtraSlot(extraSlotId = extraId, deleteAttendanceLog = false)
                            extraSlotPendingDelete = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_extra_slot_keep_attendance_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.textPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Remove Slot Only (Keep Attendance)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { extraSlotPendingDelete = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun OrphanExtraLogCard(
    log: AttendanceLogEntity,
    subject: SubjectEntity?,
    onUndoOrDelete: () -> Unit
) {
    val colors = CaliperTheme.colors
    val (statusLabel, statusColor) = when (log.status) {
        "attended" -> (if (log.isProxy) "Proxy" else "Present") to colors.safeGreen
        "bunked" -> "Bunked" to colors.dangerRed
        "cancelled_by_faculty" -> "Cancelled" to colors.warnAmber
        "college_off" -> "Off" to colors.offSlate
        else -> log.status to colors.primaryAccent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("orphan_extra_log_${log.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Extra Class",
                    color = colors.primaryAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "• $statusLabel",
                    color = statusColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subject?.name ?: "Subject #${log.subjectId}",
                color = colors.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!log.notes.isNullOrBlank()) {
                Text(
                    text = log.notes,
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }
        }

        TextButton(
            onClick = onUndoOrDelete,
            modifier = Modifier.testTag("undo_orphan_extra_${log.id}")
        ) {
            Text("Undo", color = colors.dangerRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun CustomActivityCard(
    activity: CustomActivityEntity,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val colors = CaliperTheme.colors
    val timeRangeText = if (activity.endTime.isNotBlank()) {
        "${activity.startTime} – ${activity.endTime}"
    } else {
        activity.startTime
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildString {
                    append(timeRangeText)
                    if (activity.location.isNotBlank()) append(" • ${activity.location}")
                },
                color = colors.primaryAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = activity.title,
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        IconButton(
            onClick = {
                CaliperSoundManager.playThud()
                CaliperHapticManager.tick(context)
                onDelete()
            },
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Discard Activity",
                tint = colors.dangerRed.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SingleDayRescheduleDialog(
    item: SlotDisplayItem,
    date: String,
    onDismiss: () -> Unit,
    onConfirmReschedule: (newStartTime: String, newEndTime: String, newRoomNo: String?) -> Unit
) {
    val colors = CaliperTheme.colors
    var startTime by remember { mutableStateOf(item.slot.startTime) }
    var endTime by remember { mutableStateOf(item.slot.endTime) }
    var roomNo by remember { mutableStateOf(item.slot.roomNo) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text("Shift Time", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("$date Only • ${item.subject?.name ?: "Lecture"}", color = colors.textSecondary, fontSize = 12.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Applies only to $date. Your weekly timetable stays unchanged.",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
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
                    value = roomNo,
                    onValueChange = { roomNo = it },
                    label = { Text("Room / Location") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmReschedule(startTime.trim(), endTime.trim(), roomNo.trim().ifBlank { null })
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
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
fun EnterMarksDialog(
    testRecord: TestRecordEntity,
    subjectName: String,
    onDismiss: () -> Unit,
    onSaveMarks: (Double?) -> Unit
) {
    val colors = CaliperTheme.colors
    var marksInput by remember { mutableStateOf(testRecord.marksObtained?.toString() ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text("Enter Test Marks", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("${testRecord.testName} • $subjectName", color = colors.textSecondary, fontSize = 12.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Maximum Marks: ${testRecord.maxMarks}",
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = marksInput,
                    onValueChange = {
                        marksInput = it
                        errorMsg = null
                    },
                    label = { Text("Marks Scored (blank = Pending)") },
                    placeholder = { Text("e.g. 18.5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = errorMsg != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg ?: "", color = colors.dangerRed, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (marksInput.isBlank()) {
                        onSaveMarks(null)
                    } else {
                        val parsed = marksInput.toDoubleOrNull()
                        if (parsed == null || parsed < 0.0 || parsed > testRecord.maxMarks) {
                            errorMsg = "Enter a valid score between 0 and ${testRecord.maxMarks}"
                            return@Button
                        }
                        onSaveMarks(parsed)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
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
fun AddExtraEventDialog(
    subjects: List<SubjectEntity>,
    selectedDate: String,
    onDismiss: () -> Unit,
    onConfirmExtraClass: (subjectId: Long, startTime: String, endTime: String, roomNo: String, tag: String) -> Unit,
    onConfirmCustomActivity: (title: String, startTime: String, endTime: String, location: String, countAttendance: Boolean) -> Unit,
    onConfirmExam: ((date: String, subjectName: String, startTime: String, endTime: String, room: String, examType: String) -> Unit)? = null
) {
    val colors = CaliperTheme.colors
    var selectedPath by remember { mutableIntStateOf(0) } // 0=Extra Class, 1=Exam, 2=Activity

    var selectedSubjectId by remember { mutableLongStateOf(subjects.firstOrNull()?.id ?: 1L) }
    var slotStartTime by remember { mutableStateOf("09:00") }
    var slotEndTime by remember { mutableStateOf("10:00") }
    var slotRoomNo by remember { mutableStateOf("Room 301") }
    var selectedTag by remember { mutableStateOf("Extra Class") }

    // Exam fields
    var examDate by remember { mutableStateOf(selectedDate) }
    var examSubjectName by remember { mutableStateOf(subjects.firstOrNull()?.name ?: "") }
    var examStartTime by remember { mutableStateOf("09:30") }
    var examEndTime by remember { mutableStateOf("12:30") }
    var examRoom by remember { mutableStateOf("Exam Hall A") }
    var examType by remember { mutableStateOf("End-Sem") }

    // Activity fields
    var activityTitle by remember { mutableStateOf("") }
    var activityStartTime by remember { mutableStateOf("02:00 PM") }
    var activityEndTime by remember { mutableStateOf("04:00 PM") }
    var activityLocation by remember { mutableStateOf("") }
    var countTowardsAttendance by remember { mutableStateOf(false) }

    val quickTimePresets = listOf("08:00" to "09:00", "09:00" to "10:00", "10:00" to "11:00", "11:30" to "12:30", "14:00" to "15:00")
    val tagPresets = listOf("Extra Class", "Theory", "Lab", "Tutorial")
    val examTypes = listOf("End-Sem", "Mid-Sem", "Practical", "Viva")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "Schedule for $selectedDate",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 3-way Clean Segmented Selector (Extra Class | Exam | Activity)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val tabs = if (onConfirmExam != null) {
                        listOf("Extra Class", "Exam", "Activity")
                    } else {
                        listOf("Extra Class", "Activity")
                    }
                    tabs.forEachIndexed { idx, label ->
                        val isSelected = selectedPath == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (isSelected) colors.primaryAccent else Color.Transparent)
                                .clickable { selectedPath = idx }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                val isExamTab = (onConfirmExam != null && selectedPath == 1)
                val isActivityTab = (onConfirmExam != null && selectedPath == 2) || (onConfirmExam == null && selectedPath == 1)

                when {
                    selectedPath == 0 -> {
                        if (subjects.isEmpty()) {
                            Text("No subjects added yet.", fontSize = 12.sp, color = colors.dangerRed)
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceVariant)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                subjects.forEach { sub ->
                                    val isSelected = (selectedSubjectId == sub.id)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) colors.primaryAccent.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable { selectedSubjectId = sub.id }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { selectedSubjectId = sub.id },
                                            colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Text(
                                                text = "${sub.code} — ${sub.name}",
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) colors.primaryAccent else colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(text = sub.facultyName, fontSize = 10.sp, color = colors.textSecondary)
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickTimePresets.forEach { (start, end) ->
                                val active = slotStartTime == start && slotEndTime == end
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                        .clickable {
                                            slotStartTime = start
                                            slotEndTime = end
                                        }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "$start–$end",
                                        fontSize = 10.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) colors.primaryAccent else colors.textSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = slotStartTime,
                                onValueChange = { slotStartTime = it },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = slotEndTime,
                                onValueChange = { slotEndTime = it },
                                label = { Text("End") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = slotRoomNo,
                            onValueChange = { slotRoomNo = it },
                            label = { Text("Room / Hall") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tagPresets.forEach { tag ->
                                val active = selectedTag == tag
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                        .clickable { selectedTag = tag }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = tag,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) colors.primaryAccent else colors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    isExamTab -> {
                        OutlinedTextField(
                            value = examDate,
                            onValueChange = { examDate = it },
                            label = { Text("Exam Date (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = examSubjectName,
                            onValueChange = { examSubjectName = it },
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
                                    val active = examSubjectName.equals(sub.name, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (active) colors.primaryAccent.copy(alpha = 0.16f) else colors.surfaceVariant)
                                            .clickable { examSubjectName = sub.name }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = sub.code.ifBlank { sub.name },
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) colors.primaryAccent else colors.textSecondary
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
                                val active = examType == type
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) colors.primaryAccent else colors.surfaceVariant)
                                        .clickable { examType = type }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = type,
                                        color = if (active) colors.onPrimaryAccent else colors.textPrimary,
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
                                value = examStartTime,
                                onValueChange = { examStartTime = it },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = examEndTime,
                                onValueChange = { examEndTime = it },
                                label = { Text("End") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = examRoom,
                            onValueChange = { examRoom = it },
                            label = { Text("Exam Hall / Room") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    isActivityTab -> {
                        OutlinedTextField(
                            value = activityTitle,
                            onValueChange = { activityTitle = it },
                            label = { Text("Activity Title (e.g., Seminar, Workshop)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = activityStartTime,
                                onValueChange = { activityStartTime = it },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = activityEndTime,
                                onValueChange = { activityEndTime = it },
                                label = { Text("End") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = activityLocation,
                            onValueChange = { activityLocation = it },
                            label = { Text("Location") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Count towards attendance",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Switch(
                                checked = countTowardsAttendance,
                                onCheckedChange = { countTowardsAttendance = it }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val isExamTab = (onConfirmExam != null && selectedPath == 1)
                    when {
                        selectedPath == 0 -> onConfirmExtraClass(selectedSubjectId, slotStartTime, slotEndTime, slotRoomNo, selectedTag)
                        isExamTab -> {
                            if (examSubjectName.isNotBlank() && examDate.isNotBlank()) {
                                onConfirmExam?.invoke(examDate, examSubjectName, examStartTime, examEndTime, examRoom, examType)
                            }
                        }
                        else -> {
                            if (activityTitle.isNotBlank()) {
                                onConfirmCustomActivity(activityTitle, activityStartTime, activityEndTime, activityLocation, countTowardsAttendance)
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("add_to_schedule_btn")
            ) {
                Text("Add to Schedule", fontWeight = FontWeight.Bold)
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
fun SemesterDatesDialog(
    currentStartDate: String,
    currentEndDate: String,
    onDismiss: () -> Unit,
    onSave: (startDate: String, endDate: String) -> Unit
) {
    val colors = CaliperTheme.colors
    var startDateInput by remember { mutableStateOf(currentStartDate) }
    var endDateInput by remember { mutableStateOf(currentEndDate) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = { Text("Semester Timeline", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Regular weekly lectures are active between these dates.",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = startDateInput,
                    onValueChange = { startDateInput = it },
                    label = { Text("Start Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endDateInput,
                    onValueChange = { endDateInput = it },
                    label = { Text("End Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(startDateInput, endDateInput) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
