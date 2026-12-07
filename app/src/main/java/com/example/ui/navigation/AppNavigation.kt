package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * CALIPER OS v2.2.0 — 4-Tab Primary Navigation Engine
 * 1. Today — Daily schedule, Unified Focus strip, Exam Day mode, Daily Time Pulse.
 * 2. Safe-Zone — Statutory 75% telemetry, 2-column Bento grid, bunk simulator.
 * 3. Focus — Recurring Habits, To-Do & History, and 24-Hour Time Audit.
 * 4. Audit — Interactive monthly calendar, test performance, holidays & medical leave.
 */
enum class AppTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    TODAY(
        title = "Today",
        selectedIcon = Icons.Default.Today,
        unselectedIcon = Icons.Default.CalendarToday,
        testTag = "nav_tab_today"
    ),
    SAFE_ZONE(
        title = "Safe-Zone",
        selectedIcon = Icons.Default.Shield,
        unselectedIcon = Icons.Default.Security,
        testTag = "nav_tab_safe_zone"
    ),
    FOCUS(
        title = "Focus",
        selectedIcon = Icons.Default.TrackChanges,
        unselectedIcon = Icons.Default.CenterFocusStrong,
        testTag = "nav_tab_focus"
    ),
    AUDIT(
        title = "Audit",
        selectedIcon = Icons.Default.Analytics,
        unselectedIcon = Icons.Default.Insights,
        testTag = "nav_tab_audit"
    )
}
