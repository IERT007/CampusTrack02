package com.example.report

import com.example.domain.AggregatedAuditSnapshot
import com.example.domain.FocusLogic
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ReportPeriodType(val key: String, val label: String) {
    SINGLE_DAY("day", "Single Day"),
    WEEKLY("week", "Weekly"),
    MONTHLY("month", "Monthly")
}

data class ReportConfig(
    val periodType: ReportPeriodType = ReportPeriodType.WEEKLY,
    val includeAttendance: Boolean = true,
    val includeTimeBreakdown: Boolean = true,
    val includeHabitsAndTodos: Boolean = true,
    val includeActivityHighlights: Boolean = true,
    val includeLatestAiAudit: Boolean = false
)

/**
 * Generates clean, human-readable & AI-chat-ready structured Markdown/Plain-Text reports
 * with ZERO raw JSON and ZERO sensitive API keys.
 */
object CaliperTextReportGenerator {

    private val IST_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
    private val DAY_ROW_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE dd MMM", Locale.ENGLISH)

    fun currentIstTimestamp(): String {
        return ZonedDateTime.now(ZoneId.of("Asia/Kolkata")).format(IST_FORMATTER) + " IST"
    }

    fun buildSafeFileName(snapshot: AggregatedAuditSnapshot, periodType: ReportPeriodType): String {
        val iso = DateTimeFormatter.ISO_LOCAL_DATE
        val suffix = when (periodType) {
            ReportPeriodType.SINGLE_DAY -> snapshot.endDate.format(iso)
            ReportPeriodType.WEEKLY -> "${snapshot.startDate.format(iso)}_to_${snapshot.endDate.format(iso)}"
            ReportPeriodType.MONTHLY -> snapshot.startDate.format(DateTimeFormatter.ofPattern("yyyy-MM", Locale.ENGLISH))
        }
        return "Caliper_Report_${suffix}.pdf"
    }

    fun generateTextReport(
        snapshot: AggregatedAuditSnapshot,
        config: ReportConfig,
        semesterName: String,
        latestAiAuditText: String? = null,
        aiAuditProviderBadge: String? = null
    ): String {
        val sb = StringBuilder()

        // Header
        sb.appendLine("==========================================")
        sb.appendLine("CALIPER — ACTIVITY & ACADEMIC REPORT")
        sb.appendLine("==========================================")
        sb.appendLine("Institution : IERT Prayagraj ($semesterName)")
        sb.appendLine("Period      : ${snapshot.periodLabel}")
        sb.appendLine("Coverage    : ${snapshot.daysWithTimeLogs}/${snapshot.rangeDays} days with time logs")
        sb.appendLine("Generated   : ${currentIstTimestamp()}")
        sb.appendLine()

        // Executive Summary
        sb.appendLine("## EXECUTIVE SUMMARY")
        if (config.includeAttendance) {
            sb.appendLine(
                "- Overall Attendance : ${String.format(Locale.ENGLISH, "%.1f", snapshot.overallAttendancePercent)}% " +
                    "(${snapshot.totalAttended}/${snapshot.totalConducted} conducted)"
            )
        }
        if (config.includeTimeBreakdown) {
            val balStr = snapshot.focusBalancePercent?.let { "$it%" } ?: "--%"
            val avgSleepStr = snapshot.avgSleepMinutesPerLoggedNight?.let { FocusLogic.formatMinutesCompact(it) } ?: "Not logged"
            sb.appendLine("- Core / Growth Time : ${FocusLogic.formatMinutesCompact(snapshot.coreGrowthMinutes)} (Focus Balance: $balStr)")
            sb.appendLine("- Avg Sleep / Night  : $avgSleepStr (${snapshot.daysWithSleepLogs} night(s) logged)")
            sb.appendLine(
                "- Recharge & Drift   : ${FocusLogic.formatMinutesCompact(snapshot.normalRechargeMinutes)} Recharge • " +
                    "${FocusLogic.formatMinutesCompact(snapshot.totalDriftMinutes)} Total Drift" +
                    if (snapshot.overflowDriftMinutes > 0) " (incl. ${FocusLogic.formatMinutesCompact(snapshot.overflowDriftMinutes)} budget overflow)" else ""
            )
        }
        if (config.includeHabitsAndTodos) {
            val habitStr = snapshot.habitCompletionPercent?.let { "$it% (${snapshot.habitScheduledDone}/${snapshot.habitScheduledTotal})" } ?: "No scheduled habits"
            sb.appendLine("- Habit Completion   : $habitStr")
            sb.appendLine("- To-Do Progress     : ${snapshot.completedTodosInRange.size} completed • ${snapshot.pendingTodoCount} pending (${snapshot.overdueTodoCount} overdue)")
        }
        sb.appendLine()

        // 1. 4-Tier Time & Sleep Breakdown
        if (config.includeTimeBreakdown) {
            sb.appendLine("## 4-TIER TIME & SLEEP BREAKDOWN")
            sb.appendLine("- Core / Growth     : ${FocusLogic.formatMinutesCompact(snapshot.coreGrowthMinutes)} " +
                "(College ${FocusLogic.formatMinutesCompact(snapshot.collegeMinutes)}, " +
                "Self-Study ${FocusLogic.formatMinutesCompact(snapshot.selfStudyMinutes)}, " +
                "Skills ${FocusLogic.formatMinutesCompact(snapshot.skillsMinutes)})")
            sb.appendLine("- Essential Routine : ${FocusLogic.formatMinutesCompact(snapshot.essentialMinutes)}")
            sb.appendLine("- Recharge (Budget) : ${FocusLogic.formatMinutesCompact(snapshot.normalRechargeMinutes)} " +
                "(Daily budget: ${FocusLogic.formatMinutesCompact(snapshot.dailyRechargeBudgetMinutes)}/day)")
            sb.appendLine("- Sleep & Rest      : ${FocusLogic.formatMinutesCompact(snapshot.sleepMinutes)}")
            sb.appendLine("- Unplanned Drift   : ${FocusLogic.formatMinutesCompact(snapshot.totalDriftMinutes)} " +
                "(Direct ${FocusLogic.formatMinutesCompact(snapshot.directDriftMinutes)}, Overflow ${FocusLogic.formatMinutesCompact(snapshot.overflowDriftMinutes)})")
            sb.appendLine("- Untracked Time    : ${FocusLogic.formatMinutesCompact(snapshot.untrackedMinutes)}")
            if (snapshot.peakFocusWindow != null) {
                sb.appendLine("- Peak Focus Window : ${snapshot.peakFocusWindow}")
            }
            if (snapshot.peakDriftWindow2h != null) {
                sb.appendLine("- Peak Drift Window : ${snapshot.peakDriftWindow2h}")
            }
            if (snapshot.topCategories.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("Top Activities:")
                snapshot.topCategories.forEachIndexed { idx, cat ->
                    sb.appendLine("  ${idx + 1}. ${cat.categoryName} — ${FocusLogic.formatMinutesCompact(cat.minutes)} [${cat.impactLabel}]")
                }
            }
            sb.appendLine()
        }

        // 2. Attendance & Academics
        if (config.includeAttendance) {
            sb.appendLine("## ATTENDANCE & ACADEMICS")
            sb.appendLine(
                "Period Activity: ${snapshot.rangeAttended} Attended • ${snapshot.rangeBunked} Bunked • " +
                    "${snapshot.rangeCancelled} Cancelled • ${snapshot.rangeCollegeOff} College Off"
            )
            if (snapshot.subjectRows.isNotEmpty()) {
                sb.appendLine()
                snapshot.subjectRows.forEach { row ->
                    val statusHint = when {
                        row.classesNeeded > 0 -> "${row.status} (Need ${row.classesNeeded} for 75%)"
                        else -> "SAFE (Can bunk ${row.bunksAvailable})"
                    }
                    sb.appendLine(
                        "- ${row.code} ${row.name}: ${row.attended}/${row.conducted} " +
                            "(${String.format(Locale.ENGLISH, "%.1f", row.percentage)}%) — $statusHint"
                    )
                }
            }
            if (snapshot.upcomingExams.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("Upcoming Exams:")
                snapshot.upcomingExams.forEach { ex ->
                    sb.appendLine("  • ${ex.date} | ${ex.subjectName} (${ex.examType}) — ${ex.timeRange} @ ${ex.room}")
                }
            }
            sb.appendLine()
        }

        // 3. Habits & To-Do Summary
        if (config.includeHabitsAndTodos) {
            sb.appendLine("## HABITS & TO-DO SUMMARY")
            if (snapshot.habitSummaries.isEmpty()) {
                sb.appendLine("- No active habits tracked.")
            } else {
                snapshot.habitSummaries.forEach { h ->
                    val pctLabel = h.completionPercent?.let { "$it%" } ?: "--%"
                    sb.appendLine("- ${h.title}: ${h.doneCount}/${h.scheduledCount} ($pctLabel) • Streak ${h.currentStreak}d")
                }
            }
            if (snapshot.completedTodosInRange.isNotEmpty()) {
                sb.appendLine()
                sb.appendLine("Completed Tasks:")
                snapshot.completedTodosInRange.take(12).forEach { task ->
                    sb.appendLine("  [x] ${task.title}")
                }
            }
            sb.appendLine()
        }

        // 4. Activity Log Highlights
        if (config.includeActivityHighlights) {
            if (config.periodType == ReportPeriodType.SINGLE_DAY) {
                sb.appendLine("## CHRONOLOGICAL DAY LOG")
                if (snapshot.singleDayChronologicalLogs.isEmpty()) {
                    sb.appendLine("- No time blocks logged on this day.")
                } else {
                    snapshot.singleDayChronologicalLogs.forEach { entry ->
                        val noteSuffix = if (entry.note.isNotBlank()) " — ${entry.note}" else ""
                        sb.appendLine(
                            "- ${entry.timeRange} | ${entry.title} [${entry.categoryName} • ${entry.impactLabel}, " +
                                "${FocusLogic.formatMinutesCompact(entry.durationMinutes)}]$noteSuffix"
                        )
                    }
                }
            } else {
                sb.appendLine("## DAILY SUMMARY LEDGER")
                val loggedDays = snapshot.dailyRows.filter { it.totalLoggedMinutes > 0 || it.habitScheduled > 0 || it.classesAttended > 0 || it.classesBunked > 0 }
                if (loggedDays.isEmpty()) {
                    sb.appendLine("- No logged days in this period.")
                } else {
                    loggedDays.forEach { row ->
                        val dateLabel = row.date.format(DAY_ROW_FORMATTER)
                        val balStr = row.focusBalancePercent?.let { "$it%" } ?: "--%"
                        sb.appendLine(
                            "- $dateLabel: Core ${FocusLogic.formatMinutesCompact(row.coreMinutes)} • " +
                                "Rech ${FocusLogic.formatMinutesCompact(row.normalRechargeMinutes)} • " +
                                "Sleep ${FocusLogic.formatMinutesCompact(row.sleepMinutes)} • " +
                                "Drift ${FocusLogic.formatMinutesCompact(row.totalDriftMinutes)} • " +
                                "Bal $balStr • Habits ${row.habitDone}/${row.habitScheduled}"
                        )
                    }
                }
            }
            sb.appendLine()
        }

        // 5. Optional Latest AI Deep Audit
        if (config.includeLatestAiAudit && !latestAiAuditText.isNullOrBlank()) {
            sb.appendLine("## AI DEEP AUDIT INSIGHTS")
            if (!aiAuditProviderBadge.isNullOrBlank()) {
                sb.appendLine("Source: $aiAuditProviderBadge")
            }
            sb.appendLine(latestAiAuditText.trim())
            sb.appendLine()
        }

        sb.appendLine("— Exported from Caliper (Privacy-safe summary)")
        return sb.toString().trim()
    }
}
