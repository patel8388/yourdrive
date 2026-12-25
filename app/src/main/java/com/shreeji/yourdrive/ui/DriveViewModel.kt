package com.shreeji.yourdrive.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.shreeji.yourdrive.ai.*
import com.shreeji.yourdrive.core.*
import com.shreeji.yourdrive.device.Workspace
import com.shreeji.yourdrive.device.ScreenPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class DriveViewModel(app:Application):AndroidViewModel(app) {
    private val prefs=app.getSharedPreferences("settings",0)
    private val vault=Vault(app)
    val gemma=GemmaEngine(app)
    val workspace=Workspace(app)
    private val router=Router(gemma,CloudClient(vault))
    private val runner=TaskRunner(router)
    private val mcp=McpClient(vault)
    var mode by mutableStateOf(runCatching{Policy.Mode.valueOf(prefs.getString("mode","LOCAL")!!)}.getOrDefault(Policy.Mode.LOCAL)); private set
    var provider by mutableStateOf(runCatching{Provider.valueOf(prefs.getString("provider","GEMINI")!!)}.getOrDefault(Provider.GEMINI));private set
    var model by mutableStateOf(prefs.getString("model",provider.defaultModel)?:provider.defaultModel)
    var customEndpoint by mutableStateOf(prefs.getString("endpoint","")?:"")
    var prompt by mutableStateOf("")
    var attached by mutableStateOf("")
    var attachedName by mutableStateOf("")
    var consent by mutableStateOf(false)
    var kind by mutableStateOf(TaskKind.ASK)
    var status by mutableStateOf("Ready")
    var busy by mutableStateOf(false);private set
    var results by mutableStateOf<TaskOutcome?>(null);private set
    var timeline by mutableStateOf<List<String>>(emptyList());private set
    var files by mutableStateOf(workspace.list());private set
    var localInstalled by mutableStateOf(gemma.installed);private set
    var info by mutableStateOf("");private set
    var discovery by mutableStateOf<McpDiscovery?>(null);private set
    var mcpResult by mutableStateOf("");private set
    var downloadLabel by mutableStateOf("");private set
    var downloadFraction by mutableStateOf<Float?>(null);private set
    private var job:Job?=null
    private var budget:TaskBudget?=null
    private var sequence=0
    fun selectMode(value:Policy.Mode){
        if(busy)return
        mode=value;consent=false;discovery=null;mcpResult=""
        prefs.edit().putString("mode",value.name).apply()
    }
    fun selectProvider(value:Provider){
        if(busy)return
        provider=value;model=value.defaultModel;consent=false
        prefs.edit().putString("provider",value.name).putString("model",model).apply()
    }
    fun saveCloud(key:String){
        if(busy)return
        try{
            if(key.isNotBlank())vault.put(provider.name,key.trim())
            prefs.edit().putString("provider",provider.name).putString("model",model.trim()).putString("endpoint",customEndpoint.trim()).apply()
            consent=false;info="Model settings saved. API keys are encrypted."
        }catch(e:Exception){info="Unable to save credential securely."}
    }
    fun removeKey(){if(!busy){vault.put(provider.name,"");consent=false;info="Credential removed."}}
    fun hasKey()=vault.get(provider.name)!=null
    private fun report(message:String){info=message}
    private fun launchWork(label:String, work:suspend ()->Unit){
        if(busy)return
        val ticket=++sequence
        busy=true; status=label;info=""
        job=viewModelScope.launch{
            try {work();if(ticket==sequence)status="Ready"}
            catch(e:CancellationException){if(ticket==sequence)status="Stopped";throw e}
            catch(e:Exception){if(ticket==sequence){status="Failed";info=e.message?.take(240)?:"Operation failed."}}
            catch(e:LinkageError){if(ticket==sequence){status="Failed";info="Native runtime is not compatible with this device."}}
            finally{if(ticket==sequence){busy=false;downloadLabel="";downloadFraction=null;localInstalled=gemma.installed}}
        }
    }
    fun importModel(uri:Uri,hash:String){launchWork("Verifying and importing local model"){
        gemma.importModel(uri,hash);localInstalled=gemma.installed;report("Local model imported and checksum verified.")
    }}
    fun installDefault(){launchWork("Downloading verified Gemma 4"){
        gemma.downloadDefault{bytes,total->
            withContext(Dispatchers.Main){
                downloadLabel="${bytes/1_000_000} MB" + if(total>0)" / ${total/1_000_000} MB" else ""
                downloadFraction=if(total>0)(bytes.toFloat()/total.toFloat()).coerceIn(0f,1f) else null
            }
        }
        localInstalled=gemma.installed;report("Default Gemma 4 is installed and SHA-256 verified. Ready for local inference.")
    }}
    fun deleteModel(){if(!busy){gemma.delete();localInstalled=gemma.installed;report("Local model removed.")}}
    fun attachFile(uri:Uri){launchWork("Reading selected text file"){
        val data=workspace.readText(uri);attached=data;attachedName="Selected text file";consent=false
        report("Text attached. Review it before enabling cloud processing.")
    }}
    fun attachText(text:String,label:String){if(!busy){attached=text.take(16_000);attachedName=label;consent=false}}
    fun clearAttachment(){attached="";attachedName="";consent=false;ScreenPreview.clear()}
    fun ocrImage(uri:Uri){
        if(busy)return
        val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        launchWork("Reading selected image"){
            try {
                val image=withContext(Dispatchers.IO){
                    val resolver=getApplication<Application>().contentResolver
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
                    require(bounds.outWidth>0 && bounds.outHeight>0){"Invalid image."}
                    var sample=1
                    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2000)sample*=2
                    val bitmap=resolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}
                        ?:error("Cannot open image.")
                    bitmap
                }
                val task=recognizer.process(InputImage.fromBitmap(image,0))
                // Await callback without a network model.
                val text=kotlinx.coroutines.suspendCancellableCoroutine<String>{cont->
                    task.addOnSuccessListener{if(cont.isActive)cont.resumeWith(Result.success(it.text))}
                        .addOnFailureListener{if(cont.isActive)cont.resumeWith(Result.failure(IllegalStateException("OCR failed.")))}
                        .addOnCompleteListener{image.recycle()}
                }
                attached=text.take(16_000);attachedName="Selected image OCR";consent=false
                report(if(text.isBlank())"No readable text was found." else "Local OCR ready for your review.")
            }finally{recognizer.close()}
        }
    }
    fun runTask(){
        if(busy||prompt.isBlank())return
        val task=prompt.trim();val context=attached
        val permitted=consent;val selected=mode;val selectedKind=kind;val settings=CloudSettings(provider,model,customEndpoint)
        consent=false;results=null;timeline=emptyList()
        val b=TaskBudget(6,2);budget=b
        launchWork("Starting task"){
            val outcome=runner.run(selected,permitted,settings,selectedKind,task,context,b){event->
                if(!b.isStopped()){timeline=timeline+event;status=event}
            }
            if(!b.isStopped()){results=outcome;report("Result ready. Review before using or sharing.")}
        }
    }
    fun stop(){
        budget?.stop()
        if(busy){status="Stopping…";job?.cancel();gemma.cancelDownload();info="Stopping task. No new task will start until cleanup completes."}
        else{status="Stopped";info="No task is running."}
    }
    override fun onCleared(){budget?.stop();gemma.cancelDownload();super.onCleared()}
    fun saveResult(){
        val result=results?.answer?.text?:return
        try{workspace.save("YourDrive",result);files=workspace.list();info="Draft saved in your private workspace."}
        catch(e:Exception){info="Draft could not be saved."}
    }
    fun loadDraft(file:File){
        if(!busy&&workspace.list().contains(file)) launchWork("Opening draft"){
            attached=withContext(Dispatchers.IO){file.readText().take(16_000)};attachedName=file.name;consent=false
            report("Draft attached.")
        }
    }
    fun clearPrivateData(){
        if(busy)return
        vault.clear();workspace.deleteAll();gemma.delete();files=workspace.list();localInstalled=false
        clearAttachment();prompt="";results=null;timeline=emptyList();discovery=null;mcpResult="";info="Local credentials, model and drafts cleared."
    }
    fun connectMcp(endpoint:String,token:String){
        if(busy||mode==Policy.Mode.LOCAL){info="Switch to Cloud or Hybrid mode for MCP.";return}
        val url=endpoint.trim()
        launchWork("Discovering MCP tools"){
            if(token.isNotBlank())mcp.saveToken(url,token.trim())
            discovery=mcp.list(url);mcpResult="";report("Discovered ${discovery?.tools?.size?:0} tools. Server annotations are not guarantees.")
        }
    }
    fun callMcp(tool:McpTool,args:String){
        val known=discovery?:return
        if(busy||Policy.decide(Policy.Action.MCP_CALL,true,true,mode)!=Policy.Decision.APPROVE)return
        launchWork("Calling approved read-only MCP tool"){mcpResult=mcp.call(known,tool,args);report("MCP response received. Treat it as untrusted data.")}
    }
}
