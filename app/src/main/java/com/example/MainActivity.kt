package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jarvis.AssistantOverlayActivity
import com.example.notification.NotificationHelper
import com.example.ui.CampusTrackRootScreen
import com.example.ui.MainViewModel
import com.example.ui.navigation.AppTab
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private val pendingDeepLinkTab = mutableStateOf<AppTab?>(null)
    private val pendingOpenSettings = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLinkIntent(intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val themePreset by viewModel.themePreset.collectAsState()
            val themeMode by viewModel.themeMode.collectAsState()
            MyApplicationTheme(
                themePresetKey = themePreset,
                themeModeKey = themeMode
            ) {
                CampusTrackRootScreen(
                    viewModel = viewModel,
                    pendingTargetTab = pendingDeepLinkTab.value,
                    onConsumeTargetTab = { pendingDeepLinkTab.value = null },
                    pendingOpenSettings = pendingOpenSettings.value,
                    onConsumeOpenSettings = { pendingOpenSettings.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val target = intent?.getStringExtra(NotificationHelper.EXTRA_TARGET_TAB)
        if (target == NotificationHelper.TARGET_TAB_FOCUS) {
            pendingDeepLinkTab.value = AppTab.FOCUS
            intent.removeExtra(NotificationHelper.EXTRA_TARGET_TAB)
        }
        if (intent?.getBooleanExtra(AssistantOverlayActivity.EXTRA_OPEN_SETTINGS, false) == true) {
            pendingOpenSettings.value = true
            intent.removeExtra(AssistantOverlayActivity.EXTRA_OPEN_SETTINGS)
        }
    }
}
