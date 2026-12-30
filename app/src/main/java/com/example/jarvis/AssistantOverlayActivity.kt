package com.example.jarvis

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.MainActivity
import com.example.ui.MainViewModel
import com.example.ui.screens.jarvis.JarvisAssistantSheetContent
import com.example.ui.theme.CaliperTheme
import com.example.ui.theme.MyApplicationTheme

/**
 * Lightweight Translucent Overlay Activity for summoning Jarvis / Friday anywhere on the device
 * (Home Screen Widget, Quick Settings Tile, App Shortcut, or Default Digital Assistant).
 *
 * Finishes cleanly on backdrop tap, Back press, or Close without launching the full Caliper UI.
 */
class AssistantOverlayActivity : ComponentActivity() {

    private val autoListenState = mutableStateOf(false)
    private val autoListenRequestId = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val listen = shouldAutoListen(intent)
        autoListenState.value = listen
        if (listen) autoListenRequestId.value += 1

        setContent {
            val viewModel: MainViewModel = viewModel()
            val themePreset by viewModel.themePreset.collectAsState()
            val themeMode by viewModel.themeMode.collectAsState()

            MyApplicationTheme(
                themePresetKey = themePreset,
                themeModeKey = themeMode
            ) {
                val colors = CaliperTheme.colors

                BackHandler {
                    viewModel.stopJarvisSpeech()
                    finish()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.50f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                viewModel.stopJarvisSpeech()
                                finish()
                            }
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { /* consume clicks inside sheet */ }
                            ),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        color = colors.surface,
                        contentColor = colors.textPrimary,
                        tonalElevation = 0.dp,
                        shadowElevation = 16.dp,
                        border = BorderStroke(0.5.dp, colors.border)
                    ) {
                        JarvisAssistantSheetContent(
                            viewModel = viewModel,
                            autoStartListening = autoListenState.value,
                            autoListenRequestId = autoListenRequestId.value,
                            onDismiss = {
                                viewModel.stopJarvisSpeech()
                                finish()
                            },
                            onOpenSettingsVault = {
                                val settingsIntent = Intent(this@AssistantOverlayActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    putExtra(EXTRA_OPEN_SETTINGS, true)
                                }
                                startActivity(settingsIntent)
                                finish()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val listen = shouldAutoListen(intent)
        autoListenState.value = listen
        if (listen) autoListenRequestId.value += 1
    }

    private fun shouldAutoListen(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getBooleanExtra(EXTRA_AUTO_LISTEN, false)) return true
        return intent.action == Intent.ACTION_VOICE_COMMAND || intent.action == Intent.ACTION_ASSIST
    }

    companion object {
        const val EXTRA_AUTO_LISTEN = "com.example.jarvis.EXTRA_AUTO_LISTEN"
        const val EXTRA_OPEN_SETTINGS = "com.example.jarvis.EXTRA_OPEN_SETTINGS"
    }
}
