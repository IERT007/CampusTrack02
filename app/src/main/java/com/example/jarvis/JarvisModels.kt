package com.example.jarvis

/**
 * Dual AI Persona sharing the same API Vault, Room DB tools, and persistent jarvis_memories.
 */
enum class AssistantPersona(
    val key: String,
    val displayName: String,
    val widgetHint: String,
    val testGreeting: String,
    val indianGreeting: String
) {
    JARVIS(
        key = "JARVIS",
        displayName = "Jarvis",
        widgetHint = "Ask Jarvis...",
        testGreeting = "Jarvis online, all systems nominal.",
        indianGreeting = "Jarvis online hai. Aaj ki saari classes aur tasks ready hain."
    ),
    FRIDAY(
        key = "FRIDAY",
        displayName = "Friday",
        widgetHint = "Ask Friday...",
        testGreeting = "Friday online, ready when you are.",
        indianGreeting = "Friday online hai. Batao aaj kya plan hai?"
    );

    companion object {
        fun fromKey(key: String?): AssistantPersona {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: JARVIS
        }
    }
}

/**
 * Supported LLM API providers for Project Jarvis & Friday.
 * All keys are stored exclusively on-device in local private preferences and NEVER synced or exported.
 */
enum class JarvisProvider(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val endpointHint: String
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        defaultModel = "gemini-2.5-flash",
        endpointHint = "generativelanguage.googleapis.com"
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultModel = "meta-llama/llama-3.3-70b-instruct:free",
        endpointHint = "openrouter.ai/api/v1"
    ),
    NVIDIA_NIM(
        id = "nvidia_nim",
        displayName = "NVIDIA NIM",
        defaultModel = "meta/llama-3.3-70b-instruct",
        endpointHint = "integrate.api.nvidia.com/v1"
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek",
        defaultModel = "deepseek-chat",
        endpointHint = "api.deepseek.com/v1"
    );

    companion object {
        fun fromId(id: String?): JarvisProvider {
            return entries.firstOrNull { it.id == id } ?: GEMINI
        }
    }
}

enum class JarvisVoiceProfile(
    val key: String,
    val label: String,
    val subtitle: String
) {
    AUTO_SWITCH(
        key = "auto_switch",
        label = "Auto-Switch",
        subtitle = "en-GB for English • hi-IN/en-IN for Hindi/Hinglish"
    ),
    JARVIS_BRITISH(
        key = "jarvis_british",
        label = "Jarvis British",
        subtitle = "British English male cadence (en-GB, calm pitch)"
    ),
    INDIAN(
        key = "indian",
        label = "Indian",
        subtitle = "Natural Indian accent for Hindi & Hinglish"
    );

    companion object {
        fun fromKey(key: String?): JarvisVoiceProfile {
            return entries.firstOrNull { it.key == key } ?: AUTO_SWITCH
        }
    }
}

enum class SpeechLangMode(
    val key: String,
    val label: String,
    val localeTag: String
) {
    AUTO("auto", "Auto", "en-IN"),
    HI("hi", "HI", "hi-IN"),
    EN("en", "EN", "en-IN");

    companion object {
        fun fromKey(key: String?): SpeechLangMode {
            return entries.firstOrNull { it.key == key } ?: AUTO
        }
    }
}

data class ProviderConfig(
    val provider: JarvisProvider,
    val apiKey: String = "",
    val modelId: String = provider.defaultModel,
    val enabled: Boolean = true
) {
    val hasKey: Boolean get() = apiKey.isNotBlank()
    val effectiveModel: String get() = modelId.trim().ifBlank { provider.defaultModel }
}

data class JarvisVaultState(
    val providers: Map<JarvisProvider, ProviderConfig> = JarvisProvider.entries.associateWith {
        ProviderConfig(provider = it)
    },
    val primaryProvider: JarvisProvider = JarvisProvider.GEMINI,
    val autoFallbackEnabled: Boolean = true,
    val voiceProfile: JarvisVoiceProfile = JarvisVoiceProfile.AUTO_SWITCH,
    val voiceReplyEnabled: Boolean = true,
    val speechLangMode: SpeechLangMode = SpeechLangMode.AUTO
) {
    val hasAnyConfiguredProvider: Boolean
        get() = providers.values.any { it.enabled && it.hasKey }
}

data class JarvisLlmMessage(
    val role: String, // "user" or "assistant"
    val content: String
)

data class LastAiError(
    val providerName: String,
    val httpStatusCode: Int? = null,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class JarvisLlmResult(
    val success: Boolean,
    val content: String,
    val usedProvider: JarvisProvider? = null,
    val wasFallback: Boolean = false,
    val errorMessage: String? = null,
    val httpStatusCode: Int? = null,
    val lastError: LastAiError? = null
) {
    val providerBadge: String?
        get() = usedProvider?.let { prov ->
            if (wasFallback) "Fallback: ${prov.displayName}" else prov.displayName
        }
}

data class PendingJarvisAction(
    val id: String,
    val action: String,
    val title: String,
    val summary: String,
    val paramsJson: String
)

data class JarvisChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val providerBadge: String? = null,
    val confirmationChip: String? = null,
    val pendingAction: PendingJarvisAction? = null,
    val actionOutcome: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class ProviderTestStatus(
    val isTesting: Boolean = false,
    val success: Boolean? = null,
    val message: String = ""
)

data class AiDeepAuditState(
    val selectedRange: com.example.domain.AuditRangeOption = com.example.domain.AuditRangeOption.LAST_7_DAYS,
    val isLoading: Boolean = false,
    val reportText: String? = null,
    val providerBadge: String? = null,
    val usedProvider: JarvisProvider? = null,
    val wasFallback: Boolean = false,
    val errorMessage: String? = null,
    val generatedAtLabel: String? = null,
    val periodLabel: String? = null,
    val sampleMetaLine: String? = null,
    val snapshotJson: String? = null
)

