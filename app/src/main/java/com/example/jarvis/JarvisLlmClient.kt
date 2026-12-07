package com.example.jarvis

import kotlinx.coroutines.Dispatchers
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

    suspend fun testProvider(config: ProviderConfig): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!config.hasKey) {
            return@withContext false to "Enter an API key first"
        }
        val res = callSingleProvider(
            config = config,
            systemPrompt = "You are a connectivity test responder. Reply with strictly OK.",
            messages = listOf(JarvisLlmMessage(role = "user", content = "Ping"))
        )
        if (res.success) {
            true to "Connected (${config.effectiveModel})"
        } else {
            false to (res.errorMessage ?: "Connection failed")
        }
    }

    suspend fun completeWithFallback(
        vault: JarvisVaultState,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>
    ): JarvisLlmResult = withContext(Dispatchers.IO) {
        val primary = vault.primaryProvider
        val orderedProviders = buildList {
            vault.providers[primary]?.let { add(it) }
            if (vault.autoFallbackEnabled) {
                JarvisProvider.entries
                    .filter { it != primary }
                    .mapNotNull { vault.providers[it] }
                    .forEach { add(it) }
            }
        }

        val candidates = orderedProviders.filter { it.enabled && it.hasKey }
        if (candidates.isEmpty()) {
            return@withContext JarvisLlmResult(
                success = false,
                content = "",
                errorMessage = "No active API key found. Open Settings → Jarvis AI & API Vault and add a key for Gemini, OpenRouter, NVIDIA NIM, or DeepSeek."
            )
        }

        val failures = mutableListOf<String>()
        for ((index, config) in candidates.withIndex()) {
            val isFallbackAttempt = (config.provider != primary) || index > 0
            val attempt = callSingleProvider(config, systemPrompt, messages)
            if (attempt.success && attempt.content.isNotBlank()) {
                return@withContext attempt.copy(
                    usedProvider = config.provider,
                    wasFallback = isFallbackAttempt
                )
            } else {
                failures.add("${config.provider.displayName}: ${attempt.errorMessage ?: "Failed"}")
                if (!vault.autoFallbackEnabled) break
            }
        }

        JarvisLlmResult(
            success = false,
            content = "",
            errorMessage = failures.joinToString(" • ").ifBlank { "All configured AI providers failed." }
        )
    }

    private fun callSingleProvider(
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>
    ): JarvisLlmResult {
        return try {
            when (config.provider) {
                JarvisProvider.GEMINI -> callGemini(config, systemPrompt, messages)
                JarvisProvider.OPENROUTER -> callOpenAiCompatible(
                    url = "https://openrouter.ai/api/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    extraHeaders = mapOf(
                        "HTTP-Referer" to "https://caliper.local",
                        "X-Title" to "Caliper Jarvis"
                    )
                )
                JarvisProvider.NVIDIA_NIM -> callOpenAiCompatible(
                    url = "https://integrate.api.nvidia.com/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages
                )
                JarvisProvider.DEEPSEEK -> callOpenAiCompatible(
                    url = "https://api.deepseek.com/v1/chat/completions",
                    config = config,
                    systemPrompt = systemPrompt,
                    messages = messages
                )
            }
        } catch (e: Exception) {
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = e.localizedMessage?.take(120) ?: "Network error"
            )
        }
    }

    private fun callGemini(
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>
    ): JarvisLlmResult {
        val encodedModel = URLEncoder.encode(config.effectiveModel, "UTF-8")
        val encodedKey = URLEncoder.encode(config.apiKey.trim(), "UTF-8")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"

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
                put("temperature", 0.4)
                put("maxOutputTokens", 900)
            })
        }

        val (code, responseText) = postJson(endpoint, body.toString(), emptyMap())
        if (code !in 200..299) {
            return JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = extractErrorMessage(code, responseText)
            )
        }

        val json = JSONObject(responseText)
        val candidates = json.optJSONArray("candidates")
        val first = candidates?.optJSONObject(0)
        val parts = first?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (partText.isNotEmpty()) sb.append(partText)
            }
        }
        val text = sb.toString().trim()
        return if (text.isNotEmpty()) {
            JarvisLlmResult(success = true, content = text, usedProvider = config.provider)
        } else {
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = "Empty response from Gemini"
            )
        }
    }

    private fun callOpenAiCompatible(
        url: String,
        config: ProviderConfig,
        systemPrompt: String,
        messages: List<JarvisLlmMessage>,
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
            put("temperature", 0.4)
            put("max_tokens", 900)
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
                errorMessage = extractErrorMessage(code, responseText)
            )
        }

        val json = JSONObject(responseText)
        val choices = json.optJSONArray("choices")
        val content = choices?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
            .trim()

        return if (content.isNotEmpty()) {
            JarvisLlmResult(success = true, content = content, usedProvider = config.provider)
        } else {
            JarvisLlmResult(
                success = false,
                content = "",
                usedProvider = config.provider,
                errorMessage = "Empty response from ${config.provider.displayName}"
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
                connectTimeout = 20_000
                readTimeout = 35_000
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

    private fun extractErrorMessage(httpCode: Int, rawBody: String): String {
        val parsed = try {
            val obj = JSONObject(rawBody)
            obj.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: obj.optString("detail").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        val suffix = when (httpCode) {
            401, 403 -> "Invalid or unauthorized API key"
            429 -> "Rate limited (HTTP 429)"
            in 500..599 -> "Provider server error (HTTP $httpCode)"
            else -> parsed?.take(90) ?: "HTTP $httpCode"
        }
        return if (parsed != null && httpCode !in listOf(401, 403, 429)) {
            "HTTP $httpCode: ${parsed.take(90)}"
        } else {
            suffix
        }
    }
}
