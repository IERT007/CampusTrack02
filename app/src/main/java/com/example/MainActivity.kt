package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CampusTrackRootScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val themePreset by viewModel.themePreset.collectAsState()
            val themeMode by viewModel.themeMode.collectAsState()
            MyApplicationTheme(
                themePresetKey = themePreset,
                themeModeKey = themeMode
            ) {
                CampusTrackRootScreen(viewModel = viewModel)
            }
        }
    }
}
