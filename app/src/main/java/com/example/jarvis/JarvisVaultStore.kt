package com.example.jarvis

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * STRICTLY LOCAL ON-DEVICE API VAULT FOR PROJECT JARVIS.
 *
 * Security Invariant:
 * - Stored exclusively in private local SharedPreferences ("caliper_jarvis_local_vault").
 * - Physically isolated from Room, DataStoreManager backup prefs, Silent Auto-Vault,
 *   SAF JSON Export, and Supabase Cloud Sync so API keys NEVER leave the user's device.
 */
class JarvisVaultStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<JarvisVaultState> = _state.asStateFlow()

    private val _lastError = MutableStateFlow(loadLastError())
    val lastError: StateFlow<LastAiError?> = _lastError.asStateFlow()

    fun currentState(): JarvisVaultState = _state.value

    private fun loadLastError(): LastAiError? {
        val providerName = prefs.getString(KEY_LAST_ERROR_PROVIDER, null)?.takeIf { it.isNotBlank() } ?: return null
        val rawMsg = prefs.getString(KEY_LAST_ERROR_MESSAGE, null)?.takeIf { it.isNotBlank() } ?: return null
        val codeRaw = prefs.getInt(KEY_LAST_ERROR_HTTP_CODE, -1)
        val ts = prefs.getLong(KEY_LAST_ERROR_TIMESTAMP, 0L)
        return LastAiError(
            providerName = providerName,
            httpStatusCode = codeRaw.takeIf { it > 0 },
            message = JarvisLlmClient.sanitizeErrorMessage(rawMsg),
            timestampMillis = ts
        )
    }

    fun recordLastError(error: LastAiError) {
        val sanitized = JarvisLlmClient.sanitizeErrorMessage(error.message)
        val clean = error.copy(
            providerName = error.providerName.trim().ifBlank { "AI Provider" },
            message = sanitized
        )
        prefs.edit()
            .putString(KEY_LAST_ERROR_PROVIDER, clean.providerName)
            .putInt(KEY_LAST_ERROR_HTTP_CODE, clean.httpStatusCode ?: -1)
            .putString(KEY_LAST_ERROR_MESSAGE, clean.message)
            .putLong(KEY_LAST_ERROR_TIMESTAMP, clean.timestampMillis)
            .apply()
        _lastError.value = clean
    }

    fun clearLastError() {
        prefs.edit()
            .remove(KEY_LAST_ERROR_PROVIDER)
            .remove(KEY_LAST_ERROR_HTTP_CODE)
            .remove(KEY_LAST_ERROR_MESSAGE)
            .remove(KEY_LAST_ERROR_TIMESTAMP)
            .apply()
        _lastError.value = null
    }

    private fun loadState(): JarvisVaultState {
        val providersMap = JarvisProvider.entries.associateWith { provider ->
            val key = prefs.getString("key_${provider.id}", "").orEmpty()
            val model = prefs.getString("model_${provider.id}", provider.defaultModel)
                .orEmpty()
                .ifBlank { provider.defaultModel }
            val enabled = prefs.getBoolean("enabled_${provider.id}", true)
            ProviderConfig(
                provider = provider,
                apiKey = key,
                modelId = model,
                enabled = enabled
            )
        }
        return JarvisVaultState(
            providers = providersMap,
            primaryProvider = JarvisProvider.fromId(prefs.getString(KEY_PRIMARY_PROVIDER, JarvisProvider.GEMINI.id)),
            autoFallbackEnabled = prefs.getBoolean(KEY_AUTO_FALLBACK, true),
            voiceProfile = JarvisVoiceProfile.fromKey(prefs.getString(KEY_VOICE_PROFILE, JarvisVoiceProfile.AUTO_SWITCH.key)),
            voiceReplyEnabled = prefs.getBoolean(KEY_VOICE_REPLY_ENABLED, true),
            speechLangMode = SpeechLangMode.fromKey(prefs.getString(KEY_SPEECH_LANG_MODE, SpeechLangMode.AUTO.key))
        )
    }

    fun updateProvider(
        provider: JarvisProvider,
        apiKey: String? = null,
        modelId: String? = null,
        enabled: Boolean? = null
    ) {
        val editor = prefs.edit()
        if (apiKey != null) editor.putString("key_${provider.id}", apiKey.trim())
        if (modelId != null) editor.putString("model_${provider.id}", modelId.trim().ifBlank { provider.defaultModel })
        if (enabled != null) editor.putBoolean("enabled_${provider.id}", enabled)
        editor.apply()
        _state.value = loadState()
    }

    fun setPrimaryProvider(provider: JarvisProvider) {
        prefs.edit().putString(KEY_PRIMARY_PROVIDER, provider.id).apply()
        _state.value = loadState()
    }

    fun setAutoFallbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply()
        _state.value = loadState()
    }

    fun setVoiceProfile(profile: JarvisVoiceProfile) {
        prefs.edit().putString(KEY_VOICE_PROFILE, profile.key).apply()
        _state.value = loadState()
    }

    fun setVoiceReplyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_REPLY_ENABLED, enabled).apply()
        _state.value = loadState()
    }

    fun setSpeechLangMode(mode: SpeechLangMode) {
        prefs.edit().putString(KEY_SPEECH_LANG_MODE, mode.key).apply()
        _state.value = loadState()
    }

    companion object {
        private const val PREFS_NAME = "caliper_jarvis_local_vault"
        private const val KEY_PRIMARY_PROVIDER = "primary_provider"
        private const val KEY_AUTO_FALLBACK = "auto_fallback_enabled"
        private const val KEY_VOICE_PROFILE = "voice_profile"
        private const val KEY_VOICE_REPLY_ENABLED = "voice_reply_enabled"
        private const val KEY_SPEECH_LANG_MODE = "speech_lang_mode"
        private const val KEY_LAST_ERROR_PROVIDER = "last_error_provider"
        private const val KEY_LAST_ERROR_HTTP_CODE = "last_error_http_code"
        private const val KEY_LAST_ERROR_MESSAGE = "last_error_message"
        private const val KEY_LAST_ERROR_TIMESTAMP = "last_error_timestamp"
    }
}
