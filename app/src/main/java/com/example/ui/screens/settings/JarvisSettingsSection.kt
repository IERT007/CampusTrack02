package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.JarvisMemoryEntity
import com.example.jarvis.AssistantPersona
import com.example.jarvis.JarvisProvider
import com.example.jarvis.JarvisVoiceProfile
import com.example.jarvis.LastAiError
import com.example.jarvis.ProviderConfig
import com.example.jarvis.ProviderTestStatus
import com.example.ui.MainViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.CaliperTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Clean ColorOS Grouped Settings Section: "Jarvis AI & API Vault"
 * - On-device only API keys (Gemini, OpenRouter, NVIDIA NIM, DeepSeek) — NEVER synced or exported
 * - Primary Provider selector & Auto-Fallback toggle
 * - Jarvis Voice Profile selector (Auto-Switch / Jarvis British / Indian)
 * - Jarvis Memory Manager (inspect, add, edit, delete persistent Room memories)
 */
@Composable
fun JarvisSettingsSection(
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val colors = CaliperTheme.colors
    val persona by viewModel.assistantPersona.collectAsState()
    val vaultState by viewModel.jarvisVaultState.collectAsState()
    val testStatuses by viewModel.jarvisProviderTestStatus.collectAsState()
    val memories by viewModel.jarvisMemories.collectAsState()
    val lastAiError by viewModel.lastAiError.collectAsState()

    var expandedProvider by remember { mutableStateOf<JarvisProvider?>(JarvisProvider.GEMINI) }
    var showMemoryManager by remember { mutableStateOf(false) }

    SettingsSectionHeader("JARVIS & FRIDAY AI VAULT", Icons.Rounded.AutoAwesome, colors.primaryAccent)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_jarvis_vault_card")
    ) {
        // Security Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.safeGreen.copy(alpha = 0.10f))
                .border(0.5.dp, colors.safeGreen.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = colors.safeGreen,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "API keys stay strictly on this device and are excluded from Cloud Sync, Auto-Vault, and JSON exports.",
                color = colors.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Dual AI Persona Switcher (Jarvis Male | Friday Female)
        Text(
            text = "ASSISTANT PERSONA",
            color = colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .padding(4.dp)
                .testTag("settings_persona_selector"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistantPersona.entries.forEach { option ->
                val isSelected = persona == option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.primaryAccent else Color.Transparent)
                        .clickable { viewModel.setAssistantPersona(option) }
                        .padding(vertical = 9.dp)
                        .testTag("settings_persona_${option.key.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (option == AssistantPersona.JARVIS) "Jarvis (Male)" else "Friday (Female)",
                        color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Shared API Vault, Room DB tools, and memories • Widget updates automatically",
            color = colors.textMuted,
            fontSize = 10.5.sp
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Primary Provider Selector
        Text(
            text = "PRIMARY AI PROVIDER",
            color = colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            JarvisProvider.entries.forEach { provider ->
                val isPrimary = vaultState.primaryProvider == provider
                val hasKey = vaultState.providers[provider]?.hasKey == true
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isPrimary) colors.primaryAccent else colors.surfaceVariant)
                        .border(
                            0.5.dp,
                            if (isPrimary) colors.primaryAccent else colors.border,
                            RoundedCornerShape(11.dp)
                        )
                        .clickable {
                            viewModel.setJarvisPrimaryProvider(provider)
                            expandedProvider = provider
                        }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("jarvis_primary_${provider.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when (provider) {
                                JarvisProvider.NVIDIA_NIM -> "NVIDIA"
                                else -> provider.displayName
                            },
                            color = if (isPrimary) colors.onPrimaryAccent else colors.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        hasKey && isPrimary -> colors.onPrimaryAccent
                                        hasKey -> colors.safeGreen
                                        else -> colors.textMuted.copy(alpha = 0.4f)
                                    }
                                )
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Auto-Fallback Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Multi-API Auto-Fallback",
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Automatically retry next enabled provider on HTTP 429, 5xx, or timeout",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = vaultState.autoFallbackEnabled,
                onCheckedChange = { viewModel.setJarvisAutoFallback(it) },
                modifier = Modifier.testTag("jarvis_autofallback_switch")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // 4 Configurable Provider Rows
        Text(
            text = "PROVIDER API KEYS & MODELS",
            color = colors.textSecondary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            JarvisProvider.entries.forEach { provider ->
                val cfg = vaultState.providers[provider] ?: ProviderConfig(provider)
                val status = testStatuses[provider]
                JarvisProviderConfigCard(
                    config = cfg,
                    isExpanded = expandedProvider == provider,
                    isPrimary = vaultState.primaryProvider == provider,
                    testStatus = status,
                    onToggleExpand = {
                        expandedProvider = if (expandedProvider == provider) null else provider
                    },
                    onKeyChange = { viewModel.updateJarvisProvider(provider, apiKey = it) },
                    onModelChange = { viewModel.updateJarvisProvider(provider, modelId = it) },
                    onEnabledChange = { viewModel.updateJarvisProvider(provider, enabled = it) },
                    onTest = { viewModel.testJarvisProvider(provider) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        LastAiErrorDiagnosticsCard(
            lastError = lastAiError,
            onClear = { viewModel.clearLastAiError() }
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Voice Profile & Accent Selector + Test Voice + System TTS Voices helper
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VOICE ACCENT & PLAYBACK",
                color = colors.textSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            TextButton(
                onClick = { viewModel.testAssistantVoice() },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.testTag("settings_test_voice_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Test Voice", color = colors.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            JarvisVoiceProfile.entries.forEach { profile ->
                val isSelected = vaultState.voiceProfile == profile
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.primaryAccent else Color.Transparent)
                        .clickable { viewModel.setJarvisVoiceProfile(profile) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("jarvis_voice_${profile.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = profile.label,
                        color = if (isSelected) colors.onPrimaryAccent else colors.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = vaultState.voiceProfile.subtitle,
            color = colors.textMuted,
            fontSize = 11.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Subtle Helper Button: Open Phone TTS Voices
        OutlinedButton(
            onClick = {
                val ttsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(ttsIntent)
                } catch (_: Exception) {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "Open Settings → Text-to-speech output to install voices", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            border = BorderStroke(0.5.dp, colors.border),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colors.surfaceVariant,
                contentColor = colors.textPrimary
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_phone_tts_voices_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.RecordVoiceOver,
                contentDescription = null,
                tint = colors.primaryAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Open Phone TTS Voices",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Jarvis Memory Manager Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant)
                .border(0.5.dp, colors.border, RoundedCornerShape(14.dp))
                .clickable { showMemoryManager = true }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("open_jarvis_memory_manager_btn"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primaryAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Jarvis Memory Manager",
                        color = colors.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${memories.size} saved preference, goal & routine record${if (memories.size == 1) "" else "s"}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Manage memories",
                tint = colors.textSecondary
            )
        }
    }

    if (showMemoryManager) {
        JarvisMemoryManagerDialog(
            memories = memories,
            onDismiss = { showMemoryManager = false },
            onAdd = { cat, content -> viewModel.addJarvisMemory(cat, content) },
            onUpdate = { viewModel.updateJarvisMemory(it) },
            onDelete = { viewModel.deleteJarvisMemory(it) }
        )
    }
}

@Composable
private fun LastAiErrorDiagnosticsCard(
    lastError: LastAiError?,
    onClear: () -> Unit
) {
    val colors = CaliperTheme.colors
    var expanded by remember(lastError?.timestampMillis) { mutableStateOf(false) }

    val formattedTime = remember(lastError?.timestampMillis) {
        val ts = lastError?.timestampMillis ?: 0L
        if (ts > 0L) {
            runCatching {
                Instant.ofEpochMilli(ts)
                    .atZone(ZoneId.of("Asia/Kolkata"))
                    .format(DateTimeFormatter.ofPattern("dd MMM, hh:mm:ss a", Locale.ENGLISH)) + " IST"
            }.getOrDefault("")
        } else ""
    }

    val accentColor = if (lastError != null) colors.dangerRed else colors.textMuted

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (lastError != null) colors.dangerRed.copy(alpha = 0.08f)
                else colors.surfaceVariant
            )
            .border(
                width = 0.5.dp,
                color = if (lastError != null) colors.dangerRed.copy(alpha = 0.35f) else colors.border,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("jarvis_last_error_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = lastError != null) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (lastError != null) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (lastError != null) {
                            "Last AI Error • ${lastError.providerName}"
                        } else {
                            "Last AI Error • None"
                        },
                        color = if (lastError != null) colors.textPrimary else colors.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (lastError != null && formattedTime.isNotBlank()) {
                        Text(
                            text = formattedTime,
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            if (lastError != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (lastError.httpStatusCode != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.dangerRed.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "HTTP ${lastError.httpStatusCode}",
                                color = colors.dangerRed,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse error" else "Expand error",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded && lastError != null) {
            if (lastError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = colors.dangerRed.copy(alpha = 0.22f), thickness = 0.5.dp)
                    Text(
                        text = lastError.message.take(240),
                        color = colors.textPrimary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                expanded = false
                                onClear()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("jarvis_last_error_clear_btn")
                        ) {
                            Text(
                                text = "Clear",
                                color = colors.dangerRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JarvisProviderConfigCard(
    config: ProviderConfig,
    isExpanded: Boolean,
    isPrimary: Boolean,
    testStatus: ProviderTestStatus?,
    onToggleExpand: () -> Unit,
    onKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onTest: () -> Unit
) {
    val colors = CaliperTheme.colors
    var keyInput by remember(config.provider, config.apiKey) { mutableStateOf(config.apiKey) }
    var modelInput by remember(config.provider, config.modelId) { mutableStateOf(config.modelId) }
    var keyVisible by remember { mutableStateOf(false) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface,
        focusedBorderColor = colors.primaryAccent,
        unfocusedBorderColor = colors.border,
        focusedLabelColor = colors.primaryAccent,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.primaryAccent
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceVariant)
            .border(
                width = if (isPrimary) 1.dp else 0.5.dp,
                color = if (isPrimary) colors.primaryAccent.copy(alpha = 0.65f) else colors.border,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleExpand() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = config.provider.displayName,
                        color = colors.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isPrimary) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("PRIMARY", color = colors.primaryAccent, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    !config.enabled -> colors.offSlate.copy(alpha = 0.16f)
                                    config.hasKey -> colors.safeGreen.copy(alpha = 0.14f)
                                    else -> colors.warnAmber.copy(alpha = 0.14f)
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = when {
                                !config.enabled -> "OFF"
                                config.hasKey -> "KEY SAVED"
                                else -> "NO KEY"
                            },
                            color = when {
                                !config.enabled -> colors.textMuted
                                config.hasKey -> colors.safeGreen
                                else -> colors.warnAmber
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = config.effectiveModel,
                    color = colors.textSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            }

            Icon(
                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "Toggle provider settings",
                tint = colors.textSecondary
            )
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = {
                        keyInput = it
                        onKeyChange(it)
                    },
                    label = { Text("${config.provider.displayName} API Key", fontSize = 11.sp) },
                    singleLine = true,
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (keyVisible) "Hide key" else "Show key",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jarvis_key_input_${config.provider.id}")
                )

                OutlinedTextField(
                    value = modelInput,
                    onValueChange = {
                        modelInput = it
                        onModelChange(it)
                    },
                    label = { Text("Model ID", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jarvis_model_input_${config.provider.id}")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = onEnabledChange,
                            modifier = Modifier.testTag("jarvis_enable_${config.provider.id}")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (config.enabled) "Enabled" else "Disabled",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = onTest,
                        enabled = testStatus?.isTesting != true,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = colors.onPrimaryAccent
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("jarvis_test_${config.provider.id}")
                    ) {
                        if (testStatus?.isTesting == true) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimaryAccent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Test", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (testStatus != null && testStatus.message.isNotBlank()) {
                    val statusColor = when (testStatus.success) {
                        true -> colors.safeGreen
                        false -> colors.dangerRed
                        null -> colors.textSecondary
                    }
                    Text(
                        text = testStatus.message,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun JarvisMemoryManagerDialog(
    memories: List<JarvisMemoryEntity>,
    onDismiss: () -> Unit,
    onAdd: (category: String, content: String) -> Unit,
    onUpdate: (JarvisMemoryEntity) -> Unit,
    onDelete: (Long) -> Unit
) {
    val colors = CaliperTheme.colors
    val categories = listOf("PREFERENCE", "GOAL", "ROUTINE", "ACADEMIC")

    var editingMemory by remember { mutableStateOf<JarvisMemoryEntity?>(null) }
    var selectedCategory by remember { mutableStateOf("PREFERENCE") }
    var contentInput by remember { mutableStateOf("") }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedContainerColor = colors.surfaceVariant,
        unfocusedContainerColor = colors.surfaceVariant,
        focusedBorderColor = colors.primaryAccent,
        unfocusedBorderColor = colors.border,
        focusedLabelColor = colors.primaryAccent,
        unfocusedLabelColor = colors.textSecondary,
        cursorColor = colors.primaryAccent
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .widthIn(max = 560.dp)
                .testTag("jarvis_memory_manager_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.5.dp, colors.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, tint = colors.primaryAccent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Jarvis Memory Manager", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("Persistent context synced in Schema v2 backups", color = colors.textSecondary, fontSize = 11.sp)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Add / Edit Composer
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceVariant,
                    border = BorderStroke(0.5.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (editingMemory == null) "ADD NEW MEMORY" else "EDIT MEMORY #${editingMemory?.id}",
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categories.forEach { cat ->
                                val active = selectedCategory == cat
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) colors.primaryAccent else colors.surface)
                                        .border(0.5.dp, if (active) colors.primaryAccent else colors.border, RoundedCornerShape(8.dp))
                                        .clickable { selectedCategory = cat }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = cat.take(4),
                                        color = if (active) colors.onPrimaryAccent else colors.textSecondary,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = contentInput,
                            onValueChange = { contentInput = it },
                            label = { Text("e.g. Prefer studying Thermodynamics at night", fontSize = 11.sp) },
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp),
                            colors = textFieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("jarvis_memory_content_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (editingMemory != null) {
                                OutlinedButton(
                                    onClick = {
                                        editingMemory = null
                                        contentInput = ""
                                    },
                                    border = BorderStroke(0.5.dp, colors.border),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancel Edit", color = colors.textSecondary, fontSize = 12.sp)
                                }
                            }
                            Button(
                                onClick = {
                                    val trimmed = contentInput.trim()
                                    if (trimmed.isNotBlank()) {
                                        val editing = editingMemory
                                        if (editing != null) {
                                            onUpdate(editing.copy(category = selectedCategory, content = trimmed))
                                            editingMemory = null
                                        } else {
                                            onAdd(selectedCategory, trimmed)
                                        }
                                        contentInput = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryAccent,
                                    contentColor = colors.onPrimaryAccent
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("jarvis_memory_save_btn")
                            ) {
                                Text(
                                    text = if (editingMemory == null) "Save Memory" else "Update Memory",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Saved Memories List
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (memories.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No memories saved yet. Add one above or tell Jarvis to remember something.",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(memories, key = { it.id }) { mem ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceVariant,
                                border = BorderStroke(0.5.dp, colors.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = mem.category,
                                                color = colors.primaryAccent,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = mem.content,
                                            color = colors.textPrimary,
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            editingMemory = mem
                                            selectedCategory = mem.category
                                            contentInput = mem.content
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit memory", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onDelete(mem.id) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory", tint = colors.dangerRed, modifier = Modifier.size(17.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceVariant,
                        contentColor = colors.textPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
