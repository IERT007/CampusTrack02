package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.R
import com.example.jarvis.AssistantOverlayActivity
import com.example.jarvis.AssistantPersona

/**
 * Home Screen 4x1 Pill Widget for Project Jarvis & Friday (Caliper v2.4.1).
 * Uses standard Android AppWidgetProvider + XML RemoteViews (zero Glance dependency overhead).
 * - Tapping pill body opens AssistantOverlayActivity (EXTRA_AUTO_LISTEN = false)
 * - Tapping Mic button opens AssistantOverlayActivity (EXTRA_AUTO_LISTEN = true)
 * - Dynamically displays "Ask Jarvis..." or "Ask Friday..." based on saved persona.
 */
class CaliperAssistantWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            try {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx)
                val component = ComponentName(appCtx, CaliperAssistantWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                for (id in ids) {
                    updateWidget(appCtx, manager, id)
                }
            } catch (_: Exception) {}
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val personaKey = context.applicationContext
                .getSharedPreferences("caliper_settings", Context.MODE_PRIVATE)
                .getString("assistant_persona_key", AssistantPersona.JARVIS.key)
            val persona = AssistantPersona.fromKey(personaKey)

            val views = RemoteViews(context.packageName, R.layout.widget_assistant_pill)
            views.setTextViewText(R.id.widget_assistant_label, persona.widgetHint)

            val openTextIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
                action = "com.example.widget.ACTION_OPEN_ASSISTANT_TEXT"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, false)
            }
            val openTextPending = PendingIntent.getActivity(
                context,
                1001,
                openTextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_assistant_root, openTextPending)

            val openVoiceIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
                action = "com.example.widget.ACTION_OPEN_ASSISTANT_VOICE"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, true)
            }
            val openVoicePending = PendingIntent.getActivity(
                context,
                1002,
                openVoiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_assistant_mic_btn, openVoicePending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
