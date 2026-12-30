package com.example.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.domain.AggregatedAuditSnapshot
import com.example.domain.FocusLogic
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Native Android A4 PdfDocument Report Generator (595 x 842 pt).
 * Zero third-party PDF libraries, automatic multi-page pagination, crisp editorial typography.
 */
object CaliperPdfReportGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f) // 523f
    private const val TOP_START_Y = 44f
    private const val BOTTOM_LIMIT_Y = 796f

    // Clean high-contrast print palette
    private val COLOR_INK = Color.rgb(18, 22, 30)
    private val COLOR_MUTED = Color.rgb(96, 106, 122)
    private val COLOR_HAIRLINE = Color.rgb(222, 227, 235)
    private val COLOR_SURFACE = Color.rgb(245, 247, 251)
    private val COLOR_BANNER_BG = Color.rgb(18, 26, 42)
    private val COLOR_PRIMARY = Color.rgb(37, 99, 235)     // Core / Accent
    private val COLOR_SAFE = Color.rgb(16, 150, 96)        // Green
    private val COLOR_ESSENTIAL = Color.rgb(100, 116, 139) // Slate
    private val COLOR_RECHARGE = Color.rgb(14, 165, 233)   // Sky Blue
    private val COLOR_SLEEP = Color.rgb(99, 102, 241)      // Indigo
    private val COLOR_DRIFT = Color.rgb(220, 38, 38)       // Red
    private val COLOR_WARN = Color.rgb(217, 119, 6)        // Amber

    private val DAY_SHORT_FMT = DateTimeFormatter.ofPattern("EEE dd MMM", Locale.ENGLISH)

    fun savePdfToCacheForSharing(
        context: Context,
        snapshot: AggregatedAuditSnapshot,
        config: ReportConfig,
        semesterName: String,
        latestAiAuditText: String? = null,
        aiAuditProviderBadge: String? = null
    ): File {
        val reportsDir = File(context.cacheDir, "reports").apply {
            if (!exists()) mkdirs()
        }
        val fileName = CaliperTextReportGenerator.buildSafeFileName(snapshot, config.periodType)
        val outFile = File(reportsDir, fileName)
        FileOutputStream(outFile).use { fos ->
            writePdfToOutputStream(
                outputStream = fos,
                snapshot = snapshot,
                config = config,
                semesterName = semesterName,
                latestAiAuditText = latestAiAuditText,
                aiAuditProviderBadge = aiAuditProviderBadge
            )
        }
        return outFile
    }

    fun writePdfToOutputStream(
        outputStream: OutputStream,
        snapshot: AggregatedAuditSnapshot,
        config: ReportConfig,
        semesterName: String,
        latestAiAuditText: String? = null,
        aiAuditProviderBadge: String? = null
    ) {
        val document = PdfDocument()
        try {
            val writer = PaginatedPdfWriter(document, snapshot.periodLabel)
            writer.startFirstPage()

            // 1. Header Banner
            drawHeaderBanner(writer, snapshot, semesterName)

            // 2. 4-Box Executive Summary Grid
            drawExecutiveSummaryGrid(writer, snapshot, config)

            // 3. 4-Tier Time & Sleep Breakdown
            if (config.includeTimeBreakdown) {
                drawTimeBreakdownSection(writer, snapshot)
            }

            // 4. Academic Attendance Table
            if (config.includeAttendance) {
                drawAttendanceSection(writer, snapshot)
            }

            // 5. Habits & Completed To-Do Summary
            if (config.includeHabitsAndTodos) {
                drawHabitsAndTodosSection(writer, snapshot)
            }

            // 6. Activity Log Highlights (Single Day Chronological OR Week/Month Daily Ledger)
            if (config.includeActivityHighlights) {
                drawActivityHighlightsSection(writer, snapshot, config)
            }

            // 7. Optional Latest AI Deep Audit
            if (config.includeLatestAiAudit && !latestAiAuditText.isNullOrBlank()) {
                drawAiAuditSection(writer, latestAiAuditText, aiAuditProviderBadge)
            }

            writer.finishCurrentPage()
            document.writeTo(outputStream)
        } finally {
            document.close()
        }
    }

    private fun drawHeaderBanner(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot,
        semesterName: String
    ) {
        val bannerHeight = 76f
        val rect = RectF(MARGIN_X, w.y, MARGIN_X + CONTENT_WIDTH, w.y + bannerHeight)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_BANNER_BG }
        w.canvas.drawRoundRect(rect, 12f, 12f, bgPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 210, 228)
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(56, 189, 248)
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        w.canvas.drawText("CALIPER ACTIVITY & ACADEMIC REPORT", MARGIN_X + 16f, w.y + 26f, titlePaint)
        w.canvas.drawText(snapshot.periodLabel, MARGIN_X + 16f, w.y + 44f, subPaint)
        w.canvas.drawText(
            "IERT Prayagraj • $semesterName • Generated ${CaliperTextReportGenerator.currentIstTimestamp()}",
            MARGIN_X + 16f,
            w.y + 60f,
            chipPaint
        )

        w.y += bannerHeight + 14f
    }

    private fun drawExecutiveSummaryGrid(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot,
        config: ReportConfig
    ) {
        w.ensureSpace(72f)
        val boxGap = 8f
        val boxW = (CONTENT_WIDTH - boxGap * 3f) / 4f
        val boxH = 56f

        val attValue = String.format(Locale.ENGLISH, "%.1f%%", snapshot.overallAttendancePercent)
        val attSub = "${snapshot.totalAttended}/${snapshot.totalConducted} classes"
        val attColor = when {
            snapshot.overallAttendancePercent >= 75.0 -> COLOR_SAFE
            snapshot.overallAttendancePercent >= 65.0 -> COLOR_WARN
            else -> COLOR_DRIFT
        }

        val coreValue = FocusLogic.formatMinutesCompact(snapshot.coreGrowthMinutes)
        val coreSub = "Bal ${snapshot.focusBalancePercent?.let { "$it%" } ?: "--%"}"

        val sleepValue = snapshot.avgSleepMinutesPerLoggedNight?.let { FocusLogic.formatMinutesCompact(it) } ?: "--"
        val sleepSub = "${snapshot.daysWithSleepLogs} night(s) logged"

        val habitValue = snapshot.habitCompletionPercent?.let { "$it%" } ?: "--%"
        val habitSub = "${snapshot.habitScheduledDone}/${snapshot.habitScheduledTotal} scheduled"

        val cards = listOf(
            Quad("OVERALL ATTENDANCE", attValue, attSub, attColor),
            Quad("CORE / GROWTH", coreValue, coreSub, COLOR_PRIMARY),
            Quad("AVG SLEEP / NIGHT", sleepValue, sleepSub, COLOR_SLEEP),
            Quad("HABIT COMPLETION", habitValue, habitSub, COLOR_SAFE)
        )

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_HAIRLINE
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
        }

        cards.forEachIndexed { i, card ->
            val left = MARGIN_X + i * (boxW + boxGap)
            val rect = RectF(left, w.y, left + boxW, w.y + boxH)
            w.canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
            w.canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

            w.canvas.drawText(card.first, left + 9f, w.y + 15f, labelPaint)
            valPaint.color = card.fourth
            w.canvas.drawText(card.second, left + 9f, w.y + 34f, valPaint)
            w.canvas.drawText(card.third, left + 9f, w.y + 48f, subPaint)
        }

        w.y += boxH + 16f
    }

    private fun drawTimeBreakdownSection(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot
    ) {
        w.ensureSpace(130f)
        w.drawSectionHeader("4-TIER TIME & SLEEP DISTRIBUTION", "${snapshot.daysWithTimeLogs}/${snapshot.rangeDays} logged days")

        // Stacked Horizontal Color Bar
        val totalLogged = snapshot.totalLoggedMinutes.coerceAtLeast(1).toFloat()
        val barH = 12f
        val barRect = RectF(MARGIN_X, w.y, MARGIN_X + CONTENT_WIDTH, w.y + barH)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_HAIRLINE }
        w.canvas.drawRoundRect(barRect, 6f, 6f, trackPaint)

        if (snapshot.totalLoggedMinutes > 0) {
            val segments = listOf(
                snapshot.coreGrowthMinutes to COLOR_PRIMARY,
                snapshot.essentialMinutes to COLOR_ESSENTIAL,
                snapshot.normalRechargeMinutes to COLOR_RECHARGE,
                snapshot.sleepMinutes to COLOR_SLEEP,
                snapshot.totalDriftMinutes to COLOR_DRIFT
            ).filter { it.first > 0 }

            var curX = MARGIN_X
            val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            segments.forEachIndexed { idx, (mins, col) ->
                val segW = if (idx == segments.lastIndex) {
                    (MARGIN_X + CONTENT_WIDTH) - curX
                } else {
                    (mins / totalLogged) * CONTENT_WIDTH
                }
                if (segW > 0.5f) {
                    segPaint.color = col
                    w.canvas.drawRect(curX, w.y, curX + segW, w.y + barH, segPaint)
                    curX += segW
                }
            }
        }
        w.y += barH + 12f

        // 5-Row Tier Table
        val rows = listOf(
            Triple("Core / Growth", "${FocusLogic.formatMinutesCompact(snapshot.coreGrowthMinutes)} (College ${FocusLogic.formatMinutesCompact(snapshot.collegeMinutes)}, Study ${FocusLogic.formatMinutesCompact(snapshot.selfStudyMinutes)}, Skills ${FocusLogic.formatMinutesCompact(snapshot.skillsMinutes)})", COLOR_PRIMARY),
            Triple("Essential / Routine", "${FocusLogic.formatMinutesCompact(snapshot.essentialMinutes)} (Neutral baseline living)", COLOR_ESSENTIAL),
            Triple("Recharge / Leisure", "${FocusLogic.formatMinutesCompact(snapshot.normalRechargeMinutes)} within ${FocusLogic.formatMinutesCompact(snapshot.dailyRechargeBudgetMinutes)}/day budget", COLOR_RECHARGE),
            Triple("Sleep / Rest", "${FocusLogic.formatMinutesCompact(snapshot.sleepMinutes)} (Avg ${snapshot.avgSleepMinutesPerLoggedNight?.let { FocusLogic.formatMinutesCompact(it) } ?: "--"}/night)", COLOR_SLEEP),
            Triple("Unplanned Drift", "${FocusLogic.formatMinutesCompact(snapshot.totalDriftMinutes)} (Direct ${FocusLogic.formatMinutesCompact(snapshot.directDriftMinutes)} + Overflow ${FocusLogic.formatMinutesCompact(snapshot.overflowDriftMinutes)})", COLOR_DRIFT)
        )

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 9f
        }

        rows.forEach { (label, detail, dotColor) ->
            w.ensureSpace(16f)
            dotPaint.color = dotColor
            w.canvas.drawCircle(MARGIN_X + 5f, w.y - 3f, 3.5f, dotPaint)
            w.canvas.drawText(label, MARGIN_X + 14f, w.y, namePaint)
            w.canvas.drawText(detail, MARGIN_X + 128f, w.y, detailPaint)
            w.y += 15f
        }

        // Peak Windows & Top Categories
        val metaItems = mutableListOf<String>()
        snapshot.peakFocusWindow?.let { metaItems.add("Peak Focus: $it") }
        snapshot.peakDriftWindow2h?.let { metaItems.add("Peak Drift: $it") }
        if (snapshot.topCategories.isNotEmpty()) {
            val topStr = snapshot.topCategories.take(4).joinToString(" • ") {
                "${it.categoryName} (${FocusLogic.formatMinutesCompact(it.minutes)})"
            }
            metaItems.add("Top: $topStr")
        }
        if (metaItems.isNotEmpty()) {
            w.y += 2f
            metaItems.forEach { line ->
                w.drawWrappedParagraph(line, textSize = 8.6f, color = COLOR_MUTED, lineSpacing = 12f)
            }
        }
        w.y += 10f
    }

    private fun drawAttendanceSection(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot
    ) {
        w.ensureSpace(80f)
        w.drawSectionHeader(
            "ACADEMIC ATTENDANCE LEDGER",
            "Period: ${snapshot.rangeAttended}P • ${snapshot.rangeBunked}B • ${snapshot.rangeCancelled}C"
        )

        if (snapshot.subjectRows.isEmpty()) {
            w.drawWrappedParagraph("No subjects configured in active semester.", textSize = 9f, color = COLOR_MUTED)
            w.y += 8f
            return
        }

        // Table Header
        val hdrBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE }
        w.canvas.drawRect(MARGIN_X, w.y, MARGIN_X + CONTENT_WIDTH, w.y + 18f, hdrBg)
        val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        w.canvas.drawText("SUBJECT", MARGIN_X + 6f, w.y + 12f, hdrPaint)
        w.canvas.drawText("ATT / COND", MARGIN_X + 300f, w.y + 12f, hdrPaint)
        w.canvas.drawText("PERCENT", MARGIN_X + 372f, w.y + 12f, hdrPaint)
        w.canvas.drawText("STATUS", MARGIN_X + 432f, w.y + 12f, hdrPaint)
        w.y += 22f

        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_INK; textSize = 8.8f }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_HAIRLINE; strokeWidth = 0.5f }

        snapshot.subjectRows.forEach { row ->
            w.ensureSpace(18f)
            val title = truncate("${row.code} — ${row.name}", 44)
            w.canvas.drawText(title, MARGIN_X + 6f, w.y + 10f, cellPaint)
            w.canvas.drawText("${row.attended} / ${row.conducted}", MARGIN_X + 300f, w.y + 10f, cellPaint)

            val statusColor = when (row.status) {
                "CRITICAL" -> COLOR_DRIFT
                "AT_RISK" -> COLOR_WARN
                else -> COLOR_SAFE
            }
            boldPaint.color = statusColor
            w.canvas.drawText(String.format(Locale.ENGLISH, "%.1f%%", row.percentage), MARGIN_X + 372f, w.y + 10f, boldPaint)

            val badgeText = if (row.classesNeeded > 0) "Need ${row.classesNeeded}" else "Safe (+${row.bunksAvailable})"
            w.canvas.drawText(badgeText, MARGIN_X + 432f, w.y + 10f, boldPaint)

            w.canvas.drawLine(MARGIN_X, w.y + 15f, MARGIN_X + CONTENT_WIDTH, w.y + 15f, linePaint)
            w.y += 17f
        }
        w.y += 10f
    }

    private fun drawHabitsAndTodosSection(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot
    ) {
        w.ensureSpace(64f)
        w.drawSectionHeader(
            "HABITS & TO-DO PROGRESS",
            "${snapshot.completedTodosInRange.size} tasks done • ${snapshot.pendingTodoCount} pending"
        )

        if (snapshot.habitSummaries.isEmpty()) {
            w.drawWrappedParagraph("No active habits tracked in this period.", textSize = 9f, color = COLOR_MUTED)
        } else {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_INK
                textSize = 9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 8.6f }
            snapshot.habitSummaries.forEach { h ->
                w.ensureSpace(16f)
                val pctStr = h.completionPercent?.let { "$it%" } ?: "--%"
                w.canvas.drawText("• ${truncate(h.title, 42)}", MARGIN_X + 4f, w.y, titlePaint)
                w.canvas.drawText(
                    "${h.doneCount}/${h.scheduledCount} ($pctStr) • Streak ${h.currentStreak}d",
                    MARGIN_X + 310f,
                    w.y,
                    metaPaint
                )
                w.y += 14f
            }
        }

        if (snapshot.completedTodosInRange.isNotEmpty()) {
            w.y += 4f
            val todoText = "Completed Tasks: " + snapshot.completedTodosInRange.take(10).joinToString(" • ") { it.title }
            w.drawWrappedParagraph(todoText, textSize = 8.6f, color = COLOR_MUTED, lineSpacing = 12.5f)
        }
        w.y += 10f
    }

    private fun drawActivityHighlightsSection(
        w: PaginatedPdfWriter,
        snapshot: AggregatedAuditSnapshot,
        config: ReportConfig
    ) {
        w.ensureSpace(64f)
        if (config.periodType == ReportPeriodType.SINGLE_DAY) {
            w.drawSectionHeader("CHRONOLOGICAL DAY LOG", "${snapshot.singleDayChronologicalLogs.size} block(s)")
            if (snapshot.singleDayChronologicalLogs.isEmpty()) {
                w.drawWrappedParagraph("No chronological blocks recorded for this day.", textSize = 9f, color = COLOR_MUTED)
                w.y += 8f
                return
            }
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_PRIMARY
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_INK; textSize = 8.8f }
            val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 8.2f }

            snapshot.singleDayChronologicalLogs.forEach { entry ->
                w.ensureSpace(16f)
                w.canvas.drawText(truncate(entry.timeRange, 22), MARGIN_X + 2f, w.y, timePaint)
                val desc = if (entry.note.isNotBlank()) "${entry.title} — ${entry.note}" else entry.title
                w.canvas.drawText(truncate(desc, 44), MARGIN_X + 126f, w.y, bodyPaint)
                w.canvas.drawText(
                    "${entry.impactLabel} • ${FocusLogic.formatMinutesCompact(entry.durationMinutes)}",
                    MARGIN_X + 412f,
                    w.y,
                    tagPaint
                )
                w.y += 14.5f
            }
        } else {
            val activeDays = snapshot.dailyRows.filter {
                it.totalLoggedMinutes > 0 || it.habitDone > 0 || it.classesAttended > 0 || it.classesBunked > 0
            }
            w.drawSectionHeader("DAILY SUMMARY LEDGER", "${activeDays.size} active day(s)")
            if (activeDays.isEmpty()) {
                w.drawWrappedParagraph("No daily logs found in this date range.", textSize = 9f, color = COLOR_MUTED)
                w.y += 8f
                return
            }

            val hdrBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE }
            w.canvas.drawRect(MARGIN_X, w.y, MARGIN_X + CONTENT_WIDTH, w.y + 17f, hdrBg)
            val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 7.6f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            w.canvas.drawText("DATE", MARGIN_X + 4f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("CORE", MARGIN_X + 95f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("RECH", MARGIN_X + 165f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("SLEEP", MARGIN_X + 230f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("DRIFT", MARGIN_X + 295f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("BAL%", MARGIN_X + 360f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("HABITS", MARGIN_X + 415f, w.y + 11.5f, hdrPaint)
            w.canvas.drawText("ATT", MARGIN_X + 475f, w.y + 11.5f, hdrPaint)
            w.y += 21f

            val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_INK; textSize = 8.4f }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_HAIRLINE; strokeWidth = 0.4f }

            activeDays.forEach { row ->
                w.ensureSpace(16f)
                w.canvas.drawText(row.date.format(DAY_SHORT_FMT), MARGIN_X + 4f, w.y + 9f, rowPaint)
                w.canvas.drawText(FocusLogic.formatMinutesCompact(row.coreMinutes), MARGIN_X + 95f, w.y + 9f, rowPaint)
                w.canvas.drawText(FocusLogic.formatMinutesCompact(row.normalRechargeMinutes), MARGIN_X + 165f, w.y + 9f, rowPaint)
                w.canvas.drawText(FocusLogic.formatMinutesCompact(row.sleepMinutes), MARGIN_X + 230f, w.y + 9f, rowPaint)
                w.canvas.drawText(FocusLogic.formatMinutesCompact(row.totalDriftMinutes), MARGIN_X + 295f, w.y + 9f, rowPaint)
                w.canvas.drawText(row.focusBalancePercent?.let { "$it%" } ?: "--", MARGIN_X + 360f, w.y + 9f, rowPaint)
                w.canvas.drawText("${row.habitDone}/${row.habitScheduled}", MARGIN_X + 415f, w.y + 9f, rowPaint)
                w.canvas.drawText("${row.classesAttended}P/${row.classesBunked}B", MARGIN_X + 475f, w.y + 9f, rowPaint)
                w.canvas.drawLine(MARGIN_X, w.y + 13.5f, MARGIN_X + CONTENT_WIDTH, w.y + 13.5f, linePaint)
                w.y += 15f
            }
        }
        w.y += 10f
    }

    private fun drawAiAuditSection(
        w: PaginatedPdfWriter,
        auditText: String,
        providerBadge: String?
    ) {
        w.ensureSpace(64f)
        w.drawSectionHeader("AI DEEP AUDIT INSIGHTS", providerBadge ?: "Verified Snapshot")
        val lines = auditText.replace("\r\n", "\n").lines()
        lines.forEach { raw ->
            val clean = raw.replace("**", "").trim()
            if (clean.isEmpty()) {
                w.y += 4f
            } else {
                val isSectionHeader = clean.startsWith("1)") || clean.startsWith("2)") || clean.startsWith("3)")
                w.drawWrappedParagraph(
                    text = clean,
                    textSize = if (isSectionHeader) 9.5f else 8.8f,
                    color = if (isSectionHeader) COLOR_PRIMARY else COLOR_INK,
                    bold = isSectionHeader,
                    lineSpacing = if (isSectionHeader) 14f else 12.5f
                )
            }
        }
        w.y += 8f
    }

    private fun truncate(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private class PaginatedPdfWriter(
        private val document: PdfDocument,
        private val periodSubtitle: String
    ) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        lateinit var canvas: Canvas
            private set
        var y: Float = TOP_START_Y

        fun startFirstPage() {
            startNewPage(drawContinuationHeader = false)
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > BOTTOM_LIMIT_Y) {
                finishCurrentPage()
                startNewPage(drawContinuationHeader = true)
            }
        }

        private fun startNewPage(drawContinuationHeader: Boolean) {
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            canvas = page.canvas
            y = TOP_START_Y

            if (drawContinuationHeader) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_MUTED
                    textSize = 8f
                }
                canvas.drawText("Caliper Report • $periodSubtitle", MARGIN_X, 26f, paint)
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_HAIRLINE; strokeWidth = 0.6f }
                canvas.drawLine(MARGIN_X, 32f, MARGIN_X + CONTENT_WIDTH, 32f, linePaint)
                y = 46f
            }
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 7.8f
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_HAIRLINE; strokeWidth = 0.6f }
            canvas.drawLine(MARGIN_X, 812f, MARGIN_X + CONTENT_WIDTH, 812f, linePaint)
            canvas.drawText("Generated by Caliper • Privacy-Safe Activity & Academic Report", MARGIN_X, 825f, footerPaint)
            val pageLabel = "Page $pageNumber"
            val w = footerPaint.measureText(pageLabel)
            canvas.drawText(pageLabel, MARGIN_X + CONTENT_WIDTH - w, 825f, footerPaint)

            document.finishPage(page)
            currentPage = null
        }

        fun drawSectionHeader(title: String, rightNote: String = "") {
            ensureSpace(26f)
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_INK
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 8.3f
            }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_PRIMARY
                strokeWidth = 1.4f
            }
            canvas.drawText(title, MARGIN_X, y, titlePaint)
            if (rightNote.isNotBlank()) {
                val nw = notePaint.measureText(rightNote)
                canvas.drawText(rightNote, MARGIN_X + CONTENT_WIDTH - nw, y, notePaint)
            }
            canvas.drawLine(MARGIN_X, y + 4f, MARGIN_X + CONTENT_WIDTH, y + 4f, accentPaint)
            y += 16f
        }

        fun drawWrappedParagraph(
            text: String,
            textSize: Float = 9f,
            color: Int = COLOR_INK,
            bold: Boolean = false,
            lineSpacing: Float = 13f
        ) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                this.textSize = textSize
                typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            val words = text.split(" ")
            var currentLine = StringBuilder()

            fun flushLine(line: String) {
                if (line.isBlank()) return
                ensureSpace(lineSpacing + 2f)
                canvas.drawText(line, MARGIN_X, y, paint)
                y += lineSpacing
            }

            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (paint.measureText(candidate) <= CONTENT_WIDTH) {
                    currentLine = StringBuilder(candidate)
                } else {
                    flushLine(currentLine.toString())
                    currentLine = StringBuilder(word)
                }
            }
            flushLine(currentLine.toString())
        }
    }
}
