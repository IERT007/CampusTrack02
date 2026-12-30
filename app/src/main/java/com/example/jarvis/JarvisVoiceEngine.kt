package com.example.jarvis

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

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
 * - Sentence-chunked queuing (no 900-char cutoff) for continuous smooth playback
 * - Transient ducking AudioFocus management (API 24+ compatible)
 * - Smart quality-first offline voice ranking with cached locale/voice/pitch/rate (zero thrashing)
 * - Strict Markdown, think-tag, URL, and symbol sanitization with natural punctuation pauses
 * - Thread-safe lifecycle guards preventing delayed OnInitListener resurrection after release()
 */
class JarvisVoiceEngine(context: Context) : JarvisSpeechSynthesizer {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val stateLock = Any()
    private val batchCounter = AtomicLong(0L)

    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady: Boolean = false
    @Volatile
    private var isReleased: Boolean = false
    @Volatile
    private var pendingUtterance: PendingSpeech? = null

    @Volatile
    private var activeBatchId: Long = -1L
    @Volatile
    private var finalUtteranceId: String? = null

    private var appliedLocaleTag: String? = null
    private var appliedVoiceName: String? = null
    private var appliedPitch: Float? = null
    private var appliedRate: Float? = null

    private var audioFocusRequest: AudioFocusRequest? = null
    private val legacyAudioFocusListener = AudioManager.OnAudioFocusChangeListener { }

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        var createdEngine: TextToSpeech? = null
        createdEngine = TextToSpeech(appContext) { status ->
            val pendingToSpeak: PendingSpeech?
            synchronized(stateLock) {
                if (isReleased) {
                    try {
                        createdEngine?.shutdown()
                    } catch (_: Exception) {}
                    return@TextToSpeech
                }
                if (status != TextToSpeech.SUCCESS) {
                    isReady = false
                    pendingUtterance = null
                    return@TextToSpeech
                }
                val engine = createdEngine ?: tts ?: return@TextToSpeech
                tts = engine
                isReady = true
                configureAudioAttributes(engine)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (isCurrentBatchUtterance(utteranceId)) {
                            _isSpeaking.value = true
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        val isFinal = synchronized(stateLock) {
                            utteranceId != null && utteranceId == finalUtteranceId
                        }
                        if (isFinal) {
                            _isSpeaking.value = false
                            abandonAudioFocus()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handleUtteranceError(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        handleUtteranceError(utteranceId)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        val isCurrent = synchronized(stateLock) {
                            utteranceId != null && isCurrentBatchUtterance(utteranceId)
                        }
                        if (isCurrent) {
                            _isSpeaking.value = false
                            abandonAudioFocus()
                        }
                    }
                })
                pendingToSpeak = pendingUtterance
                pendingUtterance = null
            }
            if (pendingToSpeak != null) {
                speakInternal(pendingToSpeak.text, pendingToSpeak.profile, pendingToSpeak.persona)
            }
        }
        synchronized(stateLock) {
            if (!isReleased) {
                tts = createdEngine
            } else {
                try {
                    createdEngine.shutdown()
                } catch (_: Exception) {}
            }
        }
    }

    private fun isCurrentBatchUtterance(utteranceId: String?): Boolean {
        if (utteranceId == null) return false
        val prefix = "assistant_b${activeBatchId}_"
        return activeBatchId > 0L && utteranceId.startsWith(prefix)
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val shouldClear = synchronized(stateLock) {
            utteranceId == null || isCurrentBatchUtterance(utteranceId)
        }
        if (shouldClear) {
            _isSpeaking.value = false
            abandonAudioFocus()
        }
    }

    private fun configureAudioAttributes(engine: TextToSpeech) {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            engine.setAudioAttributes(attrs)
        } catch (_: Exception) {}
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(legacyAudioFocusListener)
                    .build()
                    .also { audioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    legacyAudioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {}
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(legacyAudioFocusListener)
            }
        } catch (_: Exception) {}
    }

    override fun speak(text: String, profile: JarvisVoiceProfile, persona: AssistantPersona) {
        val cleaned = stripMarkdownForSpeech(text)
        if (cleaned.isBlank()) return
        synchronized(stateLock) {
            if (isReleased) return
            if (!isReady) {
                pendingUtterance = PendingSpeech(cleaned, profile, persona)
                return
            }
        }
        speakInternal(cleaned, profile, persona)
    }

    override fun stop() {
        val engineToStop: TextToSpeech?
        synchronized(stateLock) {
            pendingUtterance = null
            activeBatchId = -1L
            finalUtteranceId = null
            engineToStop = tts
        }
        try {
            engineToStop?.stop()
        } catch (_: Exception) {}
        _isSpeaking.value = false
        abandonAudioFocus()
    }

    override fun release() {
        val engineToShutdown: TextToSpeech?
        synchronized(stateLock) {
            isReleased = true
            isReady = false
            pendingUtterance = null
            activeBatchId = -1L
            finalUtteranceId = null
            appliedLocaleTag = null
            appliedVoiceName = null
            appliedPitch = null
            appliedRate = null
            engineToShutdown = tts
            tts = null
        }
        try {
            engineToShutdown?.stop()
        } catch (_: Exception) {}
        try {
            engineToShutdown?.shutdown()
        } catch (_: Exception) {}
        _isSpeaking.value = false
        abandonAudioFocus()
    }

    private fun speakInternal(
        cleanedText: String,
        profile: JarvisVoiceProfile,
        persona: AssistantPersona
    ) {
        val chunks = splitIntoSpeechChunks(cleanedText, MAX_CHUNK_CHARS)
        if (chunks.isEmpty()) return

        val resolvedAccent = when (profile) {
            JarvisVoiceProfile.JARVIS_BRITISH -> JarvisVoiceProfile.JARVIS_BRITISH
            JarvisVoiceProfile.INDIAN -> JarvisVoiceProfile.INDIAN
            JarvisVoiceProfile.AUTO_SWITCH -> {
                if (looksLikeHindiOrHinglish(cleanedText)) JarvisVoiceProfile.INDIAN
                else JarvisVoiceProfile.JARVIS_BRITISH
            }
        }

        val targetLocale = when (resolvedAccent) {
            JarvisVoiceProfile.JARVIS_BRITISH -> Locale.UK
            JarvisVoiceProfile.INDIAN, JarvisVoiceProfile.AUTO_SWITCH -> {
                val hasDevanagari = cleanedText.any { it in '\u0900'..'\u097F' }
                if (hasDevanagari) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
            }
        }

        synchronized(stateLock) {
            if (isReleased || !isReady) return
            val engine = tts ?: return

            try {
                val (pickedVoice, matchedDesiredGender) = pickPersonaVoice(engine, targetLocale, persona)
                if (pickedVoice != null) {
                    if (pickedVoice.name != appliedVoiceName) {
                        engine.voice = pickedVoice
                        appliedVoiceName = pickedVoice.name
                        appliedLocaleTag = pickedVoice.locale.toLanguageTag()
                    }
                } else {
                    val targetTag = targetLocale.toLanguageTag()
                    if (targetTag != appliedLocaleTag) {
                        val langRes = engine.setLanguage(targetLocale)
                        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                            val fallback = Locale.forLanguageTag("en-IN")
                            engine.setLanguage(fallback)
                            appliedLocaleTag = fallback.toLanguageTag()
                        } else {
                            appliedLocaleTag = targetTag
                        }
                        appliedVoiceName = null
                    }
                }

                val targetPitch = when (persona) {
                    AssistantPersona.JARVIS -> if (matchedDesiredGender) 0.88f else 0.80f
                    AssistantPersona.FRIDAY -> 1.02f
                }
                val targetRate = when (persona) {
                    AssistantPersona.JARVIS -> 1.02f
                    AssistantPersona.FRIDAY -> 1.03f
                }

                if (appliedPitch != targetPitch) {
                    engine.setPitch(targetPitch)
                    appliedPitch = targetPitch
                }
                if (appliedRate != targetRate) {
                    engine.setSpeechRate(targetRate)
                    appliedRate = targetRate
                }

                val batchId = batchCounter.incrementAndGet()
                val lastIdx = chunks.lastIndex
                activeBatchId = batchId
                finalUtteranceId = "assistant_b${batchId}_$lastIdx"
                _isSpeaking.value = true
                requestAudioFocus()

                chunks.forEachIndexed { idx, chunk ->
                    val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    val uttId = "assistant_b${batchId}_$idx"
                    val res = engine.speak(chunk, queueMode, null, uttId)
                    if (res == TextToSpeech.ERROR) {
                        _isSpeaking.value = false
                        abandonAudioFocus()
                        return
                    }
                }
            } catch (_: Exception) {
                _isSpeaking.value = false
                abandonAudioFocus()
            }
        }
    }

    /**
     * Quality-first voice selection over installed Android/Google/Samsung/OEM TTS voices:
     * - Strictly prioritizes exact regional locale (e.g., en-GB or en-IN) before regional fallback
     * - Never silently picks en-US when an en-IN or en-GB voice is available
     * - Prefers offline (!networkRequired), gender match, highest quality, lowest latency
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

        fun isExactLocale(v: Voice, target: Locale): Boolean =
            v.locale.language.equals(target.language, ignoreCase = true) &&
                v.locale.country.equals(target.country, ignoreCase = true)

        val exactPool = allVoices.filter { isExactLocale(it, locale) }
        val regionalFallbackPool = if (locale.language.equals("en", ignoreCase = true)) {
            val preferredCountries = when {
                locale.country.equals("GB", ignoreCase = true) -> listOf("IN", "AU", "IE")
                locale.country.equals("IN", ignoreCase = true) -> listOf("GB", "AU", "IE")
                else -> listOf("IN", "GB")
            }
            preferredCountries.firstNotNullOfOrNull { cc ->
                allVoices.filter {
                    it.locale.language.equals("en", ignoreCase = true) &&
                        it.locale.country.equals(cc, ignoreCase = true)
                }.takeIf { it.isNotEmpty() }
            }.orEmpty()
        } else {
            emptyList()
        }
        val anySameLangPool = allVoices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true)
        }

        val voiceComparator = compareBy<Voice>(
            { it.isNetworkConnectionRequired },
            { -it.quality },
            { it.latency }
        )

        fun pickFromPool(pool: List<Voice>): Pair<Voice?, Boolean> {
            if (pool.isEmpty()) return null to false
            val offlinePool = pool.filter { !it.isNetworkConnectionRequired }
            val orderedPools = listOf(offlinePool, pool)

            when (persona) {
                AssistantPersona.JARVIS -> {
                    for (sub in orderedPools) {
                        val male = sub.filter { isStrictMaleVoice(it) }.sortedWith(voiceComparator).firstOrNull()
                        if (male != null) return male to true
                    }
                    val neutral = orderedPools.firstNotNullOfOrNull { sub ->
                        sub.filter { !isFemaleVoice(it) }.sortedWith(voiceComparator).firstOrNull()
                    }
                    if (neutral != null) return neutral to false
                    return pool.sortedWith(voiceComparator).firstOrNull() to false
                }

                AssistantPersona.FRIDAY -> {
                    for (sub in orderedPools) {
                        val female = sub.filter { isFemaleVoice(it) && !isStrictMaleVoice(it) }
                            .sortedWith(voiceComparator)
                            .firstOrNull()
                        if (female != null) return female to true
                    }
                    return pool.sortedWith(voiceComparator).firstOrNull() to false
                }
            }
        }

        // 1. Exact locale (offline -> network)
        if (exactPool.isNotEmpty()) {
            val (voice, matched) = pickFromPool(exactPool)
            if (voice != null) return voice to matched
        }
        // 2. Regional fallback (keeps en-GB / en-IN out of en-US when possible)
        if (regionalFallbackPool.isNotEmpty()) {
            val (voice, matched) = pickFromPool(regionalFallbackPool)
            if (voice != null) return voice to matched
        }
        // 3. Any matching language
        if (anySameLangPool.isNotEmpty()) {
            return pickFromPool(anySameLangPool)
        }
        return null to false
    }

    private fun isFemaleVoice(voice: Voice): Boolean {
        val lowerName = voice.name.lowercase(Locale.ROOT)
        val features = try {
            voice.features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        val combined = "$lowerName $features"
        return FEMALE_VOICE_MARKERS.any { combined.contains(it) }
    }

    private fun isStrictMaleVoice(voice: Voice): Boolean {
        if (isFemaleVoice(voice)) return false
        val lowerName = voice.name.lowercase(Locale.ROOT)
        val features = try {
            voice.features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        val combined = "$lowerName $features"
        return MALE_VOICE_MARKERS.any { combined.contains(it) }
    }

    companion object {
        private const val MAX_CHUNK_CHARS = 340

        private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
        private val UNCLOSED_THINK_REGEX = Regex("<think>[\\s\\S]*$", RegexOption.IGNORE_CASE)
        private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
        private val RAW_URL_REGEX = Regex("(?i)\\b(?:https?://|www\\.)\\S+")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val WORD_TOKEN_REGEX = Regex("\\b[a-z]+\\b")
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.?!।])\\s+")
        private val NOISY_SYMBOLS_REGEX = Regex("[→←↑↓•·⚠✓✔✕✗★☆◆▪▸►◄●○□■※§†‡]+")
        private val EMOJI_RANGE_REGEX = Regex("[\\uD83C-\\uDBFF][\\uDC00-\\uDFFF]|[\\u2600-\\u27BF\\uFE0F]")

        private val MALE_VOICE_MARKERS = listOf(
            "-gbb", "-gbd", "-rjs", "-end", "-ene", "-hid", "-hie",
            "_male", "-male", "#male", " male", "gender=male",
            "-iom-", "-sfm-", "-mal-", "david", "daniel", "george", "rishi", "arjun"
        )

        private val FEMALE_VOICE_MARKERS = listOf(
            "-gba", "-gbc", "-gbg", "-gbe", "-ena", "-enc", "-hia", "-hic", "-hib",
            "_female", "-female", "#female", " female", "gender=female",
            "-sfg-", "-fem-", "samantha", "karen", "moira", "serena", "veena", "lekha", "aditi"
        )

        // Unambiguous Romanized Hindi stopwords (excludes short ambiguous English tokens like se, os, in, on, to, ho)
        private val HINGLISH_TOKENS = setOf(
            "aaj", "kal", "kya", "hai", "hain", "kar", "karo", "karna", "kiya",
            "mera", "meri", "mere", "tum", "aap", "batao", "bata", "kitna", "kitne",
            "nahi", "nhi", "haan", "abhi", "subah", "shaam", "raat", "baje",
            "bhai", "yaar", "padhai", "chutti", "saari", "pehle", "baad",
            "theek", "thik", "chalo", "hogaya", "hoga", "raha", "rahi", "mein", "kaise", "kyun"
        )

        fun looksLikeHindiOrHinglish(text: String): Boolean {
            if (text.any { it in '\u0900'..'\u097F' }) return true
            val distinctMatches = WORD_TOKEN_REGEX.findAll(text.lowercase(Locale.ROOT))
                .map { it.value }
                .filter { it in HINGLISH_TOKENS }
                .toSet()
            return distinctMatches.size >= 2
        }

        fun stripMarkdownForSpeech(raw: String): String {
            var text = raw
                .replace(THINK_BLOCK_REGEX, " ")
                .replace(UNCLOSED_THINK_REGEX, " ")
                .replace(FENCED_CODE_REGEX, " ")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
                .replace(RAW_URL_REGEX, " ")
                .replace(HTML_TAG_REGEX, " ")
                .replace(Regex("~~([^~]+)~~"), "$1")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("__([^_]+)__"), "$1")
                .replace(Regex("\\*([^*]+)\\*"), "$1")
                .replace(Regex("_([^_]+)_"), "$1")
                .replace(NOISY_SYMBOLS_REGEX, " ")
                .replace(EMOJI_RANGE_REGEX, " ")

            // Convert line breaks and list boundaries into natural sentence pauses BEFORE collapsing whitespace
            val pauseNormalizedLines = text
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .split("\n")
                .map { line ->
                    line
                        .replace(Regex("^\\s{0,3}#{1,6}\\s*"), "")
                        .replace(Regex("^\\s*>+\\s*"), "")
                        .replace(Regex("^\\s*[-*+]+\\s+"), "")
                        .replace(Regex("^\\s*\\d+[.)]\\s+"), "")
                        .replace("|", ", ")
                        .replace(Regex("[`*_#~]+"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                }
                .filter { it.isNotBlank() }

            val joined = buildString {
                for (line in pauseNormalizedLines) {
                    if (isNotEmpty()) {
                        val lastChar = last()
                        if (lastChar !in ".?!।;:,") {
                            append(". ")
                        } else {
                            append(' ')
                        }
                    }
                    append(line)
                }
            }

            return joined
                .replace(Regex("\\s*([,.?!;:])\\s*"), "$1 ")
                .replace(Regex("([.?!।])\\s*[.?!।]+"), "$1")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun splitIntoSpeechChunks(text: String, maxChunkChars: Int = MAX_CHUNK_CHARS): List<String> {
            val cleaned = text.trim()
            if (cleaned.isEmpty()) return emptyList()
            if (cleaned.length <= maxChunkChars) return listOf(cleaned)

            val sentences = cleaned.split(SENTENCE_SPLIT_REGEX)
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val chunks = mutableListOf<String>()
            val current = StringBuilder()

            fun flushCurrent() {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                }
            }

            for (sentence in sentences) {
                if (sentence.length > maxChunkChars) {
                    flushCurrent()
                    val words = sentence.split(Regex("\\s+"))
                    for (word in words) {
                        if (current.isNotEmpty() && current.length + 1 + word.length > maxChunkChars) {
                            flushCurrent()
                        }
                        if (current.isNotEmpty()) current.append(' ')
                        current.append(word)
                    }
                    flushCurrent()
                } else {
                    if (current.isNotEmpty() && current.length + 1 + sentence.length > maxChunkChars) {
                        flushCurrent()
                    }
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(sentence)
                }
            }
            flushCurrent()
            return chunks
        }
    }
}
