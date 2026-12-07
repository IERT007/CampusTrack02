package com.example.ui.screens.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.AttendanceLogEntity
import com.example.data.local.entity.ExtraSlotEntity
import com.example.data.local.entity.RescheduleOverrideEntity
import com.example.data.local.entity.TimeLogEntity
import com.example.data.local.entity.TimetableSlotEntity
import com.example.domain.DailyTimeSummary
import com.example.domain.FocusLogic
import com.example.domain.TimeLogBucket
import com.example.ui.theme.CaliperTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Focus Sub-Tab C: Time Log (24-Hour Audit)
 * - Date switcher (Today / previous days)
 * - Native Compose stacked proportional bar across 5 buckets (College auto-linked + 4 manual)
 * - Productive Ratio & grounded Encouragement card
 * - Instant zero-friction chips (-15m, +15m, +30m, +1h) per manual bucket
 */
@Composable
fun FocusTimeLogSubTab(
    attendanceLogs: List<AttendanceLogEntity>,
    regularSlots: List<TimetableSlotEntity>,
    extraSlots: List<ExtraSlotEntity>,
    overrides: List<RescheduleOverrideEntity>,
    timeLogs: List<TimeLogEntity>,
    onAdjustTime: (date: String, bucket: String, deltaMinutes: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val today = remember { LocalDate.now() }
    val isoFormatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val displayFormatter = remember { DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH) }

    var selectedDate by remember { mutableStateOf(today) }
    val selectedDateStr = remember(selectedDate) { selectedDate.format(isoFormatter) }
    val isToday = selectedDate.isEqual(today)

    val summary = remember(selectedDateStr, attendanceLogs, regularSlots, extraSlots, overrides, timeLogs) {
        FocusLogic.buildDailyTimeSummary(
            dateStr = selectedDateStr,
            logs = attendanceLogs,
            regularSlots = regularSlots,
            extraSlots = extraSlots,
            overrides = overrides,
            timeLogs = timeLogs
        )
    }

    val collegeColor = colors.primaryAccent
    val studyColor = colors.safeGreen
    val skillsColor = colors.warnAmber
    val roomColor = colors.offSlate
    val leakColor = colors.dangerRed

    val encouragement = remember(summary) {
        FocusLogic.buildEncouragementMessage(summary)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 114.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Date Switcher Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("timelog_date_switcher"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        CaliperHapticManager.tick(context)
                        selectedDate = selectedDate.minusDays(1)
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Previous Day",
                        tint = colors.textPrimary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isToday) "Today • ${selectedDate.format(displayFormatter)}"
                        else selectedDate.format(displayFormatter),
                        color = colors.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!isToday) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    selectedDate = today
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Today",
                                color = colors.primaryAccent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        if (!isToday) {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            selectedDate = selectedDate.plusDays(1)
                        }
                    },
                    enabled = !isToday,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Next Day",
                        tint = if (isToday) colors.textMuted else colors.textPrimary
                    )
                }
            }
        }

        // 2. Stacked Progress Bar + Productive Ratio & Encouragement Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .testTag("timelog_summary_card"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = "24-HOUR AUDIT",
                            color = colors.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${FocusLogic.formatMinutesCompact(summary.totalLoggedMinutes)} logged",
                            color = colors.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        val ratioColor = when {
                            summary.productiveRatioPercent >= 75 -> colors.safeGreen
                            summary.productiveRatioPercent >= 50 -> colors.warnAmber
                            else -> colors.dangerRed
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ratioColor.copy(alpha = 0.14f))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${summary.productiveRatioPercent}% Productive",
                                color = ratioColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Prod ${FocusLogic.formatHoursDecimal(summary.productiveMinutes)} • Leak ${FocusLogic.formatHoursDecimal(summary.timepassMinutes)}",
                            color = colors.textSecondary,
                            fontSize = 10.5.sp
                        )
                    }
                }

                // Visual Stacked Progress Bar (Native Compose)
                TimeStackedBar(
                    summary = summary,
                    collegeColor = collegeColor,
                    studyColor = studyColor,
                    skillsColor = skillsColor,
                    roomColor = roomColor,
                    leakColor = leakColor,
                    barHeight = 12.dp
                )

                // Compact Legend Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TimeLegendDot("College", collegeColor)
                    TimeLegendDot("Study", studyColor)
                    TimeLegendDot("Skills", skillsColor)
                    TimeLegendDot("Room", roomColor)
                    TimeLegendDot("Leak", leakColor)
                }

                // Grounded Encouragement Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = encouragement,
                        color = colors.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        // 3. Bucket 1: College (Auto-Linked, Read-Only)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .testTag("timelog_bucket_college"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(collegeColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "College",
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(collegeColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Auto from Attendance",
                                    color = collegeColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "Summed from Present lectures on this date",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Text(
                    text = FocusLogic.formatMinutesCompact(summary.collegeMinutes),
                    color = collegeColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // 4. Manual Fast-Logging Buckets (Self-Study, Skills, Room, Timepass)
        item {
            ManualTimeBucketCard(
                bucket = TimeLogBucket.SELF_STUDY,
                minutes = summary.selfStudyMinutes,
                accentColor = studyColor,
                onAdjust = { delta -> onAdjustTime(selectedDateStr, TimeLogBucket.SELF_STUDY.key, delta) }
            )
        }
        item {
            ManualTimeBucketCard(
                bucket = TimeLogBucket.SKILLS,
                minutes = summary.skillsMinutes,
                accentColor = skillsColor,
                onAdjust = { delta -> onAdjustTime(selectedDateStr, TimeLogBucket.SKILLS.key, delta) }
            )
        }
        item {
            ManualTimeBucketCard(
                bucket = TimeLogBucket.ROOM,
                minutes = summary.roomMinutes,
                accentColor = roomColor,
                onAdjust = { delta -> onAdjustTime(selectedDateStr, TimeLogBucket.ROOM.key, delta) }
            )
        }
        item {
            ManualTimeBucketCard(
                bucket = TimeLogBucket.TIMEPASS,
                minutes = summary.timepassMinutes,
                accentColor = leakColor,
                onAdjust = { delta -> onAdjustTime(selectedDateStr, TimeLogBucket.TIMEPASS.key, delta) }
            )
        }
    }
}

@Composable
fun TimeStackedBar(
    summary: DailyTimeSummary,
    collegeColor: Color,
    studyColor: Color,
    skillsColor: Color,
    roomColor: Color,
    leakColor: Color,
    barHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val segments = listOf(
        summary.collegeMinutes to collegeColor,
        summary.selfStudyMinutes to studyColor,
        summary.skillsMinutes to skillsColor,
        summary.roomMinutes to roomColor,
        summary.timepassMinutes to leakColor
    ).filter { it.first > 0 }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(CircleShape)
            .background(colors.surfaceVariant),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (segments.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surfaceVariant)
            )
        } else {
            segments.forEach { (mins, color) ->
                Box(
                    modifier = Modifier
                        .weight(mins.toFloat())
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}

@Composable
private fun TimeLegendDot(label: String, color: Color) {
    val colors = CaliperTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ManualTimeBucketCard(
    bucket: TimeLogBucket,
    minutes: Int,
    accentColor: Color,
    onAdjust: (deltaMinutes: Int) -> Unit
) {
    val colors = CaliperTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("timelog_bucket_${bucket.key}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = bucket.label,
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = bucket.subtitle,
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Text(
                text = FocusLogic.formatMinutesCompact(minutes),
                color = if (minutes > 0) accentColor else colors.textSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Fast zero-friction chips: -15m | +15m | +30m | +1h
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val chips = listOf(
                "-15m" to -15,
                "+15m" to 15,
                "+30m" to 30,
                "+1h" to 60
            )
            chips.forEach { (label, delta) ->
                val isMinus = delta < 0
                val enabled = !isMinus || minutes > 0
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                !enabled -> colors.surfaceVariant.copy(alpha = 0.5f)
                                isMinus -> colors.surfaceVariant
                                else -> accentColor.copy(alpha = 0.13f)
                            }
                        )
                        .clickable(enabled = enabled) { onAdjust(delta) }
                        .padding(vertical = 8.dp)
                        .testTag("timelog_chip_${bucket.key}_$delta"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = when {
                            !enabled -> colors.textMuted
                            isMinus -> colors.textSecondary
                            else -> accentColor
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
