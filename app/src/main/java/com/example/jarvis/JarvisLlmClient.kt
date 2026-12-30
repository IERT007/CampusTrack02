package com.example.jarvis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Lightweight, zero-SDK Multi-Provider LLM Client with Automatic Fallback.
 * Supports:
 * 1. Gemini REST API (`generativelanguage.googleapis.com`)
 * 2. OpenRouter (`openrouter.ai/api/v1/chat/completions`)
 * 3. NVIDIA NIM (`integrate.api.nvidia.com/v1/chat/completions`)
 * 4. DeepSeek (`api.deepseek.com/v1/chat/completions`)
 */
class JarvisLlmClient {

    suspend fun testProviderDetailed(config: ProviderConfig): JarvisLlmResult = withContext(Dispatchers.IO) {
        if (!config.hasKey) {
            val msg = "Enter an API key first"
            return@withContext JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = msg,
                lastError = LastAiError(config.provider.displayName, null, msg)
            )
        }
        val res = callSingleProvider(
            config = config,
            systemPrompt = "You are a connectivity test responder. Reply with strictly OK.",
            messages = listOf(JarvisLlmMessage(role = "user", content = "Ping")),
            maxTokens = 256
        )
        if (res.success && res.content.isNotBlank()) {
            res.copy(usedProvider = config.provider)
        } else {
            val msg = sanitizeErrorMessage(res.errorMessage ?: "Connection failed", config.apiKey)
            res.copy(
                success = false,
                usedProvider = config.provider,
                errorMessage = msg,
                lastError = LastAiError(config.provider.displayName, res.httpStatusCode, msg)
            )
        }
    }

    suspend fun testProvider(config: ProviderConfig): Pair<Boolean, String> {
        val res = testProviderDetailed(config)
        return if (res.success) {
            true to "Connected (${config.effectiveModel})"
        } else {
            false to (res.errorMessage ?: "Connection failed")
        }
    }

    suspend fun completeWithFallback(
        vault: JarvisVaultState,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = DEFAULT_CHAT_MAX_TOKENS,
        forcedProvider: JarvisProvider? = null
    ): JarvisLlmResult = withContext(Dispatchers.IO) {
        if (forcedProvider != null) {
            val forcedConfig = vault.providers[forcedProvider]
            if (forcedConfig == null || !forcedConfig.hasKey) {
                val msg = "${forcedProvider.displayName} API key is not configured in Jarvis API Vault."
                return@withContext JarvisLlmResult(
                    success = false,
                    content = "",
                    usedProvider = forcedProvider,
                    errorMessage = msg,
                    lastError = LastAiError(forcedProvider.displayName, null, msg)
                )
            }
            if (!forcedConfig.enabled) {
                val msg = "${forcedProvider.displayName} is disabled in Jarvis API Vault. Enable it to run this request."
                return@withContext JarvisLlmResult(
                    success = false,
                    content = "",
                    usedProvider = forcedProvider,
                    errorMessage = msg,
                    lastError = LastAiError(forcedProvider.displayName, null, msg)
                )
            }
            currentCoroutineContext().ensureActive()
            val attempt = callSingleProvider(
                config = forcedConfig,
                systemPrompt = systemPrompt,
                messages = messages,
                temperature = temperature,
                maxTokens = maxTokens
            )
            val cleaned = stripThinkTags(attempt.content)
            return@withContext if (attempt.success && cleaned.isNotBlank() && !cleaned.equals("null", ignoreCase = true)) {
                attempt.copy(content = cleaned, usedProvider = forcedConfig.provider, wasFallback = false)
            } else {
                val msg = sanitizeErrorMessage(
                    attempt.errorMessage ?: "Empty response from ${forcedProvider.displayName}",
                    forcedConfig.apiKey
                )
                attempt.copy(
                    success = false,
                    content = "",
                    usedProvider = forcedConfig.provider,
                    errorMessage = msg,
                    lastError = LastAiError(forcedConfig.provider.displayName, attempt.httpStatusCode, msg)
                )
            }
        }

        val primary = vault.primaryProvider
        val orderedProviders = buildList {
            vault.providers[primary]?.let { add(it) }
            if (vault.autoFallbackEnabled) {
                // Sequential fallback order: Gemini -> NVIDIA -> OpenRouter -> DeepSeek
                val fallbackOrder = listOf(
                    JarvisProvider.GEMINI,
                    JarvisProvider.NVIDIA_NIM,
                    JarvisProvider.OPENROUTER,
                    JarvisProvider.DEEPSEEK
                )
                fallbackOrder
                    .filter { it != primary }
                    .mapNotNull { vault.providers[it] }
                    .forEach { add(it) }
            }
        }

        val candidates = orderedProviders.filter { it.enabled && it.hasKey }
        if (candidates.isEmpty()) {
            val msg = "No active API key found. Open Settings → Jarvis AI & API Vault and add a key for Gemini, OpenRouter, NVIDIA NIM, or DeepSeek."
            return@withContext JarvisLlmResult(
                success = false,
                content = "",
                errorMessage = msg
            )
        }

        val failures = mutableListOf<String>()
        var lastError: LastAiError? = null
        for ((index, config) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            val isFallbackAttempt = (config.provider != primary) || index > 0
            val attempt = callSingleProvider(
                config = config,
                systemPrompt = systemPrompt,
                messages = messages,
                temperature = temperature,
                maxTokens = maxTokens
            )
            currentCoroutineContext().ensureActive()
            val cleaned = stripThinkTags(attempt.content)
            if (attempt.success && cleaned.isNotBlank() && !cleaned.equals("null", ignoreCase = true)) {
                return@withContext attempt.copy(
                    content = cleaned,
                    usedProvider = config.provider,
                    wasFallback = isFallbackAttempt,
                    lastError = lastError
                )
            } else {
                val safeErr = sanitizeErrorMessage(
                    attempt.errorMessage ?: "Empty response from ${config.provider.displayName}",
                    config.apiKey
                )
                lastError = LastAiError(
                    providerName = config.provider.displayName,
                    httpStatusCode = attempt.httpStatusCode,
                    message = safeErr
                )
                failures.add("${config.provider.displayName}: $safeErr")
                if (!vault.autoFallbackEnabled) break
            }
        }

        JarvisLlmResult(
            success = false,
            content = "",
            errorMessage = failures.joinToString(" • ").ifBlank { "All configured AI providers failed." },
            httpStatusCode = lastError?.httpStatusCode,
            lastError = lastError
        )
    }

    private fun callSingleProvider(
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = DEFAULT_CHAT_MAX_TOKENS
    ): JarvisLlmResult {
        return try {
            when (config.provider) {
                JarvisProvider.GEMINI -> callGemini(config, systemPrompt, messages, temperature, maxTokens)
                JarvisProvider.OPENROUTER -> callOpenAiCompatible(
                    url = "https://openrouter.ai/api/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    extraHeaders = mapOf(
                        "HTTP-Referer" to "https://caliper.local",
                        "X-Title" to "Caliper Jarvis"
                    )
                )
                JarvisProvider.NVIDIA_NIM -> callOpenAiCompatible(
                    url = "https://integrate.api.nvidia.com/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    temperature = temperature,
                    maxTokens = maxTokens
                )
                JarvisProvider.DEEPSEEK -> callOpenAiCompatible(
                    url = "https://api.deepseek.com/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    temperature = temperature,
                    maxTokens = maxTokens
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = sanitizeErrorMessage(e.localizedMessage ?: "Network error", config.apiKey)
            )
        }
    }

    private fun callGemini(
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = DEFAULT_CHAT_MAX_TOKENS
    ): JarvisLlmResult {
        val encodedModel = URLEncoder.encode(config.effectiveModel, "UTF-8")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"

        val body = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            val contentsArr = JSONArray()
            messages.forEach { msg ->
                contentsArr.put(
                    JSONObject().apply {
                        put("role", if (msg.role == "assistant") "model" else "user")
                        put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                    }
                )
            }
            put("contents", contentsArr)
            put("generationConfig", JSONObject().apply {
                put("temperature", temperature)
                put("maxOutputTokens", maxTokens)
            })
        }

        val headers = mapOf("x-goog-api-key" to config.apiKey.trim())
        val (code, responseText) = postJson(endpoint, body.toString(), headers)
        if (code !in 200..299) {
            return JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                httpStatusCode = code,
                errorMessage = extractErrorMessage(code, responseText, config.apiKey)
            )
        }

        val json = JSONObject(responseText)
        val promptBlockReason = optStringSafe(json.optJSONObject("promptFeedback"), "blockReason")
        val candidates = json.optJSONArray("candidates")
        val first = candidates?.optJSONObject(0)
        val finishReason = optStringSafe(first, "finishReason")
        val parts = first?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val partObj = parts.optJSONObject(i)
                val partText = optStringSafe(partObj, "text")
                if (!partText.isNullOrBlank()) sb.append(partText)
            }
        }
        val text = stripThinkTags(sb.toString())
        return if (text.isNotBlank()) {
            JarvisLlmResult(success = true, content = text, usedProvider = config.provider, httpStatusCode = code)
        } else {
            val diag = when {
                promptBlockReason != null -> "Gemini blocked prompt (blockReason=$promptBlockReason)"
                finishReason != null && !finishReason.equals("STOP", ignoreCase = true) ->
                    "Gemini returned no text (finishReason=$finishReason)"
                else -> "Empty response from Gemini"
            }
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                httpStatusCode = code,
                errorMessage = diag
            )
        }
    }

    private fun callOpenAiCompatible(
        url: String,
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = DEFAULT_CHAT_MAX_TOKENS,
        extraHeaders: Map<String, String> = emptyMap()
    ): JarvisLlmResult {
        val msgArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            messages.forEach { msg ->
                put(
                    JSONObject()
                        .put("role", if (msg.role == "assistant") "assistant" else "user")
                        .put("content", msg.content)
                )
            }
        }

        val body = JSONObject().apply {
            put("model", config.effectiveModel)
            put("messages", msgArray)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
        }

        val headers = buildMap {
            put("Authorization", "Bearer ${config.apiKey.trim()}")
            putAll(extraHeaders)
        }

        val (code, responseText) = postJson(url, body.toString(), headers)
        if (code !in 200..299) {
            return JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                httpStatusCode = code,
                errorMessage = extractErrorMessage(code, responseText, config.apiKey)
            )
        }

        val json = JSONObject(responseText)
        val firstChoice = json.optJSONArray("choices")?.optJSONObject(0)
        val finishReason = optStringSafe(firstChoice, "finish_reason")
        val messageObj = firstChoice?.optJSONObject("message")
        val content = extractOpenAiMessageText(messageObj)

        return if (content.isNotBlank()) {
            JarvisLlmResult(success = true, content = content, usedProvider = config.provider, httpStatusCode = code)
        } else {
            val diag = when {
                finishReason.equals("length", ignoreCase = true) ->
                    "${config.provider.displayName} hit token limit before producing text (finish_reason=length)"
                finishReason != null && !finishReason.equals("stop", ignoreCase = true) ->
                    "${config.provider.displayName} returned empty content (finish_reason=$finishReason)"
                else -> "Empty or null response from ${config.provider.displayName}"
            }
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                httpStatusCode = code,
                errorMessage = diag
            )
        }
    }

    private fun postJson(
        endpoint: String,
        payload: String,
        headers: Map<String, String>
    ): Pair<Int, String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(endpoint)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                doInput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            code to response
        } finally {
            connection?.disconnect()
        }
    }

    private fun extractErrorMessage(httpCode: Int, rawBody: String, apiKeyToRedact: String = ""): String {
        val parsed = try {
            val obj = JSONObject(rawBody)
            optStringSafe(obj.optJSONObject("error"), "message")
                ?: optStringSafe(obj, "message")
                ?: optStringSafe(obj, "detail")
        } catch (_: Exception) {
            null
        }
        val cleanParsed = parsed?.let { sanitizeErrorMessage(it, apiKeyToRedact) }
        val suffix = when (httpCode) {
            401, 403 -> "Invalid or unauthorized API key"
            429 -> "Rate limited (HTTP 429)"
            in 500..599 -> "Provider server error (HTTP $httpCode)"
            else -> cleanParsed?.take(180) ?: "HTTP $httpCode"
        }
        return if (!cleanParsed.isNullOrBlank() && httpCode !in listOf(401, 403, 429)) {
            "HTTP $httpCode: ${cleanParsed.take(180)}"
        } else {
            suffix
        }
    }

    companion object {
        const val DEFAULT_CHAT_MAX_TOKENS = 2048
        const val DEEP_AUDIT_MAX_TOKENS = 2500
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val MAX_ERROR_LEN = 240

        private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
        private val UNCLOSED_THINK_REGEX = Regex("<think>[\\s\\S]*$", RegexOption.IGNORE_CASE)
        private val BEARER_TOKEN_REGEX = Regex("(?i)(bearer\\s+)[A-Za-z0-9._\\-]{8,}")
        private val KEY_PARAM_REGEX = Regex("(?i)(key|api_key|token|x-goog-api-key)([=:]\\s*)[A-Za-z0-9._\\-]{6,}")

        /**
         * Safely reads a string field from JSONObject, returning null when the key is missing,
         * explicitly JSON null, blank, or literal "null".
         */
        fun optStringSafe(obj: JSONObject?, key: String): String? {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return null
            val raw = obj.opt(key)
            val str = raw as? String ?: return null
            val trimmed = str.trim()
            return if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) null else trimmed
        }

        fun stripThinkTags(raw: String): String {
            return raw
                .replace(THINK_BLOCK_REGEX, " ")
                .replace(UNCLOSED_THINK_REGEX, " ")
                .trim()
        }

        /**
         * Extracts text from OpenAI-compatible `choices[0].message`:
         * - Handles null/missing/literal-"null" `content`
         * - Handles array-typed multimodal `content` parts
         * - Falls back to `reasoning_content` then `reasoning` when `content` is empty/null
         * - Strips `<think>...</think>` blocks cleanly
         */
        fun extractOpenAiMessageText(messageObj: JSONObject?): String {
            if (messageObj == null) return ""
            val primaryContent = if (messageObj.has("content") && !messageObj.isNull("content")) {
                when (val raw = messageObj.opt("content")) {
                    is String -> {
                        val trimmed = raw.trim()
                        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) "" else trimmed
                    }
                    is JSONArray -> {
                        val sb = StringBuilder()
                        for (i in 0 until raw.length()) {
                            val elem = raw.opt(i)
                            when (elem) {
                                is JSONObject -> {
                                    val partText = optStringSafe(elem, "text")
                                    if (!partText.isNullOrBlank()) {
                                        if (sb.isNotEmpty()) sb.append('\n')
                                        sb.append(partText)
                                    }
                                }
                                is String -> {
                                    val t = elem.trim()
                                    if (t.isNotEmpty() && !t.equals("null", ignoreCase = true)) {
                                        if (sb.isNotEmpty()) sb.append('\n')
                                        sb.append(t)
                                    }
                                }
                            }
                        }
                        sb.toString().trim()
                    }
                    else -> ""
                }
            } else {
                ""
            }

            val cleanedPrimary = stripThinkTags(primaryContent)
            if (cleanedPrimary.isNotBlank() && !cleanedPrimary.equals("null", ignoreCase = true)) {
                return cleanedPrimary
            }

            val reasoningFallback = optStringSafe(messageObj, "reasoning_content")
                ?: optStringSafe(messageObj, "reasoning")
                ?: return ""
            val cleanedReasoning = stripThinkTags(reasoningFallback)
            return if (cleanedReasoning.equals("null", ignoreCase = true)) "" else cleanedReasoning
        }

        fun sanitizeErrorMessage(raw: String, apiKeyToRedact: String = ""): String {
            var sanitized = raw.trim()
            if (sanitized.isEmpty() || sanitized.equals("null", ignoreCase = true)) {
                return "Unknown provider error"
            }
            val cleanKey = apiKeyToRedact.trim()
            if (cleanKey.length >= 6) {
                sanitized = sanitized.replace(cleanKey, "[REDACTED]")
            }
            sanitized = sanitized
                .replace(BEARER_TOKEN_REGEX, "$1[REDACTED]")
                .replace(KEY_PARAM_REGEX, "$1$2[REDACTED]")
                .replace(Regex("\\s+"), " ")
            return sanitized.take(MAX_ERROR_LEN)
        }
    }
}
