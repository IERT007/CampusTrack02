package com.example.ui.screens.audit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.domain.AuditRangeOption
import com.example.jarvis.AiDeepAuditState
import com.example.jarvis.AssistantPersona
import com.example.jarvis.JarvisProvider
import com.example.jarvis.JarvisVaultState
import com.example.ui.theme.CaliperTheme

/**
 * Caliper v2.4.3 — Borderless Tonal Scientific AI Deep Audit Card.
 * Placed directly below SevenDayInsightsCard in the Audit tab.
 */
@Composable
fun AiDeepAuditCard(
    auditState: AiDeepAuditState,
    vaultState: JarvisVaultState,
    persona: AssistantPersona,
    onSelectRange: (AuditRangeOption) -> Unit,
    onRunAudit: (AuditRangeOption, JarvisProvider?) -> Unit,
    onDiscussWithAssistant: () -> Unit,
    onOpenShareReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    val context = LocalContext.current
    val view = LocalView.current

    var showProviderMenu by remember { mutableStateOf(false) }

    val configuredProviders = remember(vaultState) {
        val preferredOrder = listOf(
            JarvisProvider.GEMINI,
            JarvisProvider.NVIDIA_NIM,
            JarvisProvider.OPENROUTER,
            JarvisProvider.DEEPSEEK
        )
        preferredOrder.filter { p ->
            val cfg = vaultState.providers[p]
            cfg != null && cfg.enabled && cfg.hasKey
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceVariant)
            .border(0.5.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("ai_deep_audit_card")
    ) {
        // 1. Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.primaryAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "AI Deep Audit",
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "AI DEEP AUDIT",
                        color = colors.primaryAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Scientific zero-math pattern analysis",
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            if (auditState.providerBadge != null) {
                val badgeTint = if (auditState.wasFallback) colors.warnAmber else colors.safeGreen
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeTint.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("ai_audit_provider_badge")
                ) {
                    Text(
                        text = auditState.providerBadge,
                        color = badgeTint,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Range Switcher (Today | 7 Days | 30 Days)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AuditRangeOption.entries.forEach { range ->
                val selected = (auditState.selectedRange == range)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) colors.primaryAccent else Color.Transparent)
                        .clickable(enabled = !auditState.isLoading) {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            onSelectRange(range)
                        }
                        .padding(vertical = 8.dp)
                        .testTag("ai_audit_range_${range.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = range.label,
                        color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Action Controls: Run Audit + Re-run with Provider Chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    CaliperSoundManager.playSnap(view)
                    CaliperHapticManager.tick(context)
                    onRunAudit(auditState.selectedRange, null)
                },
                enabled = !auditState.isLoading,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .testTag("ai_audit_run_button")
            ) {
                if (auditState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.onPrimaryAccent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Auditing...",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = if (auditState.reportText == null) Icons.Default.Psychology else Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (auditState.reportText == null) {
                            "Run ${auditState.selectedRange.label} Audit"
                        } else {
                            "Re-Audit (${auditState.selectedRange.label})"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            if (configuredProviders.size > 1) {
                Box {
                    Row(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                            .clickable(enabled = !auditState.isLoading) {
                                CaliperSoundManager.playSnap(view)
                                showProviderMenu = true
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("ai_audit_rerun_provider_chip"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Re-run with",
                            color = colors.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Choose AI provider",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showProviderMenu,
                        onDismissRequest = { showProviderMenu = false },
                        containerColor = colors.surfaceVariant
                    ) {
                        configuredProviders.forEach { provider ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = provider.displayName,
                                        color = colors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (provider == auditState.usedProvider) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (provider == auditState.usedProvider) Icons.Default.Check else Icons.Default.Bolt,
                                        contentDescription = null,
                                        tint = if (provider == auditState.usedProvider) colors.primaryAccent else colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = {
                                    showProviderMenu = false
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    onRunAudit(auditState.selectedRange, provider)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Error Banner (if any)
        AnimatedVisibility(visible = auditState.errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.dangerRed.copy(alpha = 0.12f))
                    .border(0.5.dp, colors.dangerRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = auditState.errorMessage ?: "",
                    color = colors.dangerRed,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }

        // 5. Empty State Hint (before first run)
        if (auditState.reportText == null && !auditState.isLoading && auditState.errorMessage == null) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .padding(12.dp)
            ) {
                Text(
                    text = if (vaultState.hasAnyConfiguredProvider) {
                        "Aggregates exact attendance, 4-tier time balance, sleep correlations, habits & drift windows locally, then runs a low-temperature audit via your API Vault."
                    } else {
                        "Configure at least one free or personal API key in Settings → Jarvis API Vault to unlock verified AI Deep Audits."
                    },
                    color = colors.textSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp
                )
            }
        }

        // 6. Generated Audit Report Display
        AnimatedVisibility(visible = auditState.reportText != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                // Sample metadata & timestamp strip
                if (auditState.sampleMetaLine != null || auditState.generatedAtLabel != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = auditState.sampleMetaLine ?: "",
                            color = colors.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (auditState.generatedAtLabel != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = auditState.generatedAtLabel,
                                color = colors.textMuted,
                                fontSize = 9.5.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Formatted Report Body
                AiAuditFormattedBody(
                    reportText = auditState.reportText ?: ""
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Action Row: Discuss with Jarvis/Friday + Share Report
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primaryAccent.copy(alpha = 0.14f))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                onDiscussWithAssistant()
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("ai_audit_discuss_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forum,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Discuss with ${persona.displayName}",
                            color = colors.primaryAccent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(0.5.dp, colors.border, RoundedCornerShape(12.dp))
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                CaliperHapticManager.tick(context)
                                onOpenShareReport()
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("ai_audit_share_report_button"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.IosShare,
                            contentDescription = "Share Report",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Share",
                            color = colors.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiAuditFormattedBody(reportText: String) {
    val colors = CaliperTheme.colors
    val lines = remember(reportText) {
        reportText
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.forEach { rawLine ->
            val clean = rawLine.replace("**", "").trim()
            val isHeader1 = clean.startsWith("1)") || clean.startsWith("### 1") || clean.startsWith("## 1")
            val isHeader2 = clean.startsWith("2)") || clean.startsWith("### 2") || clean.startsWith("## 2")
            val isHeader3 = clean.startsWith("3)") || clean.startsWith("### 3") || clean.startsWith("## 3")

            when {
                isHeader1 || isHeader2 || isHeader3 -> {
                    val accent = when {
                        isHeader1 -> colors.primaryAccent
                        isHeader2 -> colors.warnAmber
                        else -> colors.safeGreen
                    }
                    val headerText = clean.removePrefix("###").removePrefix("##").trim()
                    if (!isHeader1) {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = headerText,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.2.sp
                    )
                }
                clean.startsWith("- ") || clean.startsWith("• ") || clean.startsWith("* ") -> {
                    val bulletBody = clean.substring(2).trim()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            color = colors.primaryAccent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = bulletBody,
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            lineHeight = 17.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    Text(
                        text = clean,
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.5.sp
                    )
                }
            }
        }
    }
}
