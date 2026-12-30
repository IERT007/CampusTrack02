package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.DataStoreManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * AlarmReceiver — Handles BOOT_COMPLETED rescheduling (Morning Briefing + End-of-Day Check-In)
 * and delegates broadcast intents into ScheduleAlarmReceiver / PreLectureReceiver / EodCheckInReceiver.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return

        when (action) {
            NotificationHelper.ACTION_MORNING_BRIEFING -> {
                val forwardIntent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
                    this.action = NotificationHelper.ACTION_MORNING_BRIEFING
                }
                context.sendBroadcast(forwardIntent)
            }

            NotificationHelper.ACTION_EOD_CHECKIN -> {
                val forwardIntent = Intent(context, EodCheckInReceiver::class.java).apply {
                    this.action = NotificationHelper.ACTION_EOD_CHECKIN
                }
                context.sendBroadcast(forwardIntent)
            }

            NotificationHelper.ACTION_PRE_LECTURE -> {
                val subjectName = intent.getStringExtra("subjectName") ?: "Upcoming Lecture"
                val roomNo = intent.getStringExtra("roomNo") ?: "Room"
                val startTime = intent.getStringExtra("startTime") ?: intent.getStringExtra("time") ?: "Soon"
                val endTime = intent.getStringExtra("endTime") ?: ""
                NotificationHelper.showPreLectureHeadsUp(context, subjectName, roomNo, startTime, endTime)
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                val appContext = context.applicationContext
                NotificationHelper.createNotificationChannels(appContext)
                NotificationHelper.scheduleDailyMorningBriefing(appContext)
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        withTimeout(8_000L) {
                            val ds = DataStoreManager(appContext)
                            if (ds.getEodReminderEnabledDirect()) {
                                NotificationHelper.scheduleDailyEodCheckIn(appContext, ds.getEodReminderTimeDirect())
                            }
                        }
                    } catch (_: TimeoutCancellationException) {
                    } catch (_: Exception) {
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
