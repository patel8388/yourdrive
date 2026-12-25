package com.shreeji.yourdrive.ai

import com.shreeji.yourdrive.core.Policy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit

data class McpTool(val name:String,val description:String,val readOnly:Boolean)
data class McpDiscovery(val endpoint:String,val tools:List<McpTool>)

/** Restricted stateless HTTP MCP client. Never auto-invoked by a model. */
class McpClient(private val vault:Vault){
    private val http=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).callTimeout(45,TimeUnit.SECONDS).build()
    fun saveToken(url:String, token:String){
        require(Policy.validHttpsUrl(url) && !url.contains('#')) { "Enter a valid HTTPS MCP endpoint." }
        vault.put("mcp:$url",token)
    }
    suspend fun list(endpoint:String):McpDiscovery{
        val result=request(endpoint,"tools/list",JSONObject())
        val array=result.optJSONArray("tools")?:JSONArray()
        val tools=(0 until minOf(array.length(),100)).mapNotNull { i ->
            val raw=array.optJSONObject(i)?:return@mapNotNull null
            val name=raw.optString("name")
            if(!name.matches(Regex("[A-Za-z0-9_.-]{1,128}"))) return@mapNotNull null
            McpTool(name,raw.optString("description").take(500),raw.optJSONObject("annotations")?.optBoolean("readOnlyHint",false)==true)
        }
        return McpDiscovery(endpoint,tools)
    }
    suspend fun call(discovery:McpDiscovery, proposed:McpTool, rawArgs:String):String{
        require(proposed.readOnly && discovery.tools.contains(proposed)){"Only discovered tools marked read-only can be requested."}
        require(rawArgs.length<=8000){"Arguments too long."}
        val args=JSONTokener(rawArgs).nextValue()
        require(args is JSONObject){"Arguments must be a JSON object."}
        return request(discovery.endpoint,"tools/call",JSONObject().put("name",proposed.name).put("arguments",args)).toString(2).take(16_000)
    }
    private suspend fun request(endpoint:String,method:String,params:JSONObject):JSONObject=withContext(Dispatchers.IO){
        require(Policy.validHttpsUrl(endpoint)&&!endpoint.contains('#')){"Only a valid HTTPS MCP endpoint is allowed."}
        val meta=JSONObject().put("io.modelcontextprotocol/protocolVersion","2026-07-28")
            .put("io.modelcontextprotocol/clientInfo",JSONObject().put("name","YourDrive").put("version","0.1.0"))
            .put("io.modelcontextprotocol/clientCapabilities",JSONObject())
        val body=JSONObject().put("jsonrpc","2.0").put("id",1).put("method",method).put("params",params.put("_meta",meta))
        val b=Request.Builder().url(endpoint).header("Accept","application/json, text/event-stream")
            .header("MCP-Protocol-Version","2026-07-28").header("Mcp-Method",method)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        if(method=="tools/call")b.header("Mcp-Name",params.getString("name"))
        vault.get("mcp:$endpoint")?.let { b.header("Authorization","Bearer $it") }
        http.newCall(b.build()).execute().use { r ->
            require(r.isSuccessful){"MCP returned HTTP ${r.code}; verify protocol version and credentials."}
            val source=r.body?.source()?:error("Empty MCP response.")
            val parsed=if(r.header("Content-Type").orEmpty().contains("text/event-stream")){
                var match:JSONObject?=null;var total=0L;val event=StringBuilder()
                while(match==null && !source.exhausted()){
                    val line=source.readUtf8LineStrict(65536);total+=line.length
                    require(total<=1_000_000){"MCP response exceeded size limit."}
                    if(line.startsWith("data:"))event.append(line.substringAfter("data:").trimStart()).append('\n')
                    else if(line.isEmpty()&&event.isNotEmpty()){
                        val candidate=runCatching{JSONObject(event.toString())}.getOrNull();event.clear()
                        if(candidate?.optInt("id")==1)match=candidate
                    }
                }
                match?:error("No MCP response for request.")
            }else{
                source.request(1_000_001);require(source.buffer.size<=1_000_000){"MCP response exceeded size limit."}
                JSONObject(source.readUtf8())
            }
            require(parsed.optInt("id")==1 && !parsed.has("error")){"MCP server returned an error or mismatched response."}
            parsed.getJSONObject("result")
        }
    }
}
