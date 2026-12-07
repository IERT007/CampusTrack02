package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.DataStoreManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
                NotificationHelper.createNotificationChannels(context)
                NotificationHelper.scheduleDailyMorningBriefing(context)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val ds = DataStoreManager(context)
                        if (ds.getEodReminderEnabledDirect()) {
                            NotificationHelper.scheduleDailyEodCheckIn(context, ds.getEodReminderTimeDirect())
                        }
                    } catch (_: Exception) {
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
