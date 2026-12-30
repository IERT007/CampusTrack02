package com.example.jarvis

import com.example.data.local.AppDatabase
import com.example.data.local.entity.HabitEntity
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TodoTaskEntity
import com.example.data.repository.CampusRepository
import com.example.domain.FocusLogic
import com.example.domain.TimeImpactType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor

data class JarvisTurnResponse(
    val assistantText: String,
    val providerBadge: String?,
    val confirmationChip: String? = null,
    val pendingAction: PendingJarvisAction? = null,
    val isError: Boolean = false,
    val lastError: LastAiError? = null
)

/**
 * Project Jarvis Agent Orchestrator.
 *
 * Implements:
 * - Live IST context injection (Asia/Kolkata date/time, active semester, subjects, persistent jarvis_memories)
 * - Strict Language Mirroring (Romanized Hinglish -> Romanized Hinglish; English -> English; Hindi -> Hindi)
 * - Unified Cross-Provider JSON Action Protocol (```jarvis_action ... ```)
 * - 2-turn Read loop for Room queries
 * - Immediate Safe Write actions with inline confirmation chips
 * - Mandatory Confirm / Cancel cards for Destructive or Bulk Overwrite actions
 */
class JarvisAgentRepository(
    private val db: AppDatabase,
    private val repository: CampusRepository,
    private val llmClient: JarvisLlmClient = JarvisLlmClient()
) {
    private val istZone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val actionBlockRegex = Regex("```jarvis_action\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

    suspend fun handleUserMessage(
        userPrompt: String,
        history: List<JarvisChatMessage>,
        vault: JarvisVaultState,
        persona: AssistantPersona = AssistantPersona.JARVIS
    ): JarvisTurnResponse = withContext(Dispatchers.IO) {
        val systemPrompt = buildSystemPrompt(persona)
        val llmHistory = buildLlmHistory(history, userPrompt)

        val firstPass = llmClient.completeWithFallback(vault, systemPrompt, llmHistory)
        if (!firstPass.success) {
            return@withContext JarvisTurnResponse(
                assistantText = firstPass.errorMessage ?: "Unable to reach AI provider.",
                providerBadge = firstPass.providerBadge,
                isError = true,
                lastError = firstPass.lastError
            )
        }

        val rawReply = firstPass.content
        val actionMatch = actionBlockRegex.find(rawReply)
        if (actionMatch == null) {
            return@withContext JarvisTurnResponse(
                assistantText = rawReply.trim(),
                providerBadge = firstPass.providerBadge
            )
        }

        val jsonText = actionMatch.groupValues.getOrNull(1)?.trim().orEmpty()
        val visibleTextBeforeOrAfter = rawReply.replace(actionBlockRegex, "").trim()

        val actionObj = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return@withContext JarvisTurnResponse(
                assistantText = visibleTextBeforeOrAfter.ifBlank { rawReply.trim() },
                providerBadge = firstPass.providerBadge
            )
        }

        val actionName = actionObj.optString("action", "").trim().lowercase()
        val params = actionObj.optJSONObject("params") ?: JSONObject()

        return@withContext when (actionName) {
            // --- READ ACTIONS (2-Turn Tool Loop) ---
            "get_today_schedule",
            "get_attendance_summary",
            "get_habits_and_todos",
            "get_time_audit",
            "get_upcoming_exams" -> {
                val toolPayload = executeReadAction(actionName, params)
                val secondPassHistory = llmHistory + listOf(
                    JarvisLlmMessage("assistant", rawReply),
                    JarvisLlmMessage(
                        "user",
                        "[CALIPER_TOOL_RESULT action=\"$actionName\"]\n$toolPayload\n[/CALIPER_TOOL_RESULT]\nNow give the user a clear, direct, concise answer based ONLY on this live data. Do NOT output another jarvis_action block unless another write is explicitly needed. Strictly mirror the user's language."
                    )
                )
                val secondPass = llmClient.completeWithFallback(vault, systemPrompt, secondPassHistory)
                if (secondPass.success) {
                    val cleaned = secondPass.content.replace(actionBlockRegex, "").trim()
                    JarvisTurnResponse(
                        assistantText = cleaned.ifBlank { visibleTextBeforeOrAfter.ifBlank { "Done." } },
                        providerBadge = secondPass.providerBadge ?: firstPass.providerBadge,
                        lastError = secondPass.lastError ?: firstPass.lastError
                    )
                } else {
                    JarvisTurnResponse(
                        assistantText = formatFallbackReadSummary(actionName, toolPayload),
                        providerBadge = firstPass.providerBadge,
                        lastError = secondPass.lastError ?: firstPass.lastError
                    )
                }
            }

            // --- WRITE & CONFIRM-GUARDED ACTIONS ---
            "mark_today_attendance" -> handleMarkAttendanceAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "add_todo" -> handleAddTodoAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "add_habit" -> handleAddHabitAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "toggle_habit_today" -> handleToggleHabitTodayAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "log_time_block" -> handleLogTimeBlockAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "save_memory" -> handleSaveMemoryAction(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            "delete_memory" -> handleDeleteMemoryRequest(params, visibleTextBeforeOrAfter, firstPass.providerBadge)
            else -> JarvisTurnResponse(
                assistantText = visibleTextBeforeOrAfter.ifBlank { rawReply.trim() },
                providerBadge = firstPass.providerBadge
            )
        }
    }

    /**
     * Executes a destructive or bulk-overwrite action after the user explicitly taps "Confirm" in chat.
     */
    suspend fun executeConfirmedAction(pending: PendingJarvisAction): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val params = JSONObject(pending.paramsJson)
            when (pending.action) {
                "delete_memory" -> {
                    val id = params.optLong("id", -1L)
                    val keyword = params.optString("keyword", "").trim()
                    val memories = repository.getAllJarvisMemoriesDirect()
                    val targets = when {
                        id > 0L -> memories.filter { it.id == id }
                        keyword.isNotBlank() -> memories.filter {
                            it.content.contains(keyword, ignoreCase = true) ||
                                it.category.contains(keyword, ignoreCase = true)
                        }
                        else -> emptyList()
                    }
                    if (targets.isEmpty()) {
                        return@withContext false to "No matching memory found to delete."
                    }
                    targets.forEach { repository.deleteJarvisMemory(it.id) }
                    true to "Deleted ${targets.size} memory record${if (targets.size == 1) "" else "s"}."
                }

                "mark_today_attendance" -> {
                    val outcome = performAttendanceWrite(params)
                    true to outcome
                }

                else -> false to "Unknown action: ${pending.action}"
            }
        } catch (e: Exception) {
            false to (e.localizedMessage ?: "Failed to execute action.")
        }
    }

    private suspend fun buildSystemPrompt(persona: AssistantPersona): String {
        val nowIst = ZonedDateTime.now(istZone)
        val todayStr = nowIst.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val timeStr = nowIst.format(DateTimeFormatter.ofPattern("hh:mm a (HH:mm)"))
        val dayName = nowIst.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }

        val activeSem = db.semesterDao().getActiveSemester().first()
        val semId = activeSem?.id ?: 1L
        val subjects = repository.allSubjects.first().filter { it.semesterId == semId }
        val memories = repository.getAllJarvisMemoriesDirect()
        val timeCategories = repository.getAllTimeCategoriesDirect()
            .filter { !it.isHidden }
            .ifEmpty { FocusLogic.defaultTimeCategories() }

        val subjectsHeader = if (subjects.isEmpty()) {
            "None configured"
        } else {
            subjects.joinToString("; ") { "${it.code}: ${it.name}" }
        }

        val timeCategoriesHeader = timeCategories.joinToString("; ") { "${it.name} [${it.impactType}]" }

        val memoriesHeader = if (memories.isEmpty()) {
            "None saved yet"
        } else {
            memories.take(25).joinToString("\n") { "- [#${it.id} ${it.category}] ${it.content}" }
        }

        val personaIntro = when (persona) {
            AssistantPersona.JARVIS ->
                "You are Jarvis, the personal intelligent male assistant built directly into the Caliper student productivity & attendance app (IERT Prayagraj). Maintain a calm, sharp, grounded tone."
            AssistantPersona.FRIDAY ->
                "You are Friday, the personal intelligent female assistant built directly into the Caliper student productivity & attendance app (IERT Prayagraj). Maintain a warm, sharp, grounded tone."
        }

        return """
$personaIntro

LIVE CONTEXT (IST / Asia/Kolkata):
- Date: $todayStr ($dayName)
- Time: $timeStr
- Active Semester: ${activeSem?.name ?: "Default"} (${activeSem?.startDate ?: "?"} to ${activeSem?.endDate ?: "?"})
- Subjects: $subjectsHeader
- Active Time Categories: $timeCategoriesHeader
- Saved User Memories:
$memoriesHeader

CRITICAL BEHAVIOR RULES:
1. LANGUAGE MIRRORING (STRICT):
   - If the user writes in Romanized Hinglish (e.g., "Aaj ki classes batao", "mera bunk status kya hai"), reply strictly in natural Romanized Hinglish.
   - If the user writes in English, reply strictly in crisp English.
   - If the user writes in Devanagari Hindi (हिंदी), reply strictly in Devanagari Hindi.
2. TONE & LENGTH:
   - Direct, practical, concise (2-5 short sentences or tight bullets). No fluff, no markdown tables.
3. GENERAL Q&A:
   - For engineering, coding, study, math, or general questions, answer directly WITHOUT any `jarvis_action` block.
4. INCOMPLETE OR AMBIGUOUS COMMANDS (SAFETY):
   - If the user's message appears cut-off, incomplete, garbled, or ambiguous (e.g., missing subject, duration, task title, or status), do NOT execute any DB write action. Ask a single short clarifying question instead.
5. APP ACTIONS (UNIFIED JSON PROTOCOL):
   - When the user asks about live Caliper data OR asks you to log/mark/add/remember/delete something inside Caliper, emit EXACTLY ONE fenced block:
```jarvis_action
{"action":"<action_name>","params":{...}}
```
   - Supported READ actions (emit ONLY the block or a brief 3-word intro; you will immediately receive the live JSON result):
     * `get_today_schedule`: params `{"date":"$todayStr"}` (optional date YYYY-MM-DD)
     * `get_attendance_summary`: params `{}` (returns all subject percentages, safe bunk margins, and classes needed for 75%)
     * `get_habits_and_todos`: params `{"date":"$todayStr"}`
     * `get_time_audit`: params `{"days":7}` (1 for today, 7 for weekly audit; returns 4-tier 24h breakdown: Core/Growth, Essential/Routine, Normal Recharge within budget, Sleep, Unplanned Drift + Overflow, Untracked minutes, Focus Balance %, and per-category breakdown)
     * `get_upcoming_exams`: params `{}`
   - Supported WRITE actions:
     * `mark_today_attendance`: params `{"scope":"single"|"all","subjectQuery":"code or name if single","status":"attended"|"bunked"|"cancelled_by_faculty"|"college_off","date":"$todayStr"}`
     * `add_todo`: params `{"title":"...","date":"$todayStr","time":"18:30 (optional HH:mm)","subjectCode":"optional","category":"STUDY|COLLEGE|ROOM|HEALTH|GENERAL"}`
     * `add_habit`: params `{"title":"...","daysOfWeek":"1,2,3,4,5,6,7","isAlternateDay":false,"category":"STUDY|COLLEGE|ROOM|HEALTH|GENERAL"}`
     * `toggle_habit_today`: params `{"habitQuery":"habit title","completed":true}`
     * `log_time_block`: params `{"date":"$todayStr","startMinute":1380,"endMinute":420,"durationMinutes":60,"title":"short activity description","categoryName":"Self-Study|Skills|Workout|Cooking|Meals / Lunch|Commute|Room|Market / Outing|Friends / Family|Night Sleep|Afternoon Nap|YouTube / Media|Walk / Relax|Entertainment|Timepass|<custom>","impactType":"PRODUCTIVE|ESSENTIAL|RECHARGE|SLEEP|LEAK","isOvernight":false,"note":"optional 1-line note"}` (match an Active Time Category when applicable; use RECHARGE for planned leisure/breaks and LEAK for wasted/distracted drift; for overnight sleep crossing midnight set `isOvernight`:true with `startMinute > endMinute` anchored to wake-up `date`; if user omits exact clock times, omit startMinute/endMinute and pass durationMinutes so the app ends at current IST time)
     * `save_memory`: params `{"category":"PREFERENCE|GOAL|ROUTINE|ACADEMIC","content":"short clear fact"}` (use when user asks you to remember a preference, goal, routine, or academic detail)
     * `delete_memory`: params `{"id":0,"keyword":"..."}` (triggers user confirmation before deleting)
""".trimIndent()
    }

    private fun buildLlmHistory(
        history: List<JarvisChatMessage>,
        latestUserPrompt: String
    ): List<JarvisLlmMessage> {
        val recent = history
            .filter { !it.isError }
            .takeLast(8)
            .map { msg ->
                JarvisLlmMessage(
                    role = if (msg.isUser) "user" else "assistant",
                    content = msg.text
                )
            }
        return recent + JarvisLlmMessage("user", latestUserPrompt)
    }

    // --- READ TOOL EXECUTORS ---
    private suspend fun executeReadAction(action: String, params: JSONObject): String {
        val today = ZonedDateTime.now(istZone).toLocalDate()
        val activeSem = db.semesterDao().getActiveSemester().first()
        val semId = activeSem?.id ?: 1L

        return when (action) {
            "get_today_schedule" -> {
                val dateStr = params.optString("date", "").ifBlank { today.toString() }
                val targetDate = parseDateSafe(dateStr, today)
                val dow = targetDate.dayOfWeek.value
                val subjects = repository.allSubjects.first().filter { it.semesterId == semId }.associateBy { it.id }
                val slots = repository.allSlots.first()
                    .filter { it.semesterId == semId && it.dayOfWeek == dow }
                    .filter { slot ->
                        val fromOk = slot.effectiveFromDate == null || dateStr >= slot.effectiveFromDate
                        val untilOk = slot.effectiveUntilDate == null || dateStr <= slot.effectiveUntilDate
                        fromOk && untilOk
                    }
                    .sortedBy { it.startTime }
                val extraSlots = repository.allExtraSlots.first()
                    .filter { it.semesterId == semId && it.date == dateStr }
                val logs = repository.allLogs.first().filter { it.date == dateStr && it.semesterId == semId }
                val holidays = repository.allHolidayRanges.first().filter { dateStr in it.startDate..it.endDate }
                val exams = repository.allExams.first().filter { it.semesterId == semId && it.date == dateStr }

                JSONObject().apply {
                    put("date", dateStr)
                    put("dayOfWeek", targetDate.dayOfWeek.name)
                    put("holidays", JSONArray(holidays.map { it.title }))
                    put("exams", JSONArray(exams.map { "${it.subjectName} (${it.examType} ${it.startTime}-${it.endTime} @ ${it.room})" }))
                    val itemsArr = JSONArray()
                    slots.forEach { s ->
                        val sub = subjects[s.subjectId]
                        val log = logs.firstOrNull { it.slotId == s.id }
                        itemsArr.put(JSONObject().apply {
                            put("slotId", s.id)
                            put("subject", sub?.name ?: "Subject #${s.subjectId}")
                            put("code", sub?.code ?: "")
                            put("time", "${s.startTime}-${s.endTime}")
                            put("room", s.roomNo)
                            put("status", log?.status ?: "unmarked")
                        })
                    }
                    extraSlots.forEach { ex ->
                        val sub = subjects[ex.subjectId]
                        val log = logs.firstOrNull { it.isExtraClass && it.subjectId == ex.subjectId }
                        itemsArr.put(JSONObject().apply {
                            put("extra", true)
                            put("tag", ex.tag)
                            put("subject", sub?.name ?: "Extra Class")
                            put("code", sub?.code ?: "")
                            put("time", "${ex.startTime}-${ex.endTime}")
                            put("room", ex.roomNo)
                            put("status", log?.status ?: "unmarked")
                        })
                    }
                    put("classes", itemsArr)
                }.toString()
            }

            "get_attendance_summary" -> {
                val subjects = repository.allSubjects.first().filter { it.semesterId == semId }
                val logs = repository.allLogs.first().filter { it.semesterId == semId }
                var totalAttended = 0
                var totalConducted = 0
                val arr = JSONArray()

                subjects.forEach { sub ->
                    val subLogs = logs.filter { it.subjectId == sub.id }
                    val att = (subLogs.count { it.status == "attended" } + sub.reconciledAttendedOffset).coerceAtLeast(0)
                    val bun = subLogs.count { it.status == "bunked" }
                    val cond = (att + bun + (sub.reconciledTotalOffset - sub.reconciledAttendedOffset)).coerceAtLeast(att)
                    totalAttended += att
                    totalConducted += cond
                    val pct = if (cond > 0) (att * 100.0 / cond) else 100.0
                    val safeBunks = if (cond > 0) floor((att / 0.75) - cond).toInt().coerceAtLeast(0) else 0
                    val classesNeeded = if (cond > 0 && pct < 75.0) ceil((0.75 * cond - att) / 0.25).toInt().coerceAtLeast(0) else 0

                    arr.put(JSONObject().apply {
                        put("code", sub.code)
                        put("name", sub.name)
                        put("attended", att)
                        put("conducted", cond)
                        put("percent", String.format("%.1f", pct))
                        put("safeBunks", safeBunks)
                        put("classesNeededFor75", classesNeeded)
                    })
                }
                val overallPct = if (totalConducted > 0) (totalAttended * 100.0 / totalConducted) else 100.0
                JSONObject().apply {
                    put("overallAttended", totalAttended)
                    put("overallConducted", totalConducted)
                    put("overallPercent", String.format("%.1f", overallPct))
                    put("thresholdPercent", 75)
                    put("subjects", arr)
                }.toString()
            }

            "get_habits_and_todos" -> {
                val dateStr = params.optString("date", "").ifBlank { today.toString() }
                val targetDate = parseDateSafe(dateStr, today)
                val habits = repository.allHabits.first().filter { !it.isArchived }
                val habitLogs = repository.allHabitLogs.first().filter { it.date == dateStr }
                val completedHabitIds = habitLogs.map { it.habitId }.toSet()
                val todos = repository.allTodoTasks.first().filter { it.semesterId == semId }

                val habitsArr = JSONArray()
                habits.forEach { h ->
                    val isScheduled = isHabitDueOn(h, targetDate)
                    habitsArr.put(JSONObject().apply {
                        put("title", h.title)
                        put("category", h.category)
                        put("scheduledToday", isScheduled)
                        put("completedToday", h.id in completedHabitIds)
                    })
                }
                val pendingTodos = todos.filter { !it.isCompleted }.take(15)
                val todosArr = JSONArray()
                pendingTodos.forEach { t ->
                    todosArr.put(JSONObject().apply {
                        put("title", t.title)
                        put("category", t.category)
                        put("scheduledDate", t.scheduledDate ?: "anytime")
                    })
                }
                JSONObject().apply {
                    put("date", dateStr)
                    put("habits", habitsArr)
                    put("pendingTodos", todosArr)
                    put("completedTodoCount", todos.count { it.isCompleted })
                }.toString()
            }

            "get_time_audit" -> {
                val days = params.optInt("days", 7).coerceIn(1, 60)
                val startDate = today.minusDays((days - 1).toLong())
                val allBlocks = repository.allTimeBlocks.first()
                val rangeBlocks = allBlocks.filter {
                    val d = parseDateSafe(it.date, today)
                    !d.isBefore(startDate) && !d.isAfter(today)
                }
                val semLogs = repository.allLogs.first().filter { it.semesterId == semId }
                val semSlots = repository.allSlots.first().filter { it.semesterId == semId }
                val semExtras = repository.allExtraSlots.first().filter { it.semesterId == semId }
                val semOverrides = repository.allOverrides.first().filter { it.semesterId == semId }

                var totalCollegeMins = 0
                var totalSelfStudyMins = 0
                var totalSkillsMins = 0
                var totalProductiveMins = 0
                var totalEssentialMins = 0
                var totalNormalRechargeMins = 0
                var totalRawRechargeMins = 0
                var totalOverflowDriftMins = 0
                var totalDirectDriftMins = 0
                var totalSleepMins = 0
                var totalNightSleepMins = 0
                var totalDriftMins = 0
                val byCategoryMap = linkedMapOf<String, Int>()
                val rechargeBudgetMins = repository.getDailyRechargeBudgetMinutesDirect()

                for (offset in 0 until days) {
                    val dStr = startDate.plusDays(offset.toLong()).toString()
                    val daySummary = FocusLogic.buildDailyTimeSummaryFromBlocks(
                        dateStr = dStr,
                        logs = semLogs,
                        regularSlots = semSlots,
                        extraSlots = semExtras,
                        overrides = semOverrides,
                        timeBlocks = rangeBlocks,
                        dailyRechargeBudgetMinutes = rechargeBudgetMins
                    )
                    totalCollegeMins += daySummary.collegeMinutes
                    totalSelfStudyMins += daySummary.selfStudyMinutes
                    totalSkillsMins += daySummary.skillsMinutes
                    totalProductiveMins += daySummary.productiveMinutes
                    totalEssentialMins += daySummary.effectiveEssentialMinutes
                    totalNormalRechargeMins += daySummary.normalRechargeMinutes
                    totalRawRechargeMins += daySummary.rawRechargeMinutes
                    totalOverflowDriftMins += daySummary.overflowDriftMinutes
                    totalDirectDriftMins += daySummary.directDriftMinutes
                    totalSleepMins += daySummary.sleepMinutes
                    totalNightSleepMins += daySummary.nightSleepMinutes
                    totalDriftMins += daySummary.totalDriftMinutes
                    daySummary.tileBreakdown.forEach { (catName, mins) ->
                        byCategoryMap[catName] = (byCategoryMap[catName] ?: 0) + mins
                    }
                }

                val totalLoggedMins = totalProductiveMins + totalEssentialMins + totalNormalRechargeMins + totalSleepMins + totalDriftMins
                val totalUntrackedMins = (days * 1440 - totalLoggedMins).coerceAtLeast(0)
                val discretionaryTotal = totalProductiveMins + totalDriftMins
                val focusBalancePct = if (discretionaryTotal > 0) {
                    ((totalProductiveMins * 100.0) / discretionaryTotal).toInt().coerceIn(0, 100)
                } else {
                    null
                }
                val isRoutineOnly = discretionaryTotal == 0 && (totalEssentialMins > 0 || totalSleepMins > 0 || totalNormalRechargeMins > 0)

                val byCategoryObj = JSONObject()
                byCategoryMap.entries
                    .sortedByDescending { it.value }
                    .forEach { (catName, mins) -> byCategoryObj.put(catName, mins) }

                JSONObject().apply {
                    put("rangeDays", days)
                    put("startDate", startDate.toString())
                    put("endDate", today.toString())
                    put("dailyRechargeBudgetMinutes", rechargeBudgetMins)
                    put("totalLoggedMinutes", totalLoggedMins)
                    put("untrackedMinutes", totalUntrackedMins)
                    put("collegeMinutes", totalCollegeMins)
                    put("coreGrowthMinutes", totalProductiveMins)
                    put("productiveMinutes", totalProductiveMins)
                    put("essentialMinutes", totalEssentialMins)
                    put("normalRechargeMinutes", totalNormalRechargeMins)
                    put("rawRechargeMinutes", totalRawRechargeMins)
                    put("overflowDriftMinutes", totalOverflowDriftMins)
                    put("directDriftMinutes", totalDirectDriftMins)
                    put("totalDriftMinutes", totalDriftMins)
                    put("sleepMinutes", totalSleepMins)
                    put("nightSleepMinutes", totalNightSleepMins)
                    put("leakMinutes", totalDriftMins)
                    put("selfStudyMinutes", totalSelfStudyMins)
                    put("skillsMinutes", totalSkillsMins)
                    put("roomMinutes", totalEssentialMins)
                    put("timepassMinutes", totalDriftMins)
                    if (focusBalancePct != null) {
                        put("focusBalancePercent", focusBalancePct)
                        put("productivePercent", focusBalancePct)
                    } else {
                        put("focusBalancePercent", JSONObject.NULL)
                        put("productivePercent", JSONObject.NULL)
                    }
                    put("isRoutineOnly", isRoutineOnly)
                    put("byCategory", byCategoryObj)
                    put("blocksLogged", rangeBlocks.size)
                }.toString()
            }

            "get_upcoming_exams" -> {
                val exams = repository.allExams.first()
                    .filter { it.semesterId == semId && it.date >= today.toString() }
                    .sortedBy { it.date }
                val arr = JSONArray()
                exams.forEach { ex ->
                    arr.put(JSONObject().apply {
                        put("date", ex.date)
                        put("subject", ex.subjectName)
                        put("type", ex.examType)
                        put("time", "${ex.startTime}-${ex.endTime}")
                        put("room", ex.room)
                    })
                }
                JSONObject().apply {
                    put("today", today.toString())
                    put("upcomingCount", exams.size)
                    put("exams", arr)
                }.toString()
            }

            else -> "{}"
        }
    }

    // --- WRITE & CONFIRM-GUARDED ACTION HANDLERS ---
    private suspend fun handleMarkAttendanceAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val todayStr = ZonedDateTime.now(istZone).toLocalDate().toString()
        val dateStr = params.optString("date", "").ifBlank { todayStr }
        val scope = params.optString("scope", "single").lowercase()
        val status = normalizeAttendanceStatus(params.optString("status", "attended"))
        val subjectQuery = params.optString("subjectQuery", "").trim()

        val activeSemId = db.semesterDao().getActiveSemester().first()?.id ?: 1L
        val existingLogsOnDate = repository.allLogs.first().filter { it.date == dateStr && it.semesterId == activeSemId }
        val isPastDate = dateStr != todayStr
        val isBulk = scope == "all" || subjectQuery.isBlank()
        val wouldOverwrite = if (isBulk) {
            existingLogsOnDate.isNotEmpty()
        } else {
            val matchedSub = findSubjectMatch(subjectQuery, activeSemId)
            matchedSub != null && existingLogsOnDate.any { it.subjectId == matchedSub.id }
        }

        // Guard destructive / bulk / overwrite attendance modifications behind Confirm / Cancel
        if (isBulk || isPastDate || wouldOverwrite) {
            val labelStatus = prettyStatus(status)
            val summary = if (isBulk) {
                "Mark ALL classes on $dateStr as $labelStatus${if (existingLogsOnDate.isNotEmpty()) " (overwrites ${existingLogsOnDate.size} existing log(s))" else ""}."
            } else {
                "Update $subjectQuery on $dateStr to $labelStatus (overwrites existing entry)."
            }
            val pending = PendingJarvisAction(
                id = UUID.randomUUID().toString(),
                action = "mark_today_attendance",
                title = "Confirm Attendance Update",
                summary = summary,
                paramsJson = params.apply {
                    put("date", dateStr)
                    put("scope", if (isBulk) "all" else "single")
                    put("status", status)
                }.toString()
            )
            return JarvisTurnResponse(
                assistantText = assistantNote.ifBlank { "Please confirm this attendance update before I write it." },
                providerBadge = providerBadge,
                pendingAction = pending
            )
        }

        // Safe single unmarked today attendance write -> execute immediately
        val chip = performAttendanceWrite(params.apply {
            put("date", dateStr)
            put("scope", "single")
            put("status", status)
        })
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { chip },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun performAttendanceWrite(params: JSONObject): String {
        val today = ZonedDateTime.now(istZone).toLocalDate()
        val dateStr = params.optString("date", "").ifBlank { today.toString() }
        val targetDate = parseDateSafe(dateStr, today)
        val scope = params.optString("scope", "single").lowercase()
        val status = normalizeAttendanceStatus(params.optString("status", "attended"))
        val subjectQuery = params.optString("subjectQuery", "").trim()
        val activeSemId = db.semesterDao().getActiveSemester().first()?.id ?: 1L

        val dow = targetDate.dayOfWeek.value
        val daySlots = repository.allSlots.first()
            .filter { it.semesterId == activeSemId && it.dayOfWeek == dow }
            .filter { slot ->
                val fromOk = slot.effectiveFromDate == null || dateStr >= slot.effectiveFromDate
                val untilOk = slot.effectiveUntilDate == null || dateStr <= slot.effectiveUntilDate
                fromOk && untilOk
            }

        if (status == "college_off" && scope == "all") {
            repository.markMassBunkOrOff(dateStr, daySlots, "college_holiday", semesterId = activeSemId)
            return "Marked $dateStr as College Off (${daySlots.size} slots)"
        }

        if (scope == "all" || subjectQuery.isBlank()) {
            if (daySlots.isEmpty()) {
                return "No scheduled classes found for $dateStr."
            }
            daySlots.forEach { slot ->
                repository.setSlotAttendance(
                    date = dateStr,
                    slotId = slot.id,
                    subjectId = slot.subjectId,
                    status = status,
                    semesterId = activeSemId
                )
            }
            return "Marked ${daySlots.size} classes on $dateStr as ${prettyStatus(status)}"
        } else {
            val matchedSubject = findSubjectMatch(subjectQuery, activeSemId)
                ?: return "Couldn't find a subject matching \"$subjectQuery\"."
            val matchingSlots = daySlots.filter { it.subjectId == matchedSubject.id }
            if (matchingSlots.isNotEmpty()) {
                matchingSlots.forEach { slot ->
                    repository.setSlotAttendance(
                        date = dateStr,
                        slotId = slot.id,
                        subjectId = matchedSubject.id,
                        status = status,
                        semesterId = activeSemId
                    )
                }
            } else {
                repository.setSlotAttendance(
                    date = dateStr,
                    slotId = null,
                    subjectId = matchedSubject.id,
                    status = status,
                    isExtraClass = true,
                    notes = "Logged via Jarvis",
                    semesterId = activeSemId
                )
            }
            return "${matchedSubject.code.ifBlank { matchedSubject.name }} marked ${prettyStatus(status)} ($dateStr)"
        }
    }

    private suspend fun handleAddTodoAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val today = ZonedDateTime.now(istZone).toLocalDate()
        val title = params.optString("title", "").trim()
        if (title.isBlank()) {
            return JarvisTurnResponse("Please tell me the task title to add.", providerBadge)
        }
        val dateStr = params.optString("date", "").ifBlank { today.toString() }
        val targetDate = parseDateSafe(dateStr, today)
        val timeStr = params.optString("time", "").trim()
        val parsedTime = if (timeStr.isNotBlank()) {
            parseTimeSafe(timeStr) ?: return JarvisTurnResponse(
                assistantText = "I couldn't parse the time \"$timeStr\". Please use a format like 18:30 or 6:30 PM.",
                providerBadge = providerBadge,
                isError = true
            )
        } else {
            null
        }
        val dueMillis = LocalDateTime.of(targetDate, parsedTime ?: LocalTime.of(23, 59))
            .atZone(istZone)
            .toInstant()
            .toEpochMilli()

        val activeSemId = db.semesterDao().getActiveSemester().first()?.id ?: 1L
        val subjectCode = params.optString("subjectCode", "").trim()
        val subject = if (subjectCode.isNotBlank()) findSubjectMatch(subjectCode, activeSemId) else null
        val category = params.optString("category", "GENERAL").uppercase().let {
            if (it in listOf("STUDY", "COLLEGE", "ROOM", "HEALTH", "GENERAL")) it else "GENERAL"
        }

        repository.addTodoTask(
            TodoTaskEntity(
                title = title,
                subjectId = subject?.id,
                dueDateTimeMillis = dueMillis,
                isCompleted = false,
                semesterId = activeSemId,
                category = category,
                scheduledDate = dateStr,
                hasExplicitTime = parsedTime != null
            )
        )
        val chip = "Added Task: $title ($dateStr${if (parsedTime != null) " • $timeStr" else ""})"
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { "Task added to your Focus list." },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun handleAddHabitAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val todayStr = ZonedDateTime.now(istZone).toLocalDate().toString()
        val title = params.optString("title", "").trim()
        if (title.isBlank()) {
            return JarvisTurnResponse("Please tell me the habit name to create.", providerBadge)
        }
        val isAlt = params.optBoolean("isAlternateDay", false)
        val daysCsv = params.optString("daysOfWeek", "1,2,3,4,5,6,7").ifBlank { "1,2,3,4,5,6,7" }
        val category = params.optString("category", "GENERAL").uppercase().let {
            if (it in listOf("STUDY", "COLLEGE", "ROOM", "HEALTH", "GENERAL")) it else "GENERAL"
        }
        repository.addHabit(
            HabitEntity(
                title = title,
                category = category,
                daysOfWeekCsv = daysCsv,
                isAlternateDay = isAlt,
                anchorDate = todayStr
            )
        )
        val freqLabel = if (isAlt) "Alternate Days" else if (daysCsv == "1,2,3,4,5,6,7") "Daily" else "Custom Days"
        val chip = "Created Habit: $title ($freqLabel)"
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { "Habit added to Focus." },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun handleToggleHabitTodayAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val today = ZonedDateTime.now(istZone).toLocalDate()
        val query = params.optString("habitQuery", "").trim()
        val completed = params.optBoolean("completed", true)
        val habits = repository.allHabits.first().filter { !it.isArchived }
        val match = habits.firstOrNull { it.title.equals(query, ignoreCase = true) }
            ?: habits.firstOrNull { it.title.contains(query, ignoreCase = true) || query.contains(it.title, ignoreCase = true) }

        if (match == null) {
            return JarvisTurnResponse(
                assistantText = "I couldn't find an active habit matching \"$query\".",
                providerBadge = providerBadge
            )
        }
        val isBonus = completed && !isHabitDueOn(match, today)
        repository.setHabitCompletedForDate(match.id, today.toString(), completed, isBonus)
        val chip = if (completed) "Completed Habit: ${match.title}" else "Unchecked Habit: ${match.title}"
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { chip },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun handleLogTimeBlockAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val nowIst = ZonedDateTime.now(istZone)
        val todayStr = nowIst.toLocalDate().toString()
        val dateStr = params.optString("date", "").ifBlank { todayStr }
        val note = params.optString("note", "").trim()

        val rawCategoryName = params.optString("categoryName", "").trim()
        val rawImpactType = params.optString("impactType", "").trim()
        val rawBucket = params.optString("bucket", "").trim().uppercase()

        val existingCategories = repository.getAllTimeCategoriesDirect()
        val fallbackCategoryName = when {
            rawCategoryName.isNotBlank() -> rawCategoryName
            rawBucket == "SKILLS" -> "Skills"
            rawBucket == "ROOM" -> "Room"
            rawBucket == "TIMEPASS" -> "Timepass"
            rawImpactType.equals(TimeImpactType.SLEEP.key, ignoreCase = true) -> "Night Sleep"
            rawImpactType.equals(TimeImpactType.RECHARGE.key, ignoreCase = true) -> "YouTube / Media"
            rawImpactType.equals(TimeImpactType.ESSENTIAL.key, ignoreCase = true) -> "Room"
            rawImpactType.equals(TimeImpactType.LEAK.key, ignoreCase = true) -> "Timepass"
            else -> "Self-Study"
        }

        val matchedCategory = existingCategories.firstOrNull {
            it.name.equals(fallbackCategoryName, ignoreCase = true)
        }

        val inferredImpactType = TimeImpactType.fromKey(rawImpactType)
            ?: matchedCategory?.let { TimeImpactType.fromKey(it.impactType) }
            ?: run {
                val lower = fallbackCategoryName.lowercase()
                when {
                    rawBucket == "TIMEPASS" || lower.contains("timepass") || lower.contains("reel") || lower.contains("scroll") || lower.contains("waste") || lower.contains("drift") ->
                        TimeImpactType.LEAK
                    lower.contains("sleep") || lower.contains("nap") ->
                        TimeImpactType.SLEEP
                    lower.contains("youtube") || lower.contains("media") || lower.contains("walk") || lower.contains("relax") ||
                        lower.contains("entertainment") || lower.contains("movie") || lower.contains("series") || lower.contains("music") || lower.contains("podcast") ->
                        TimeImpactType.RECHARGE
                    rawBucket == "ROOM" || lower.contains("cook") || lower.contains("meal") || lower.contains("lunch") ||
                        lower.contains("dinner") || lower.contains("breakfast") || lower.contains("commute") ||
                        lower.contains("market") || lower.contains("room") || lower.contains("friend") || lower.contains("family") ->
                        TimeImpactType.ESSENTIAL
                    else -> TimeImpactType.PRODUCTIVE
                }
            }

        val finalCategoryName = if (matchedCategory != null) {
            matchedCategory.name
        } else {
            val existingForImpact = existingCategories.firstOrNull {
                !it.isHidden &&
                    it.isDefault &&
                    it.impactType.equals(inferredImpactType.key, ignoreCase = true)
            } ?: existingCategories.firstOrNull {
                !it.isHidden &&
                    it.impactType.equals(inferredImpactType.key, ignoreCase = true)
            }
            existingForImpact?.name ?: when (inferredImpactType) {
                TimeImpactType.PRODUCTIVE -> "Self-Study"
                TimeImpactType.ESSENTIAL -> "Room"
                TimeImpactType.RECHARGE -> "YouTube / Media"
                TimeImpactType.SLEEP -> "Night Sleep"
                TimeImpactType.LEAK -> "Timepass"
            }
        }

        val finalTitle = params.optString("title", "").trim().ifBlank { finalCategoryName }
        val requestedOvernight = params.optBoolean("isOvernight", false)

        val nowMin = (nowIst.hour * 60 + nowIst.minute).coerceIn(15, 1440)
        val hasExplicitStartEnd = params.has("startMinute") && params.has("endMinute") &&
            params.optInt("startMinute", -1) in 0..1439 &&
            params.optInt("endMinute", -1) in 0..1440 &&
            params.optInt("startMinute", -1) != params.optInt("endMinute", -1)

        val startMin: Int
        val endMin: Int
        val finalOvernight: Boolean
        if (hasExplicitStartEnd) {
            val s = params.optInt("startMinute").coerceIn(0, 1439)
            val e = params.optInt("endMinute").coerceIn(0, 1440)
            if (s > e) {
                startMin = s
                endMin = e
                finalOvernight = true
            } else {
                startMin = s
                endMin = e
                finalOvernight = false
            }
        } else {
            val defaultDur = if (inferredImpactType == TimeImpactType.SLEEP) 420 else 60
            val duration = params.optInt("durationMinutes", defaultDur).coerceIn(5, 960)
            val isSleepOvernightCandidate = requestedOvernight ||
                (inferredImpactType == TimeImpactType.SLEEP && finalCategoryName.equals("Night Sleep", ignoreCase = true))
            if (isSleepOvernightCandidate) {
                endMin = if (nowMin in 240..720) nowMin else 420
                val rawStart = endMin - duration
                if (rawStart < 0) {
                    startMin = (1440 + rawStart).coerceIn(0, 1439)
                    finalOvernight = true
                } else {
                    startMin = rawStart
                    finalOvernight = false
                }
            } else {
                endMin = nowMin
                val rawStart = endMin - duration
                if (rawStart < 0) {
                    startMin = 0
                } else {
                    startMin = rawStart
                }
                finalOvernight = false
            }
        }

        val minsLogged = FocusLogic.computeDurationMinutes(startMin, endMin, finalOvernight).coerceAtLeast(1)
        val legacyBucket = FocusLogic.legacyBucketFor(finalCategoryName, inferredImpactType)

        repository.addTimeBlock(
            TimeBlockEntity(
                date = dateStr,
                startMinute = startMin,
                endMinute = endMin,
                title = finalTitle,
                bucket = legacyBucket,
                categoryName = finalCategoryName,
                impactType = inferredImpactType.key,
                isOvernight = finalOvernight,
                durationMinutes = minsLogged,
                note = note
            )
        )
        val durLabel = if (minsLogged >= 60) {
            val h = minsLogged / 60
            val m = minsLogged % 60
            if (m == 0) "${h}h" else "${h}h ${m}m"
        } else "${minsLogged}m"
        val overnightTag = if (finalOvernight) " • Overnight" else ""
        val chip = "Logged $durLabel • $finalTitle ($finalCategoryName$overnightTag)"
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { "Logged $durLabel of $finalTitle under $finalCategoryName." },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun handleSaveMemoryAction(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val category = params.optString("category", "PREFERENCE").uppercase()
        val content = params.optString("content", "").trim()
        if (content.isBlank()) {
            return JarvisTurnResponse("Nothing to save to memory.", providerBadge)
        }
        repository.addJarvisMemory(category, content)
        val chip = "Remembered [$category]: $content"
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { "Got it, I've saved that to my memory." },
            providerBadge = providerBadge,
            confirmationChip = chip
        )
    }

    private suspend fun handleDeleteMemoryRequest(
        params: JSONObject,
        assistantNote: String,
        providerBadge: String?
    ): JarvisTurnResponse {
        val id = params.optLong("id", -1L)
        val keyword = params.optString("keyword", "").trim()
        val memories = repository.getAllJarvisMemoriesDirect()
        val matches = when {
            id > 0L -> memories.filter { it.id == id }
            keyword.isNotBlank() -> memories.filter {
                it.content.contains(keyword, ignoreCase = true) ||
                    it.category.contains(keyword, ignoreCase = true)
            }
            else -> emptyList()
        }
        if (matches.isEmpty()) {
            return JarvisTurnResponse(
                assistantText = "I couldn't find any saved memory matching that.",
                providerBadge = providerBadge
            )
        }
        val preview = matches.take(2).joinToString("; ") { "\"${it.content}\"" }
        val pending = PendingJarvisAction(
            id = UUID.randomUUID().toString(),
            action = "delete_memory",
            title = "Delete Saved Memory?",
            summary = "Remove ${matches.size} memory item(s): $preview",
            paramsJson = params.toString()
        )
        return JarvisTurnResponse(
            assistantText = assistantNote.ifBlank { "Confirm below if you want me to delete this memory." },
            providerBadge = providerBadge,
            pendingAction = pending
        )
    }

    // --- HELPERS ---
    private suspend fun findSubjectMatch(query: String, semesterId: Long) =
        repository.allSubjects.first()
            .filter { it.semesterId == semesterId }
            .let { subs ->
                val cleanQuery = query.trim()
                if (cleanQuery.isEmpty()) return@let null
                // 1. Exact code or exact name match (case-insensitive)
                subs.firstOrNull {
                    it.code.equals(cleanQuery, ignoreCase = true) ||
                        it.name.equals(cleanQuery, ignoreCase = true)
                }
                    // 2. Word-boundary subject code match inside query
                    ?: subs.firstOrNull { sub ->
                        val code = sub.code.trim()
                        code.isNotEmpty() && Regex("\\b${Regex.escape(code)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleanQuery)
                    }
                    // 3. Name contains query (avoid 1-2 char accidental hits)
                    ?: (if (cleanQuery.length >= 3) {
                        subs.firstOrNull { it.name.contains(cleanQuery, ignoreCase = true) }
                    } else null)
                    // 4. Query contains full subject name (min 4 chars)
                    ?: subs.firstOrNull { sub ->
                        val name = sub.name.trim()
                        name.length >= 4 && cleanQuery.contains(name, ignoreCase = true)
                    }
            }

    private fun normalizeAttendanceStatus(raw: String): String = when (raw.trim().lowercase()) {
        "present", "attended", "p" -> "attended"
        "absent", "bunk", "bunked", "a" -> "bunked"
        "cancelled", "canceled", "cancelled_by_faculty", "cancel" -> "cancelled_by_faculty"
        "off", "holiday", "college_off" -> "college_off"
        else -> "attended"
    }

    private fun prettyStatus(status: String): String = when (status) {
        "attended" -> "Present"
        "bunked" -> "Bunked"
        "cancelled_by_faculty" -> "Cancelled"
        "college_off" -> "College Off"
        else -> status
    }

    private fun isHabitDueOn(habit: HabitEntity, date: LocalDate): Boolean {
        if (habit.isAlternateDay) {
            val anchor = parseDateSafe(habit.anchorDate, date)
            val diff = java.time.temporal.ChronoUnit.DAYS.between(anchor, date)
            return diff >= 0 && diff % 2L == 0L
        }
        val days = habit.daysOfWeekCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        return date.dayOfWeek.value in days
    }

    private fun parseDateSafe(raw: String, fallback: LocalDate): LocalDate = try {
        LocalDate.parse(raw.trim())
    } catch (_: Exception) {
        fallback
    }

    private fun parseTimeSafe(raw: String): LocalTime? {
        val normalized = raw.trim()
            .replace(Regex("\\s+"), " ")
            .uppercase(java.util.Locale.ENGLISH)
        if (normalized.isEmpty()) return null

        val formatters = listOf(
            DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("H:mm", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("HH:mm:ss", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("H:mm:ss", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("h:mma", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("h a", java.util.Locale.ENGLISH),
            DateTimeFormatter.ofPattern("ha", java.util.Locale.ENGLISH)
        )
        for (formatter in formatters) {
            val parsed = runCatching { LocalTime.parse(normalized, formatter) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun formatFallbackReadSummary(action: String, jsonPayload: String): String {
        return try {
            val obj = JSONObject(jsonPayload)
            when (action) {
                "get_attendance_summary" -> "Overall Attendance: ${obj.optString("overallPercent")}% (${obj.optInt("overallAttended")}/${obj.optInt("overallConducted")})."
                "get_today_schedule" -> {
                    val classes = obj.optJSONArray("classes")
                    if (classes == null || classes.length() == 0) "No classes scheduled for ${obj.optString("date")}."
                    else "${classes.length()} class(es) scheduled on ${obj.optString("date")}."
                }
                "get_time_audit" -> {
                    val logged = obj.optInt("totalLoggedMinutes")
                    val days = obj.optInt("rangeDays", 1)
                    val isRoutineOnly = obj.optBoolean("isRoutineOnly", false)
                    val pctLabel = when {
                        !obj.isNull("productivePercent") -> "${obj.optInt("productivePercent")}% productive"
                        isRoutineOnly -> "Routine Only"
                        else -> "No discretionary blocks yet"
                    }
                    "Logged ${logged}m over the last $days day(s) ($pctLabel; Sleep ${obj.optInt("sleepMinutes")}m, Essential ${obj.optInt("essentialMinutes")}m)."
                }
                else -> "Fetched latest data from Caliper."
            }
        } catch (_: Exception) {
            "Fetched latest data from Caliper."
        }
    }
}
