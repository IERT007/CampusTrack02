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
import androidx.core.content.ContextCompat
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.jarvis.AssistantPersona
import com.example.jarvis.JarvisChatMessage
import com.example.jarvis.SpeechLangMode
import com.example.ui.MainViewModel
import com.example.ui.theme.CaliperTheme
import kotlinx.coroutines.delay

/**
 * Project Jarvis & Friday — ModalBottomSheet Assistant Overlay (Caliper v2.4.1)
 *
 * Fixes bottom composer clipping behind system navigation bars & soft keyboard via:
 * - `ModalBottomSheet` with `skipPartiallyExpanded = true` and zero internal contentWindowInsets
 * - Root `Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).navigationBarsPadding().imePadding())`
 * - Scrollable `LazyColumn` with `Modifier.weight(1f).fillMaxWidth()`
 * - Starter prompt chips collapsed automatically once chat messages exist
 * - Explicit safe padding on the bottom composer row
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisOverlaySheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onOpenSettingsVault: () -> Unit,
    autoStartListening: Boolean = false
) {
    val colors = CaliperTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.stopJarvisSpeech()
            onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        scrimColor = Color.Black.copy(alpha = 0.50f),
        tonalElevation = 0.dp,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        JarvisAssistantSheetContent(
            viewModel = viewModel,
            onDismiss = onDismiss,
            onOpenSettingsVault = onOpenSettingsVault,
            autoStartListening = autoStartListening
        )
    }
}

@Composable
fun JarvisAssistantSheetContent(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onOpenSettingsVault: () -> Unit,
    autoStartListening: Boolean = false,
    autoListenRequestId: Int = 0
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors

    val persona by viewModel.assistantPersona.collectAsState()
    val vaultState by viewModel.jarvisVaultState.collectAsState()
    val messages by viewModel.jarvisMessages.collectAsState()
    val isBusy by viewModel.isJarvisBusy.collectAsState()
    val isSpeaking by viewModel.isJarvisSpeaking.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var isFinishingSpeech by remember { mutableStateOf(false) }
    var partialSpeech by remember { mutableStateOf("") }
    var preCaptureInputText by remember { mutableStateOf("") }
    var micHint by remember { mutableStateOf<String?>(null) }
    var lastHandledAutoListenKey by remember { mutableStateOf(-1) }

    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isBusy) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    var speechRecognizer by remember(context) {
        mutableStateOf(
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else null
        )
    }

    fun mergeTranscript(prefix: String, spoken: String): String {
        val cleanSpoken = spoken.trim()
        val cleanPrefix = prefix.trimEnd()
        return when {
            cleanSpoken.isEmpty() -> cleanPrefix
            cleanPrefix.isEmpty() -> cleanSpoken
            else -> "$cleanPrefix $cleanSpoken"
        }
    }

    fun recreateSpeechRecognizer() {
        val old = speechRecognizer
        speechRecognizer = null
        try {
            old?.cancel()
            old?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(context) {
        onDispose {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {}
            speechRecognizer = null
            viewModel.stopJarvisSpeech()
        }
    }

    fun cancelSpeechCapture() {
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {}
        inputText = preCaptureInputText
        isListening = false
        isFinishingSpeech = false
        partialSpeech = ""
        micHint = null
    }

    fun startSpeechCapture() {
        if (speechRecognizer == null && SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        }
        val sr = speechRecognizer
        if (sr == null) {
            micHint = "Speech recognition not available on this device."
            return
        }
        viewModel.stopJarvisSpeech()
        preCaptureInputText = inputText.trimEnd()
        partialSpeech = ""
        micHint = null
        isFinishingSpeech = false
        val langTag = vaultState.speechLangMode.localeTag
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000L)
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                isFinishingSpeech = false
                partialSpeech = ""
                micHint = null
            }
            override fun onBeginningOfSpeech() {
                isListening = true
                isFinishingSpeech = false
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isFinishingSpeech = true
            }
            override fun onError(error: Int) {
                val hadPartial = partialSpeech.isNotBlank()
                isListening = false
                isFinishingSpeech = false
                partialSpeech = ""
                when (error) {
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_AUDIO -> {
                        if (!hadPartial) inputText = preCaptureInputText
                        recreateSpeechRecognizer()
                        micHint = "Mic reset — tap mic to try again."
                    }
                    SpeechRecognizer.ERROR_NO_MATCH -> {
                        inputText = preCaptureInputText
                        micHint = "Didn't catch that — tap mic to try again."
                    }
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        inputText = preCaptureInputText
                        micHint = "No speech detected — tap mic and speak."
                    }
                    SpeechRecognizer.ERROR_CLIENT -> {
                        // Benign cancel/stop transition
                    }
                    else -> {
                        micHint = "Mic error ($error) — tap mic to try again."
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                isFinishingSpeech = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                partialSpeech = ""
                if (spoken.isNotBlank()) {
                    inputText = mergeTranscript(preCaptureInputText, spoken)
                    micHint = null
                } else {
                    micHint = "Didn't catch that — tap mic to try again."
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                if (partial.isNotBlank()) {
                    partialSpeech = partial
                    inputText = mergeTranscript(preCaptureInputText, partial)
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try {
            sr.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            isFinishingSpeech = false
            recreateSpeechRecognizer()
            micHint = "Unable to start microphone — try again."
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSpeechCapture()
        } else {
            micHint = "Microphone permission is required for voice input."
            Toast.makeText(context, "Microphone permission is required for voice input", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(autoStartListening, autoListenRequestId) {
        val triggerKey = if (autoListenRequestId > 0) autoListenRequestId else 0
        if (autoStartListening && triggerKey != lastHandledAutoListenKey) {
            lastHandledAutoListenKey = triggerKey
            delay(280)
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

    val starterPrompts = listOf(
        "Aaj ki classes?",
        "Safe bunk status",
        "Log 1h Study",
        "Weekly productive audit"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .navigationBarsPadding()
            .imePadding()
            .testTag("jarvis_overlay_sheet")
    ) {
        // Slim Drag Handle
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

        // Fixed Top Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.primaryAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (persona == AssistantPersona.FRIDAY) Icons.Rounded.GraphicEq else Icons.Rounded.AutoAwesome,
                        contentDescription = persona.displayName,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = persona.displayName,
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = if (vaultState.hasAnyConfiguredProvider) {
                            vaultState.primaryProvider.displayName
                        } else {
                            "Add API Key"
                        },
                        color = if (vaultState.hasAnyConfiguredProvider) colors.textSecondary else colors.warnAmber,
                        fontSize = 10.5.sp,
                        maxLines = 1
                    )
                }
            }

            // Compact Persona Quick-Switch Pill (Jarvis | Friday)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceVariant)
                    .border(0.5.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(2.dp)
                    .testTag("sheet_persona_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistantPersona.entries.forEach { option ->
                    val selected = persona == option
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.primaryAccent else Color.Transparent)
                            .clickable {
                                if (!selected) {
                                    CaliperSoundManager.playSnap(view)
                                    viewModel.setAssistantPersona(option)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("sheet_persona_${option.key.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option.displayName,
                            color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(2.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        CaliperHapticManager.tick(context)
                        viewModel.setJarvisVoiceReplyEnabled(!vaultState.voiceReplyEnabled)
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("jarvis_voice_reply_toggle")
                ) {
                    Icon(
                        imageVector = if (vaultState.voiceReplyEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = if (vaultState.voiceReplyEnabled) "Mute Voice Replies" else "Unmute Voice Replies",
                        tint = if (vaultState.voiceReplyEnabled) colors.primaryAccent else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            CaliperHapticManager.tick(context)
                            viewModel.clearJarvisChat()
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("jarvis_clear_chat_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear Chat",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        CaliperSoundManager.playSnap(view)
                        viewModel.stopJarvisSpeech()
                        onDismiss()
                        onOpenSettingsVault()
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("jarvis_open_vault_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = "API Vault",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = {
                        viewModel.stopJarvisSpeech()
                        onDismiss()
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("jarvis_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

        // Middle Scrollable Chat Feed (weight(1f) prevents pushing bottom composer off-screen)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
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
                                text = "${persona.displayName} • Caliper Live Assistant",
                                color = colors.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Ask about today's timetable, safe bunk margins, habits, 7-day study audit, or log a study block and add tasks. Speak or type in English, Hinglish, or Hindi.",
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceVariant)
                            .border(0.5.dp, colors.border, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.primaryAccent
                        )
                        Text(
                            text = "${persona.displayName} is thinking...",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                        TextButton(
                            onClick = { viewModel.cancelJarvisRequest() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("jarvis_cancel_request_btn")
                        ) {
                            Text(
                                text = "Stop",
                                color = colors.dangerRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Starter Prompt Chips: Shown ONLY when chat is empty so active conversations stay uncluttered
        if (messages.isEmpty()) {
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
                            .clickable(enabled = !isBusy && !isListening) {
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
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
                        text = when {
                            isFinishingSpeech -> "Finishing..."
                            partialSpeech.isNotBlank() -> partialSpeech
                            else -> "Listening (${vaultState.speechLangMode.label})..."
                        },
                        color = colors.primaryAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { cancelSpeechCapture() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("jarvis_cancel_speech_btn")
                    ) {
                        Text("Cancel", color = colors.dangerRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (!isFinishingSpeech) {
                        TextButton(
                            onClick = {
                                isFinishingSpeech = true
                                try {
                                    speechRecognizer?.stopListening()
                                } catch (_: Exception) {
                                    isListening = false
                                    isFinishingSpeech = false
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("jarvis_done_speech_btn")
                        ) {
                            Text("Done", color = colors.primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (!micHint.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceVariant)
                    .border(0.5.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable { micHint = null }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = micHint.orEmpty(),
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        HorizontalDivider(color = colors.divider, thickness = 0.5.dp)

        // Bottom Composer with explicit safe padding above gesture bar & soft keyboard
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    onValueChange = {
                        inputText = it
                        if (micHint != null) micHint = null
                    },
                    placeholder = {
                        Text(
                            text = persona.widgetHint,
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
                            if (inputText.isNotBlank() && !isBusy && !isListening) {
                                val q = inputText
                                inputText = ""
                                micHint = null
                                viewModel.sendJarvisPrompt(q)
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("jarvis_prompt_input")
                )

                // Mic Button (48dp minimum touch target)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isListening) colors.dangerRed else colors.surfaceVariant)
                        .border(0.5.dp, if (isListening) colors.dangerRed else colors.border, CircleShape)
                        .clickable(enabled = !isBusy && !isFinishingSpeech) {
                            CaliperHapticManager.tick(context)
                            if (isListening) {
                                isFinishingSpeech = true
                                try {
                                    speechRecognizer?.stopListening()
                                } catch (_: Exception) {
                                    isListening = false
                                    isFinishingSpeech = false
                                }
                            } else {
                                micHint = null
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
                        contentDescription = if (isListening) "Finish listening" else "Speak to ${persona.displayName}",
                        tint = if (isListening) colors.onPrimaryAccent else colors.primaryAccent,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Send Button (48dp minimum touch target)
                val canSend = inputText.isNotBlank() && !isBusy && !isListening
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) colors.primaryAccent
                            else colors.surfaceVariant
                        )
                        .clickable(enabled = canSend) {
                            CaliperSoundManager.playSnap(view)
                            CaliperHapticManager.tick(context)
                            val q = inputText
                            inputText = ""
                            micHint = null
                            viewModel.sendJarvisPrompt(q)
                        }
                        .testTag("jarvis_send_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send prompt",
                        tint = if (canSend) colors.onPrimaryAccent else colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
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
