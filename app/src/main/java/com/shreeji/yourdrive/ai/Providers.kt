package com.shreeji.yourdrive.ai

import com.shreeji.yourdrive.core.Policy
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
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
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "auto"),
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
    CLAUDE("Anthropic Claude", "https://api.anthropic.com/v1", "claude-sonnet-4-5"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4.1-mini"),
    GROQ("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    MISTRAL("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
    CEREBRAS("Cerebras", "https://api.cerebras.ai/v1", "qwen-3.8-27b"),
    CUSTOM("Custom HTTPS", "", "")
}
data class CloudSettings(val provider: Provider, val model: String, val customBase: String,val slot:Int=1){
    fun base():String {
        val value=if(provider==Provider.CUSTOM)customBase.trim().trimEnd('/') else provider.endpoint
        require(Policy.validHttpsUrl(value)&&!value.contains('?')&&!value.contains('#')){"Only a valid HTTPS provider endpoint is allowed."}
        return value
    }
    fun credentialName():String {
        require(slot in 1..3){"Invalid credential slot."}
        // Preserve legacy primary keys for built-in providers; bind custom keys to exact endpoint.
        val name=if(provider==Provider.CUSTOM)"CUSTOM:${base()}" else provider.name
        return if(slot==1)name else "$name:$slot"
    }
    fun normalizedModel():String {
        val id=model.trim().let{if(provider==Provider.GEMINI)it.removePrefix("models/") else it}
        require(id.isNotBlank()&&id.length<=160&&id.matches(Regex("[A-Za-z0-9._:/-]+"))){"Enter a valid model identifier."}
        if(provider==Provider.GEMINI)require(id.matches(Regex("[A-Za-z0-9._-]+"))){"Invalid Gemini model ID."}
        return id
    }
}
data class Answer(val text: String, val source: String)

private fun secureClient()=OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false)
    .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
    .callTimeout(120, TimeUnit.SECONDS).build()

/** Server responses are untrusted. Never display raw error bodies that might echo credentials. */
internal object GeminiModels {
    fun fromResponse(root:JSONObject):List<String>{
        val models=root.optJSONArray("models")?:JSONArray()
        return (0 until models.length()).mapNotNull{i->
            val item=models.optJSONObject(i)?:return@mapNotNull null
            val id=item.optString("name").removePrefix("models/")
            val methods=item.optJSONArray("supportedGenerationMethods")?:JSONArray()
            if(id.matches(Regex("[A-Za-z0-9._-]{1,160}"))&&(0 until methods.length()).any{methods.optString(it)=="generateContent"})id else null
        }.distinct()
    }
    fun autoPick(models:List<String>):String? {
        val eligible=models.filter{it.startsWith("gemini-")&&it.contains("flash")&&
            listOf("audio","image","live","tts","embed","robotics","exp","deprecated").none{word->it.contains(word)}}
        // Prefer stable Flash-Lite, then stable Flash; previews require explicit selection.
        val stable=eligible.filterNot{it.contains("preview")}
        return stable.filter{it.contains("flash-lite")}.sortedDescending().firstOrNull()
            ?:stable.sortedDescending().firstOrNull()
    }
}
internal fun providerError(code:Int):String=when(code){
    400->"HTTP 400 · invalid request, API key or model configuration. Check API key and model ID."
    401->"HTTP 401 · API key rejected or expired. Check the saved key."
    402->"HTTP 402 · provider credits or billing required."
    403->"HTTP 403 · key/project does not have permission, is restricted, or requires verification/billing."
    404->"HTTP 404 · model or endpoint unavailable. Refresh models or change the model ID."
    429->"HTTP 429 · rate limit or quota reached. Check provider usage and wait before retrying."
    in 500..599->"HTTP $code · provider temporarily unavailable."
    else->"HTTP $code · provider request failed. Verify provider settings."
}
class CloudClient(private val credential:(String)->String?,private val client:OkHttpClient=secureClient()) {
    constructor(vault:Vault):this(vault::get)
    private val jsonType = "application/json".toMediaType()
    private fun key(settings:CloudSettings):String=credential(settings.credentialName())
        ?:error("Save a readable API key for ${settings.provider.label}, Key ${settings.slot}, first.")

    suspend fun listGemini(settings:CloudSettings):List<String>{
        require(settings.provider==Provider.GEMINI){"Model discovery is available for Gemini."}
        val savedKey=key(settings)
        var token=""
        val found=mutableListOf<String>()
        repeat(5){
            val url=(settings.base()+"/models").toHttpUrl().newBuilder().addQueryParameter("pageSize","100")
                .apply{if(token.isNotBlank())addQueryParameter("pageToken",token)}.build()
            val request=Request.Builder().url(url).header("x-goog-api-key",savedKey).get().build()
            val root=parseResponse(execute(request))
            found+=GeminiModels.fromResponse(root)
            val next=root.optString("nextPageToken")
            if(next.isBlank()||next==token)return found.distinct()
            token=next
        }
        return found.distinct()
    }
    suspend fun complete(settings: CloudSettings, instruction: String, prompt: String, maxOutput:Int=2048): Answer {
        val savedKey=key(settings)
        val base=settings.base()
        val requested=settings.normalizedModel()
        val model=if(settings.provider==Provider.GEMINI&&requested=="auto")
            GeminiModels.autoPick(listGemini(settings))?:error("No stable Flash model found for this key. Refresh models and select a model manually.")
        else requested
        val messages=JSONArray().put(JSONObject().put("role","system").put("content",instruction))
            .put(JSONObject().put("role","user").put("content",prompt))
        val body:JSONObject
        val request:Request
        when(settings.provider){
            Provider.GEMINI->{
                body=JSONObject()
                    .put("systemInstruction",JSONObject().put("parts",JSONArray().put(JSONObject().put("text",instruction))))
                    .put("contents",JSONArray().put(JSONObject().put("role","user").put("parts",JSONArray().put(JSONObject().put("text",prompt)))))
                    .put("generationConfig",JSONObject().put("maxOutputTokens",maxOutput))
                request=Request.Builder().url("$base/models/$model:generateContent").header("x-goog-api-key",savedKey)
                    .post(body.toString().toRequestBody(jsonType)).build()
            }
            Provider.CLAUDE->{
                body=JSONObject().put("model",model).put("max_tokens",maxOutput).put("system",instruction)
                    .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",prompt)))
                request=Request.Builder().url("$base/messages").header("x-api-key",savedKey)
                    .header("anthropic-version","2023-06-01").post(body.toString().toRequestBody(jsonType)).build()
            }
            else->{
                body=JSONObject().put("model",model).put("messages",messages).put(
                    if(settings.provider==Provider.OPENAI)"max_completion_tokens" else "max_tokens",maxOutput)
                request=Request.Builder().url("$base/chat/completions").header("Authorization","Bearer $savedKey")
                    .post(body.toString().toRequestBody(jsonType)).build()
            }
        }
        val root=parseResponse(execute(request))
        val result=when(settings.provider){
            Provider.GEMINI->{
                val candidate=root.optJSONArray("candidates")?.optJSONObject(0)
                val parts=candidate?.optJSONObject("content")?.optJSONArray("parts")?:JSONArray()
                val text=(0 until parts.length()).mapNotNull{parts.optJSONObject(it)?.takeUnless{p->p.optBoolean("thought")}?.optString("text")}.joinToString("")
                if(text.isBlank()){
                    val reason=candidate?.optString("finishReason")?:root.optJSONObject("promptFeedback")?.optString("blockReason")
                    error(when(reason){"MAX_TOKENS"->"Gemini exhausted its output allowance; try a lighter Flash model."
                        "SAFETY","BLOCKLIST","PROHIBITED_CONTENT"->"Gemini blocked the request."
                        else->"Gemini returned no usable response. Try a different text model."})
                }
                text
            }
            Provider.CLAUDE->root.optJSONArray("content")?.let{parts->(0 until parts.length()).mapNotNull{parts.optJSONObject(it)?.optString("text")}.joinToString("")}.orEmpty()
            else->root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
        }
        require(result.isNotBlank()&&result!="null"){"Provider returned no usable text."}
        return Answer(result.take(50_000),"${settings.provider.label} · $model")
    }
    private fun parseResponse(raw:String):JSONObject=try{JSONObject(raw)}catch(e:Exception){throw IOException("Provider returned invalid JSON.")}
    private suspend fun execute(request:Request):String=suspendCancellableCoroutine{continuation->
        val call=client.newCall(request)
        continuation.invokeOnCancellation{call.cancel()}
        call.enqueue(object:Callback{
            override fun onFailure(call:Call,e:IOException){
                if(continuation.isActive)continuation.resumeWithException(IOException("Provider connection failed or timed out. Check internet and endpoint."))
            }
            override fun onResponse(call:Call,response:Response){
                response.use{
                    if(!continuation.isActive)return
                    if(!it.isSuccessful)continuation.resumeWithException(IOException(providerError(it.code)))
                    else try{
                        val source=it.body?.source()?:error("Empty response")
                        source.request(1_000_001)
                        if(source.buffer.size>1_000_000)error("Response exceeds size limit.")
                        continuation.resume(source.readUtf8())
                    }catch(e:Exception){if(continuation.isActive)continuation.resumeWithException(IOException("Invalid or oversized provider response."))}
                }
            }
        })
    }
}
