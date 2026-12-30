package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.DataStoreManager
import com.example.data.local.AppDatabase
import com.example.domain.FocusLogic
import com.example.domain.TimeImpactType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * EodCheckInReceiver — Daily End-of-Day Habit & Time-Log Check-In Engine (v2.3.0).
 * Queries Room DB for today's remaining scheduled habits and logged productive duration,
 * posts a clean evening summary notification deep-linking to the Focus tab, and reschedules tomorrow.
 */
class EodCheckInReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8_000L) {
                    NotificationHelper.createNotificationChannels(appContext)
                    val dataStore = DataStoreManager(appContext)
                    val isEnabled = dataStore.getEodReminderEnabledDirect()
                    val timeHHmm = dataStore.getEodReminderTimeDirect()

                    if (isEnabled) {
                        val (title, body) = buildEodCheckInContent(appContext)
                        NotificationHelper.showEodCheckInNotification(appContext, title, body)
                        NotificationHelper.scheduleDailyEodCheckIn(appContext, timeHHmm, forceTomorrow = true)
                    }
                }
            } catch (_: TimeoutCancellationException) {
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
            val productiveMinutes = timeBlocks
                .filter { FocusLogic.resolveImpactType(it) == TimeImpactType.PRODUCTIVE }
                .sumOf { FocusLogic.resolveDurationMinutes(it) }
            val studyLabel = FocusLogic.formatHoursDecimal(productiveMinutes)

            val title = "Evening Focus Check-In"
            val body = when {
                scheduledTotal > 0 && remainingHabits == 0 ->
                    "All habits complete today • $studyLabel Productive logged."
                remainingHabits == 1 ->
                    "1 habit left today • $studyLabel Productive logged. Tap to log your evening blocks."
                remainingHabits > 1 ->
                    "$remainingHabits habits left today • $studyLabel Productive logged. Tap to log your evening blocks."
                productiveMinutes > 0 ->
                    "$studyLabel Productive logged today. Tap to wrap up your evening time blocks."
                else ->
                    "0.0h Productive logged today. Tap to record your evening focus blocks."
            }
            return title to body
        }
    }
}
