package com.example.ui.screens.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.jarvis.JarvisChatMessage
import com.example.jarvis.SpeechLangMode
import com.example.ui.MainViewModel
import com.example.ui.theme.CaliperTheme

/**
 * Project Jarvis — In-App Voice & Text Overlay Sheet (Caliper v2.4.0)
 * 100% opaque theme-aware ColorOS modal container in both Light and Dark modes.
 */
@Composable
fun JarvisOverlaySheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onOpenSettingsVault: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val vaultState by viewModel.jarvisVaultState.collectAsState()
    val messages by viewModel.jarvisMessages.collectAsState()
    val isBusy by viewModel.isJarvisBusy.collectAsState()
    val isSpeaking by viewModel.isJarvisSpeaking.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }

    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isBusy) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // Native Android SpeechRecognizer lifecycle
    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {}
            viewModel.stopJarvisSpeech()
        }
    }

    fun startSpeechCapture() {
        val sr = speechRecognizer
        if (sr == null) {
            Toast.makeText(context, "Speech recognition not available on this device", Toast.LENGTH_SHORT).show()
            return
        }
        viewModel.stopJarvisSpeech()
        val langTag = vaultState.speechLangMode.localeTag
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                partialSpeech = ""
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListening = false
            }
            override fun onError(error: Int) {
                isListening = false
                partialSpeech = ""
                if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_NO_MATCH) {
                    Toast.makeText(context, "Mic error ($error). Try again.", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                partialSpeech = ""
                if (spoken.isNotBlank()) {
                    inputText = ""
                    viewModel.sendJarvisPrompt(spoken)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) partialSpeech = partial
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try {
            sr.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            Toast.makeText(context, "Unable to start microphone", Toast.LENGTH_SHORT).show()
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSpeechCapture()
        } else {
            Toast.makeText(context, "Microphone permission is required for Jarvis voice input", Toast.LENGTH_SHORT).show()
        }
    }

    val starterPrompts = listOf(
        "Aaj ki classes?",
        "Safe bunk status",
        "Log 1h Study",
        "Weekly productive audit"
    )

    Dialog(
        onDismissRequest = {
            viewModel.stopJarvisSpeech()
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.50f))
                .imePadding()
                .systemBarsPadding(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .fillMaxHeight(0.88f)
                    .testTag("jarvis_overlay_sheet"),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = colors.surface,
                tonalElevation = 0.dp,
                shadowElevation = 16.dp,
                border = BorderStroke(0.5.dp, colors.border)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Drag Handle Indicator
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(colors.border)
                        )
                    }

                    // Top Header Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.primaryAccent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Jarvis",
                                    tint = colors.primaryAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Jarvis",
                                    color = colors.textPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (vaultState.hasAnyConfiguredProvider) {
                                        "${vaultState.primaryProvider.displayName}${if (vaultState.autoFallbackEnabled) " • Auto-Fallback" else ""}"
                                    } else {
                                        "API Key Required • Tap Settings"
                                    },
                                    color = if (vaultState.hasAnyConfiguredProvider) colors.textSecondary else colors.warnAmber,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Voice Reply Mute/Unmute Toggle
                            IconButton(
                                onClick = {
                                    CaliperHapticManager.tick(context)
                                    viewModel.setJarvisVoiceReplyEnabled(!vaultState.voiceReplyEnabled)
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("jarvis_voice_reply_toggle")
                            ) {
                                Icon(
                                    imageVector = if (vaultState.voiceReplyEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                    contentDescription = if (vaultState.voiceReplyEnabled) "Mute Voice Replies" else "Unmute Voice Replies",
                                    tint = if (vaultState.voiceReplyEnabled) colors.primaryAccent else colors.textMuted,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            // Clear Chat
                            if (messages.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        CaliperHapticManager.tick(context)
                                        viewModel.clearJarvisChat()
                                    },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("jarvis_clear_chat_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = "Clear Chat",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

                            // Vault Settings Shortcut
                            IconButton(
                                onClick = {
                                    CaliperSoundManager.playSnap(view)
                                    viewModel.stopJarvisSpeech()
                                    onDismiss()
                                    onOpenSettingsVault()
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("jarvis_open_vault_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = "Jarvis API Vault",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    viewModel.stopJarvisSpeech()
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("jarvis_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close Jarvis",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

                    // Scrollable Conversation Feed
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (messages.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = colors.surfaceVariant,
                                    border = BorderStroke(0.5.dp, colors.border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Live Caliper Assistant",
                                            color = colors.textPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Ask about today's timetable, safe bunk margins, habits, 7-day study audit, or tell me to log a study block, add a task, or remember a goal. Speak or type in English, Hinglish, or Hindi.",
                                            color = colors.textSecondary,
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp
                                        )
                                        if (!vaultState.hasAnyConfiguredProvider) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Button(
                                                onClick = {
                                                    onDismiss()
                                                    onOpenSettingsVault()
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = colors.primaryAccent,
                                                    contentColor = colors.onPrimaryAccent
                                                ),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.testTag("jarvis_setup_key_cta")
                                            ) {
                                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Add API Key in Settings", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        items(messages, key = { it.id }) { msg ->
                            JarvisMessageBubble(
                                message = msg,
                                isSpeaking = isSpeaking,
                                onSpeak = { viewModel.speakJarvisReply(msg.text) },
                                onStopSpeech = { viewModel.stopJarvisSpeech() },
                                onConfirmAction = { viewModel.confirmJarvisAction(msg.id) },
                                onCancelAction = { viewModel.cancelJarvisAction(msg.id) }
                            )
                        }

                        if (isBusy) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.surfaceVariant)
                                        .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.primaryAccent
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Jarvis is thinking...",
                                        color = colors.textSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    // Quick Starter Prompt Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        starterPrompts.forEach { prompt ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceVariant)
                                    .border(0.5.dp, colors.border, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isBusy) {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        viewModel.sendJarvisPrompt(prompt)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = prompt,
                                    color = colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Active Voice Capture Banner
                    if (isListening) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                .border(0.5.dp, colors.primaryAccent, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = colors.primaryAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = partialSpeech.ifBlank { "Listening (${vaultState.speechLangMode.label})..." },
                                    color = colors.primaryAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2
                                )
                            }
                            TextButton(
                                onClick = {
                                    speechRecognizer?.stopListening()
                                    isListening = false
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Stop", color = colors.dangerRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

                    // Bottom Composer (Language Pill + Text Input + Mic + Send)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Compact Auto / HI / EN Speech Language Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Mic:",
                                    color = colors.textMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SpeechLangMode.entries.forEach { mode ->
                                    val selected = vaultState.speechLangMode == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) colors.primaryAccent else colors.surfaceVariant)
                                            .border(
                                                0.5.dp,
                                                if (selected) colors.primaryAccent else colors.border,
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { viewModel.setJarvisSpeechLangMode(mode) }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                            .testTag("jarvis_lang_${mode.key}")
                                    ) {
                                        Text(
                                            text = mode.label,
                                            color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            if (isSpeaking) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.dangerRed.copy(alpha = 0.12f))
                                        .clickable { viewModel.stopJarvisSpeech() }
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.StopCircle,
                                        contentDescription = "Stop speaking",
                                        tint = colors.dangerRed,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop Voice", color = colors.dangerRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = {
                                    Text(
                                        text = "Ask Jarvis anything...",
                                        color = colors.textMuted,
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = false,
                                maxLines = 3,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedContainerColor = colors.surfaceVariant,
                                    unfocusedContainerColor = colors.surfaceVariant,
                                    focusedBorderColor = colors.primaryAccent,
                                    unfocusedBorderColor = colors.border,
                                    cursorColor = colors.primaryAccent
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (inputText.isNotBlank() && !isBusy) {
                                            val q = inputText
                                            inputText = ""
                                            viewModel.sendJarvisPrompt(q)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("jarvis_prompt_input")
                            )

                            // Mic Button
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (isListening) colors.dangerRed else colors.surfaceVariant)
                                    .border(0.5.dp, if (isListening) colors.dangerRed else colors.border, CircleShape)
                                    .clickable(enabled = !isBusy) {
                                        CaliperHapticManager.tick(context)
                                        if (isListening) {
                                            speechRecognizer?.stopListening()
                                            isListening = false
                                        } else {
                                            val hasPerm = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (hasPerm) {
                                                startSpeechCapture()
                                            } else {
                                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                    }
                                    .testTag("jarvis_mic_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = if (isListening) "Stop listening" else "Speak to Jarvis",
                                    tint = if (isListening) colors.onPrimaryAccent else colors.primaryAccent,
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            // Send Button
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (inputText.isNotBlank() && !isBusy) colors.primaryAccent
                                        else colors.surfaceVariant
                                    )
                                    .clickable(enabled = inputText.isNotBlank() && !isBusy) {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        val q = inputText
                                        inputText = ""
                                        viewModel.sendJarvisPrompt(q)
                                    }
                                    .testTag("jarvis_send_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send prompt",
                                    tint = if (inputText.isNotBlank() && !isBusy) colors.onPrimaryAccent else colors.textMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JarvisMessageBubble(
    message: JarvisChatMessage,
    isSpeaking: Boolean,
    onSpeak: () -> Unit,
    onStopSpeech: () -> Unit,
    onConfirmAction: () -> Unit,
    onCancelAction: () -> Unit
) {
    val colors = CaliperTheme.colors

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else 18.dp
            ),
            color = when {
                message.isUser -> colors.primaryAccent
                message.isError -> colors.dangerRed.copy(alpha = 0.12f)
                else -> colors.surfaceVariant
            },
            border = if (message.isUser) null else BorderStroke(
                0.5.dp,
                if (message.isError) colors.dangerRed.copy(alpha = 0.45f) else colors.border
            ),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = message.text,
                    color = when {
                        message.isUser -> colors.onPrimaryAccent
                        message.isError -> colors.dangerRed
                        else -> colors.textPrimary
                    },
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )

                // Safe-write confirmation chip
                if (!message.confirmationChip.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.safeGreen.copy(alpha = 0.14f))
                            .border(0.5.dp, colors.safeGreen.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.safeGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = message.confirmationChip,
                            color = colors.safeGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Destructive / Bulk Overwrite inline Confirm / Cancel card
                message.pendingAction?.let { pending ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surface,
                        border = BorderStroke(0.5.dp, colors.warnAmber.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.warnAmber,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = pending.title,
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = pending.summary,
                                color = colors.textSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onCancelAction,
                                    border = BorderStroke(0.5.dp, colors.border),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("jarvis_cancel_action_btn")
                                ) {
                                    Text("Cancel", color = colors.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = onConfirmAction,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.warnAmber,
                                        contentColor = colors.onPrimaryAccent
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("jarvis_confirm_action_btn")
                                ) {
                                    Text("Confirm", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Cancelled or non-success action outcome tag
                if (!message.actionOutcome.isNullOrBlank()) {
                    Text(
                        text = message.actionOutcome,
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Provider Badge + Speak Button underneath Jarvis replies
        if (!message.isUser) {
            Row(
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!message.providerBadge.isNullOrBlank()) {
                    Text(
                        text = message.providerBadge,
                        color = colors.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (!message.isError) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Read reply aloud",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable {
                                if (isSpeaking) onStopSpeech() else onSpeak()
                            }
                    )
                }
            }
        }
    }
}
