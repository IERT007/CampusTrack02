package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.DataStoreManager
import com.example.data.local.AppDatabase
import com.example.domain.FocusLogic
import com.example.domain.TimeLogBucket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * EodCheckInReceiver — Daily End-of-Day Habit & Time-Log Check-In Engine (v2.3.0).
 * Queries Room DB for today's remaining scheduled habits and logged Self-Study + Skills duration,
 * posts a clean evening summary notification deep-linking to the Focus tab, and reschedules tomorrow.
 */
class EodCheckInReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.createNotificationChannels(context)
                val dataStore = DataStoreManager(context)
                val isEnabled = dataStore.getEodReminderEnabledDirect()
                val timeHHmm = dataStore.getEodReminderTimeDirect()

                if (isEnabled) {
                    val (title, body) = buildEodCheckInContent(context)
                    NotificationHelper.showEodCheckInNotification(context, title, body)
                    NotificationHelper.scheduleDailyEodCheckIn(context, timeHHmm, forceTomorrow = true)
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        suspend fun buildEodCheckInContent(context: Context): Pair<String, String> {
            val db = AppDatabase.getDatabase(context)
            val today = LocalDate.now()
            val todayStr = today.format(DateTimeFormatter.ISO_LOCAL_DATE)

            val habits = db.habitDao().getAllHabitsDirect().filter { !it.isArchived }
            val habitLogs = db.habitLogDao().getAllHabitLogsDirect().filter { it.date == todayStr }
            val timeBlocks = db.timeBlockDao().getAllTimeBlocksDirect().filter { it.date == todayStr }

            val doneIds = habitLogs.map { it.habitId }.toSet()
            var scheduledTotal = 0
            var scheduledDone = 0
            for (h in habits) {
                val anchor = FocusLogic.parseAnchorDate(h.anchorDate, today)
                if (!today.isBefore(anchor) && FocusLogic.isHabitScheduledOn(h, today)) {
                    scheduledTotal++
                    if (h.id in doneIds) scheduledDone++
                }
            }

            val remainingHabits = (scheduledTotal - scheduledDone).coerceAtLeast(0)
            val studyAndSkillsMinutes = timeBlocks
                .filter { it.bucket == TimeLogBucket.SELF_STUDY.key || it.bucket == TimeLogBucket.SKILLS.key }
                .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(0) }
            val studyLabel = FocusLogic.formatHoursDecimal(studyAndSkillsMinutes)

            val title = "Evening Focus Check-In"
            val body = when {
                scheduledTotal > 0 && remainingHabits == 0 ->
                    "All habits complete today • $studyLabel Study logged."
                remainingHabits == 1 ->
                    "1 habit left today • $studyLabel Study logged. Tap to log your evening blocks."
                remainingHabits > 1 ->
                    "$remainingHabits habits left today • $studyLabel Study logged. Tap to log your evening blocks."
                studyAndSkillsMinutes > 0 ->
                    "$studyLabel Study logged today. Tap to wrap up your evening time blocks."
                else ->
                    "0.0h Study logged today. Tap to record your evening focus blocks."
            }
            return title to body
        }
    }
}
