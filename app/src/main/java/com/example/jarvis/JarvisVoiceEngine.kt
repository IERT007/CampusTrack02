package com.example.jarvis

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Modular Voice Synthesis Interface so Android TextToSpeech can be cleanly swapped
 * for neural/cloud TTS in future Caliper releases without changing UI or ViewModel callers.
 */
interface JarvisSpeechSynthesizer {
    val isSpeaking: StateFlow<Boolean>
    fun speak(text: String, profile: JarvisVoiceProfile, persona: AssistantPersona = AssistantPersona.JARVIS)
    fun stop()
    fun release()
}

private data class PendingSpeech(
    val text: String,
    val profile: JarvisVoiceProfile,
    val persona: AssistantPersona
)

/**
 * Native Android TextToSpeech engine tailored for Dual Persona (Jarvis Male & Friday Female):
 * - Strictly routes JARVIS to male voices (pitch 0.85f, rate 1.03f; falls back to pitch 0.78f if no male voice installed)
 * - Strictly routes FRIDAY to natural female voices (pitch 1.04f, rate 1.04f)
 * - Supports Accent Profiles: Auto-Switch (en-GB for English, hi-IN/en-IN for Hindi/Hinglish), Jarvis British, Indian
 * - Strips Markdown syntax before speaking so replies sound natural.
 */
class JarvisVoiceEngine(context: Context) : JarvisSpeechSynthesizer {

    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var pendingUtterance: PendingSpeech? = null

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                    }
                })
                pendingUtterance?.let { pending ->
                    pendingUtterance = null
                    speakInternal(pending.text, pending.profile, pending.persona)
                }
            }
        }
    }

    override fun speak(text: String, profile: JarvisVoiceProfile, persona: AssistantPersona) {
        val cleaned = stripMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        if (!isReady) {
            pendingUtterance = PendingSpeech(cleaned, profile, persona)
            return
        }
        speakInternal(cleaned, profile, persona)
    }

    override fun stop() {
        pendingUtterance = null
        try {
            tts?.stop()
        } catch (_: Exception) {}
        _isSpeaking.value = false
    }

    override fun release() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        isReady = false
    }

    private fun speakInternal(
        cleanedText: String,
        profile: JarvisVoiceProfile,
        persona: AssistantPersona
    ) {
        val engine = tts ?: return
        val resolvedAccent = when (profile) {
            JarvisVoiceProfile.JARVIS_BRITISH -> JarvisVoiceProfile.JARVIS_BRITISH
            JarvisVoiceProfile.INDIAN -> JarvisVoiceProfile.INDIAN
            JarvisVoiceProfile.AUTO_SWITCH -> {
                if (looksLikeHindiOrHinglish(cleanedText)) JarvisVoiceProfile.INDIAN
                else JarvisVoiceProfile.JARVIS_BRITISH
            }
        }

        try {
            val targetLocale = when (resolvedAccent) {
                JarvisVoiceProfile.JARVIS_BRITISH -> Locale.UK
                JarvisVoiceProfile.INDIAN, JarvisVoiceProfile.AUTO_SWITCH -> {
                    val hasDevanagari = cleanedText.any { it in '\u0900'..'\u097F' }
                    if (hasDevanagari) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
                }
            }

            val langRes = engine.setLanguage(targetLocale)
            val activeLocale = if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                val fallback = Locale.forLanguageTag("en-IN")
                engine.setLanguage(fallback)
                fallback
            } else {
                targetLocale
            }

            val (pickedVoice, matchedDesiredGender) = pickPersonaVoice(engine, activeLocale, persona)
            if (pickedVoice != null) {
                engine.voice = pickedVoice
            }

            when (persona) {
                AssistantPersona.JARVIS -> {
                    // Strict Male cadence; drop pitch to 0.78f if device lacks an installed male voice pack
                    engine.setPitch(if (matchedDesiredGender) 0.85f else 0.78f)
                    engine.setSpeechRate(1.03f)
                }
                AssistantPersona.FRIDAY -> {
                    engine.setPitch(1.04f)
                    engine.setSpeechRate(1.04f)
                }
            }

            engine.speak(
                cleanedText.take(900),
                TextToSpeech.QUEUE_FLUSH,
                null,
                "assistant_${persona.key}_${System.currentTimeMillis()}"
            )
        } catch (_: Exception) {
            _isSpeaking.value = false
        }
    }

    /**
     * Strict Male vs Female voice selection over installed Android/Google TTS voices.
     * Returns Pair(selectedVoice, matchedDesiredGender).
     */
    private fun pickPersonaVoice(
        engine: TextToSpeech,
        locale: Locale,
        persona: AssistantPersona
    ): Pair<Voice?, Boolean> {
        val allVoices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (allVoices.isEmpty()) return null to false

        // Prefer offline/local voices for exact language+country, then all exact, then same language
        val exactOffline = allVoices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true) &&
                it.locale.country.equals(locale.country, ignoreCase = true) &&
                !it.isNetworkConnectionRequired
        }
        val exactAny = allVoices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true) &&
                it.locale.country.equals(locale.country, ignoreCase = true)
        }
        val langOffline = allVoices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true) &&
                !it.isNetworkConnectionRequired
        }
        val langAny = allVoices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true)
        }

        val pools = listOf(exactOffline, exactAny, langOffline, langAny)

        when (persona) {
            AssistantPersona.JARVIS -> {
                for (pool in pools) {
                    val maleVoice = pool.firstOrNull { isStrictMaleVoice(it.name) }
                    if (maleVoice != null) return maleVoice to true
                }
                // Secondary fallback: any voice in exact/lang pool that is NOT explicitly female
                val neutralFallback = exactOffline.firstOrNull { !isFemaleVoice(it.name) }
                    ?: exactAny.firstOrNull { !isFemaleVoice(it.name) }
                    ?: exactOffline.firstOrNull()
                    ?: exactAny.firstOrNull()
                return neutralFallback to false
            }

            AssistantPersona.FRIDAY -> {
                for (pool in pools) {
                    val femaleVoice = pool.firstOrNull { isFemaleVoice(it.name) && !isStrictMaleVoice(it.name) }
                    if (femaleVoice != null) return femaleVoice to true
                }
                val fallback = exactOffline.firstOrNull()
                    ?: exactAny.firstOrNull()
                    ?: langOffline.firstOrNull()
                return fallback to false
            }
        }
    }

    private fun isFemaleVoice(voiceName: String): Boolean {
        val lower = voiceName.lowercase(Locale.ROOT)
        return FEMALE_VOICE_MARKERS.any { lower.contains(it) }
    }

    private fun isStrictMaleVoice(voiceName: String): Boolean {
        val lower = voiceName.lowercase(Locale.ROOT)
        if (isFemaleVoice(lower)) return false
        return MALE_VOICE_MARKERS.any { lower.contains(it) }
    }

    companion object {
        private val MALE_VOICE_MARKERS = listOf(
            "-gbb", "-gbd", "-rjs", "-end", "-ene", "-hid", "-hie",
            "_male", "-male", "#male", "male"
        )

        private val FEMALE_VOICE_MARKERS = listOf(
            "-gba", "-gbc", "-gbg", "-ena", "-enc", "-hia", "-hic",
            "female"
        )

        private val HINGLISH_TOKENS = setOf(
            "aaj", "kal", "kya", "hai", "hain", "ho", "kar", "karo", "karna", "kiya",
            "mera", "meri", "mere", "tum", "aap", "batao", "bata", "kitna", "kitne",
            "nahi", "nhi", "haan", "han", "abhi", "subah", "shaam", "raat", "baje",
            "bhai", "yaar", "padhai", "chutti", "sab", "saari", "pehle", "baad",
            "theek", "thik", "chalo", "hogaya", "hoga", "raha", "rahi", "mein", "se"
        )

        fun looksLikeHindiOrHinglish(text: String): Boolean {
            if (text.any { it in '\u0900'..'\u097F' }) return true
            val words = text.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
            val hits = words.count { it in HINGLISH_TOKENS }
            return hits >= 2 || (words.size <= 5 && hits >= 1)
        }

        fun stripMarkdownForSpeech(raw: String): String {
            return raw
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
                .replace(Regex("^\\s{0,3}#{1,6}\\s*", RegexOption.MULTILINE), "")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("__([^_]+)__"), "$1")
                .replace(Regex("\\*([^*]+)\\*"), "$1")
                .replace(Regex("_([^_]+)_"), "$1")
                .replace(Regex("^\\s*[-*•]+\\s+", RegexOption.MULTILINE), "")
                .replace(Regex("[`*_#~|>]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
