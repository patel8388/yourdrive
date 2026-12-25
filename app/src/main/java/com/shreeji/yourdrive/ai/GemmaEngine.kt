package com.shreeji.yourdrive.ai

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import java.util.concurrent.TimeUnit

class GemmaEngine(private val context: Context) {
    private val directory = File(context.filesDir,"models").apply { mkdirs() }
    private val model = File(directory,"gemma.litertlm")
    private val preferences=context.getSharedPreferences("local_model",Context.MODE_PRIVATE)
    private val profile:LocalModel? get(){
        if(!installed)return null
        val saved=preferences.getString("profile",null)
        return LocalModel.entries.firstOrNull{it.name==saved && (it.expectedBytes==0L||it.expectedBytes==model.length())}
    }
    val activeLabel:String get()=if(!installed)"No local model" else profile?.label?:"Previously imported local model"
    val activeProfile:LocalModel? get()=profile
    val installed: Boolean get() = model.isFile && model.length()>0
    val modelBytes: Long get() = if(installed) model.length() else 0
    fun deviceInfo(): String {
        val mem = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mem)
        return "Android ${Build.VERSION.RELEASE} · ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"} · RAM ${mem.totalMem/1_073_741_824} GB · free storage ${directory.usableSpace/1_073_741_824} GB"
    }
    suspend fun importModel(uri: Uri, expected: String) = withContext(Dispatchers.IO) {
        require(expected.matches(Regex("[a-fA-F0-9]{64}"))) { "Enter the trusted model SHA-256 checksum." }
        require(Build.SUPPORTED_ABIS.contains("arm64-v8a")) { "ARM64 hardware required for this build." }
        val temp = File(directory,"import.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var bytes = 0L
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    val buffer=ByteArray(128*1024)
                    while(true) {
                        ensureActive()
                        val n=input.read(buffer)
                        if(n<0) break
                        bytes += n
                        require(bytes <= 12L*1024*1024*1024) { "Model exceeds import size limit." }
                        require(directory.usableSpace > 64L*1024*1024) { "Insufficient free storage." }
                        digest.update(buffer,0,n); output.write(buffer,0,n)
                    }
                }
            } ?: error("Cannot open the selected model.")
            val actual=digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            require(actual.equals(expected,true) && bytes>0) { "Checksum mismatch; model was not installed." }
            require(temp.renameTo(model)) { "Model install failed." }
            preferences.edit().remove("profile").commit()
        } finally { temp.delete() }
    }
    @Volatile private var transfer:Call?=null
    fun cancelDownload(){transfer?.cancel()}
    suspend fun download(selected:LocalModel,progress:suspend (Long,Long)->Unit) = withContext(Dispatchers.IO){
        require(Build.SUPPORTED_ABIS.contains("arm64-v8a")){"ARM64 hardware required."}
        require(directory.usableSpace>=selected.minFreeBytes){"At least ${selected.minFreeBytes/1_000_000} MB free internal storage is needed."}
        val temporary=File.createTempFile("gemma-",".part",directory)
        val digest=MessageDigest.getInstance("SHA-256")
        val http=OkHttpClient.Builder().followSslRedirects(false).connectTimeout(30,TimeUnit.SECONDS)
            .readTimeout(45,TimeUnit.SECONDS).build()
        val call=http.newCall(Request.Builder().url(selected.url).build())
        transfer=call
        try{
            ensureActive()
            call.execute().use{response->
                require(response.isSuccessful && response.request.url.isHttps){"Model download failed (HTTP ${response.code})."}
                val body=response.body?:error("Model download is empty.")
                val total=body.contentLength()
                require(selected.expectedBytes==0L||total<0||total==selected.expectedBytes){"Unexpected model download size."}
                require(total<=4_000_000_000L){"Unexpected model size."}
                var bytes=0L
                var last=0L
                body.byteStream().use{input->
                    temporary.outputStream().buffered().use{output->
                        val buffer=ByteArray(128*1024)
                        while(true){
                            ensureActive()
                            val n=input.read(buffer)
                            if(n<0)break
                            bytes+=n
                            require(bytes<=4_000_000_000L && directory.usableSpace>64L*1024*1024){"Model exceeds storage limit."}
                            digest.update(buffer,0,n);output.write(buffer,0,n)
                            if(bytes-last>=8_000_000L){progress(bytes,total);last=bytes}
                        }
                    }
                }
                require(bytes>0 && (total<0||bytes==total) && (selected.expectedBytes==0L||bytes==selected.expectedBytes)){"Incomplete model download."}
                val actual=digest.digest().joinToString(""){"%02x".format(it.toInt() and 0xff)}
                require(actual==selected.sha256){"Downloaded model checksum mismatch; no model installed."}
                ensureActive()
                require(temporary.renameTo(model)){"Can’t install downloaded model."}
                preferences.edit().putString("profile",selected.name).commit()
                progress(bytes,bytes)
            }
        }finally{transfer=null;temporary.delete();http.dispatcher.cancelAll();http.connectionPool.evictAll()}
    }
    fun delete() { model.delete(); if(!model.exists())preferences.edit().remove("profile").apply() }
    suspend fun complete(instruction:String, prompt:String): Answer = withContext(Dispatchers.IO) {
        require(installed) { "Install a local model or import a compatible LiteRT-LM model first." }
        val selected=profile
        require(prompt.length<=(selected?.maxPromptChars?:12000)){"This request is too long for the selected local profile. Shorten it or choose a larger model."}
        val memory=ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        require(!memory.lowMemory && memory.availMem>400L*1024*1024) { "Low memory; close other applications or select a smaller model." }
        val config=EngineConfig(modelPath=model.absolutePath, backend=Backend.CPU(), cacheDir=context.cacheDir.absolutePath, maxNumTokens=selected?.tokens?:4096)
        Engine(config).use { engine ->
            engine.initialize()
            val conversationConfig=ConversationConfig(systemInstruction=Contents.of(instruction),automaticToolCalling=false)
            engine.createConversation(conversationConfig).use { conversation ->
                val output=StringBuilder()
                conversation.sendMessageAsync(prompt.take(12_000)).collect { message ->
                    ensureActive()
                    output.append(message.toString())
                    require(output.length<=50_000) { "Local response exceeds output limit." }
                }
                require(output.isNotBlank()) { "Local model returned no text." }
                Answer(output.toString(),"$activeLabel / LiteRT-LM (local)")
            }
        }
    }
}
