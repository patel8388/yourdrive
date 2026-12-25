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

/** Import a user-selected, verified LiteRT-LM artifact; no unreviewed download or execution. */
class GemmaEngine(private val context: Context) {
    private val directory = File(context.filesDir,"models").apply { mkdirs() }
    private val model = File(directory,"gemma.litertlm")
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
        } finally { temp.delete() }
    }
    fun delete() { model.delete() }
    suspend fun complete(instruction:String, prompt:String): Answer = withContext(Dispatchers.IO) {
        require(installed) { "Import a compatible Gemma 4 LiteRT-LM model first." }
        val memory=ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        require(!memory.lowMemory && memory.availMem>400L*1024*1024) { "Low memory; close other applications or select a smaller model." }
        val config=EngineConfig(modelPath=model.absolutePath, backend=Backend.CPU(), cacheDir=context.cacheDir.absolutePath, maxNumTokens=4096)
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
                Answer(output.toString(),"Gemma 4 / LiteRT-LM (local)")
            }
        }
    }
}
