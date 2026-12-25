package com.shreeji.yourdrive.device

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.shreeji.yourdrive.core.Policy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class Workspace(private val context: Context) {
    private val drafts = File(context.filesDir,"drafts").apply { mkdirs() }
    suspend fun readText(uri:Uri):String = withContext(Dispatchers.IO) {
        val type=context.contentResolver.getType(uri).orEmpty()
        require(type.startsWith("text/") || type=="application/json") { "Select a plain-text or JSON file. PDF and image OCR have separate workflows." }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer=ByteArray(64*1024+1);var count=0
            while(count<buffer.size){val n=stream.read(buffer,count,buffer.size-count);if(n<0)break;count+=n}
            require(count<=64*1024) { "Text file is larger than 64 KB." }
            val text=buffer.copyOf(count).toString(Charsets.UTF_8)
            require(!text.contains('\u0000')) { "Binary file cannot be attached as text." }
            text.take(16_000)
        } ?: error("Cannot open selected file.")
    }
    fun save(title:String,text:String):File {
        require(Policy.allowedName(title) && text.isNotBlank() && text.length <= 50_000) { "Invalid draft." }
        return File(drafts,"${title}_${UUID.randomUUID().toString().take(8)}.txt").apply { writeText(text) }
    }
    fun list():List<File> = drafts.listFiles()?.filter { it.isFile && it.extension=="txt" }?.sortedByDescending { it.lastModified() } ?: emptyList()
    fun share(file:File):Uri {
        require(file.canonicalFile.parentFile==drafts.canonicalFile)
        return FileProvider.getUriForFile(context,"${context.packageName}.files",file)
    }
    fun deleteAll() { list().forEach { it.delete() } }
}
