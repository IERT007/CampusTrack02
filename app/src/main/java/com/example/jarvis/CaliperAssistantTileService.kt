package com.example.jarvis

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings Tile ("Caliper Assistant") for 1-tap voice invocation from the shade.
 * Handles Android 14+ (API 34+) properly using startActivityAndCollapse(PendingIntent)
 * with FLAG_IMMUTABLE and FLAG_ACTIVITY_NEW_TASK, falling back on older APIs.
 */
class CaliperAssistantTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            val personaKey = applicationContext
                .getSharedPreferences("caliper_settings", MODE_PRIVATE)
                .getString("assistant_persona_key", AssistantPersona.JARVIS.key)
            val persona = AssistantPersona.fromKey(personaKey)
            tile.label = persona.displayName
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Voice Assistant"
            }
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, AssistantOverlayActivity::class.java).apply {
            action = "com.example.jarvis.ACTION_QS_TILE_VOICE"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, true)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                2001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
