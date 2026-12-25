package com.shreeji.yourdrive.ai

import com.shreeji.yourdrive.core.Policy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class Provider(val label: String, val endpoint: String, val defaultModel: String) {
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash"),
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
    CLAUDE("Anthropic Claude", "https://api.anthropic.com/v1", "claude-sonnet-4-5"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4.1-mini"),
    GROQ("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    CUSTOM("Custom HTTPS", "", "")
}
data class CloudSettings(val provider: Provider, val model: String, val customBase: String)
data class Answer(val text: String, val source: String)

class CloudClient(private val vault: Vault) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS).build()
    private val jsonType = "application/json".toMediaType()

    suspend fun complete(settings: CloudSettings, instruction: String, prompt: String): Answer {
        val model = settings.model.trim()
        require(model.isNotBlank() && model.length <= 160 && model.matches(Regex("[A-Za-z0-9._:/-]+"))) { "Enter a valid model identifier." }
        val key = vault.get(settings.provider.name) ?: error("Save an API key for ${settings.provider.label} first.")
        val base = if (settings.provider == Provider.CUSTOM) settings.customBase.trim().trimEnd('/') else settings.provider.endpoint
        require(Policy.validHttpsUrl(base) && !base.contains('?') && !base.contains('#')) { "Only a valid HTTPS provider endpoint is allowed." }
        val messages = JSONArray().put(JSONObject().put("role","system").put("content",instruction))
            .put(JSONObject().put("role","user").put("content",prompt))
        val body: JSONObject
        val request: Request
        when (settings.provider) {
            Provider.GEMINI -> {
                require(model.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid Gemini model ID." }
                body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts",JSONArray().put(JSONObject().put("text",instruction))))
                    .put("contents", JSONArray().put(JSONObject().put("role","user").put("parts",JSONArray().put(JSONObject().put("text",prompt)))))
                    .put("generationConfig", JSONObject().put("maxOutputTokens",2048))
                request = Request.Builder().url("$base/models/$model:generateContent").header("x-goog-api-key",key)
                    .post(body.toString().toRequestBody(jsonType)).build()
            }
            Provider.CLAUDE -> {
                body = JSONObject().put("model",model).put("max_tokens",2048).put("system",instruction)
                    .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",prompt)))
                request = Request.Builder().url("$base/messages").header("x-api-key",key)
                    .header("anthropic-version","2023-06-01").post(body.toString().toRequestBody(jsonType)).build()
            }
            else -> {
                body = JSONObject().put("model",model).put("messages",messages).put("max_tokens",2048)
                request = Request.Builder().url("$base/chat/completions").header("Authorization","Bearer $key")
                    .post(body.toString().toRequestBody(jsonType)).build()
            }
        }
        val response = execute(request)
        val root = JSONObject(response)
        val result = when(settings.provider) {
            Provider.GEMINI -> root.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                .let { parts -> (0 until parts.length()).map { parts.getJSONObject(it).optString("text") }.joinToString("") }
            Provider.CLAUDE -> root.getJSONArray("content").let { parts -> (0 until parts.length()).map { parts.getJSONObject(it).optString("text") }.joinToString("") }
            else -> root.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
        }
        require(result.isNotBlank()) { "Provider returned no usable text." }
        return Answer(result.take(50_000),settings.provider.label)
    }
    private suspend fun execute(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(IOException("Provider connection failed or timed out."))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!continuation.isActive) return
                    if (!it.isSuccessful) {
                        continuation.resumeWithException(IOException("Provider returned HTTP ${it.code}. Verify model, key, quota and availability."))
                    } else {
                        try {
                            val source = it.body?.source() ?: error("Empty response")
                            source.request(1_000_001)
                            if (source.buffer.size > 1_000_000) error("Response exceeds size limit.")
                            continuation.resume(source.readUtf8())
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(IOException("Invalid or oversized provider response."))
                        }
                    }
                }
            }
        })
    }
}
