package com.example.jarvis

import android.content.Context
import android.speech.tts.TextToSpeech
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
    fun speak(text: String, profile: JarvisVoiceProfile)
    fun stop()
    fun release()
}

/**
 * Native Android TextToSpeech engine tailored for Project Jarvis:
 * - Jarvis British (`en-GB`): prefers British English male voice with calm cadence (pitch 0.88, rate 1.05)
 * - Indian (`hi-IN` / `en-IN`): clean Indian voice for Hindi & Romanized Hinglish
 * - Auto-Switch (Default): selects Indian voice for Devanagari/Hinglish and Jarvis British for pure English
 * - Strips Markdown syntax before speaking so replies sound natural.
 */
class JarvisVoiceEngine(context: Context) : JarvisSpeechSynthesizer {

    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private var pendingUtterance: Pair<String, JarvisVoiceProfile>? = null

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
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
                pendingUtterance?.let { (text, profile) ->
                    pendingUtterance = null
                    speakInternal(text, profile)
                }
            }
        }
    }

    override fun speak(text: String, profile: JarvisVoiceProfile) {
        val cleaned = stripMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        if (!isReady) {
            pendingUtterance = cleaned to profile
            return
        }
        speakInternal(cleaned, profile)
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

    private fun speakInternal(cleanedText: String, profile: JarvisVoiceProfile) {
        val engine = tts ?: return
        val resolvedProfile = when (profile) {
            JarvisVoiceProfile.JARVIS_BRITISH -> JarvisVoiceProfile.JARVIS_BRITISH
            JarvisVoiceProfile.INDIAN -> JarvisVoiceProfile.INDIAN
            JarvisVoiceProfile.AUTO_SWITCH -> {
                if (looksLikeHindiOrHinglish(cleanedText)) JarvisVoiceProfile.INDIAN
                else JarvisVoiceProfile.JARVIS_BRITISH
            }
        }

        try {
            when (resolvedProfile) {
                JarvisVoiceProfile.JARVIS_BRITISH -> {
                    val ukLocale = Locale.UK
                    engine.language = ukLocale
                    pickPreferredVoice(engine, ukLocale, preferMale = true)?.let { engine.voice = it }
                    engine.setPitch(0.88f)
                    engine.setSpeechRate(1.05f)
                }
                JarvisVoiceProfile.INDIAN, JarvisVoiceProfile.AUTO_SWITCH -> {
                    val hasDevanagari = cleanedText.any { it in '\u0900'..'\u097F' }
                    val targetLocale = if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
                    val langRes = engine.setLanguage(targetLocale)
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.language = Locale("en", "IN")
                    }
                    pickPreferredVoice(engine, targetLocale, preferMale = false)?.let { engine.voice = it }
                    engine.setPitch(1.0f)
                    engine.setSpeechRate(1.02f)
                }
            }
            engine.speak(
                cleanedText.take(900),
                TextToSpeech.QUEUE_FLUSH,
                null,
                "jarvis_${System.currentTimeMillis()}"
            )
        } catch (_: Exception) {
            _isSpeaking.value = false
        }
    }

    private fun pickPreferredVoice(engine: TextToSpeech, locale: Locale, preferMale: Boolean): Voice? {
        val voices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val matching = voices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true) &&
                it.locale.country.equals(locale.country, ignoreCase = true) &&
                !it.isNetworkConnectionRequired
        }.ifEmpty {
            voices.filter { it.locale.language.equals(locale.language, ignoreCase = true) }
        }
        if (matching.isEmpty()) return null
        if (preferMale) {
            val maleHint = matching.firstOrNull { v ->
                val name = v.name.lowercase()
                name.contains("male") || name.contains("gbd") || name.contains("gbb") || name.contains("rjs") || name.contains("daniel")
            }
            if (maleHint != null) return maleHint
        }
        return matching.firstOrNull()
    }

    companion object {
        private val HINGLISH_TOKENS = setOf(
            "aaj", "kal", "kya", "hai", "hain", "ho", "kar", "karo", "karna", "kiya",
            "mera", "meri", "mere", "tum", "aap", "batao", "bata", "kitna", "kitne",
            "nahi", "nhi", "haan", "han", "abhi", "subah", "shaam", "raat", "baje",
            "bhai", "yaar", "padhai", "chutti", "sab", "saari", "pehle", "baad",
            "theek", "thik", "chalo", "hogaya", "hoga", "raha", "rahi", "mein", "se"
        )

        fun looksLikeHindiOrHinglish(text: String): Boolean {
            if (text.any { it in '\u0900'..'\u097F' }) return true
            val words = text.lowercase()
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
