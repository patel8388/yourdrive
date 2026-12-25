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
import com.shreeji.yourdrive.agent.*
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
    private val cloud=CloudClient(vault)
    private val router=Router(gemma,cloud)
    private val runner=TaskRunner(router)
    private val mcp=McpClient(vault)
    var mode by mutableStateOf(runCatching{Policy.Mode.valueOf(prefs.getString("mode","LOCAL")!!)}.getOrDefault(Policy.Mode.LOCAL)); private set
    var provider by mutableStateOf(runCatching{Provider.valueOf(prefs.getString("provider","GEMINI")!!)}.getOrDefault(Provider.GEMINI));private set
    private val legacyProvider=prefs.getString("provider","GEMINI")
    private val legacyModel=prefs.getString("model",null)
    private fun savedModel(p:Provider):String{
        val legacy=if(legacyProvider==p.name)legacyModel else null
        val value=prefs.getString("model:${p.name}",legacy?:p.defaultModel)?:p.defaultModel
        return if(p==Provider.GEMINI&&value.removePrefix("models/")=="gemini-2.5-flash")"auto" else value
    }
    var model by mutableStateOf(savedModel(provider));private set
    var keySlot by mutableStateOf(prefs.getInt("slot:${provider.name}",1).coerceIn(1,3));private set
    var customEndpoint by mutableStateOf(prefs.getString("endpoint","")?:"");private set
    var credentialRevision by mutableStateOf(0);private set
    var availableModels by mutableStateOf<List<String>>(emptyList());private set
    var verifiedConnection by mutableStateOf("");private set
    private fun settings()=CloudSettings(provider,model,customEndpoint,keySlot)
    fun keyStatus(slot:Int=keySlot,p:Provider=provider):String{
        // Reading this state invalidates labels immediately on save and remove.
        @Suppress("UNUSED_VARIABLE") val revision=credentialRevision
        return runCatching{
            val name=CloudSettings(p,model,customEndpoint,slot).credentialName()
            when{vault.get(name)!=null->"Saved (encrypted)";vault.present(name)->"Unreadable — re-enter key";else->"Not saved"}
        }.getOrDefault("Enter valid HTTPS endpoint")
    }
    fun hasKey()=keyStatus()=="Saved (encrypted)"
    fun editModel(value:String){if(!busy){model=value.take(160);consent=false;verifiedConnection=""}}
    fun editEndpoint(value:String){if(!busy){customEndpoint=value.take(2048);consent=false;availableModels=emptyList();verifiedConnection="";credentialRevision++}}
    fun selectSlot(value:Int){
        if(busy||value !in 1..3)return
        keySlot=value;consent=false;availableModels=emptyList();verifiedConnection=""
        prefs.edit().putInt("slot:${provider.name}",value).apply();credentialRevision++
    }
    var prompt by mutableStateOf("")
    var attached by mutableStateOf("")
    var attachedName by mutableStateOf("")
    var consent by mutableStateOf(false)
    var kind by mutableStateOf(TaskKind.ASK)
    var status by mutableStateOf("Ready")
    private var workBusy by mutableStateOf(false)
    val busy:Boolean get()=workBusy||AgentBridge.state.value.running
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
    init{
        if(legacyModel!=null&&!prefs.contains("model:${provider.name}"))
            prefs.edit().putString("model:${provider.name}",model).apply()
    }
    fun selectMode(value:Policy.Mode){
        if(busy)return
        mode=value;consent=false;discovery=null;mcpResult=""
        prefs.edit().putString("mode",value.name).apply()
    }
    fun selectProvider(value:Provider){
        if(busy)return
        provider=value;model=savedModel(value);keySlot=prefs.getInt("slot:${value.name}",1).coerceIn(1,3)
        consent=false;availableModels=emptyList();verifiedConnection="";credentialRevision++
        prefs.edit().putString("provider",value.name).apply()
    }
    fun saveCloud(key:String):Boolean{
        if(busy)return false
        return try{
            val selected=settings()
            val name=selected.credentialName()
            val cleaned=key.trim()
            require(cleaned.isEmpty()||(cleaned.length<=4096&&cleaned.all{it.code in 33..126})){"API key must not contain spaces, line breaks or control characters."}
            check(prefs.edit().putString("provider",provider.name).putString("model:${provider.name}",model.trim())
                .putString("model",model.trim()).putInt("slot:${provider.name}",keySlot)
                .putString("endpoint",customEndpoint.trim()).commit()){"Cannot save provider settings."}
            if(cleaned.isNotBlank())vault.put(name,cleaned)
            check(vault.get(name)!=null){"Enter an API key first."}
            consent=false;credentialRevision++;verifiedConnection="";availableModels=emptyList()
            info="${provider.label} · Key $keySlot saved and encrypted. Run Test connection; use Cloud mode to use it."
            true
        }catch(e:Exception){
            credentialRevision++;info="Save unsuccessful. Key field kept for retry. Check the key format, endpoint and device secure storage."
            false
        }
    }
    fun removeKey(){
        if(busy)return
        try{
            vault.put(settings().credentialName(),"");credentialRevision++;consent=false;verifiedConnection="";availableModels=emptyList()
            info="Selected API key removed."
        }catch(e:Exception){info="Could not remove selected credential."}
    }
    fun refreshCloudModels(){
        if(busy||provider!=Provider.GEMINI||!hasKey())return
        val selected=settings()
        launchWork("Fetching Gemini models"){
            availableModels=cloud.listGemini(selected)
            report("Found ${availableModels.size} generateContent models. Select one or keep Auto. Listing alone does not verify inference.")
        }
    }
    fun testCloud(){
        if(busy||!hasKey())return
        val selected=settings()
        verifiedConnection=""
        launchWork("Testing ${selected.provider.label} · Key ${selected.slot}"){
            val answer=cloud.complete(selected,AgentProtocol.SYSTEM,PlannerCheck.prompt,1024)
            verifiedConnection=PlannerCheck.result(answer.text,answer.source+" · Key "+selected.slot)
            report(verifiedConnection)
        }
    }
    fun testLocalActions(){
        if(busy||!localInstalled)return
        launchWork("Testing local action planning"){
            val answer=gemma.complete(AgentProtocol.SYSTEM,PlannerCheck.prompt)
            report(PlannerCheck.result(answer.text,answer.source))
        }
    }
    fun activateCloud():Boolean{
        if(busy||!hasKey())return false
        return try{
            val id=settings().normalizedModel()
            check(prefs.edit().putString("model:${provider.name}",id).putString("endpoint",customEndpoint.trim())
                .putInt("slot:${provider.name}",keySlot).commit()){"Cannot save model settings."}
            model=id;selectMode(Policy.Mode.CLOUD)
            info="Cloud active: ${provider.label} · Key $keySlot. Confirm each request before sharing."
            true
        }catch(e:Exception){info="Choose a valid model ID or Auto and save settings.";false}
    }
    private fun report(message:String){info=message}
    private fun launchWork(label:String, work:suspend ()->Unit){
        if(busy)return
        val ticket=++sequence
        workBusy=true; status=label;info=""
        job=viewModelScope.launch{
            try {work();if(ticket==sequence)status="Ready"}
            catch(e:CancellationException){if(ticket==sequence)status="Stopped";throw e}
            catch(e:Exception){if(ticket==sequence){status="Failed";info=e.message?.take(240)?:"Operation failed."}}
            catch(e:LinkageError){if(ticket==sequence){status="Failed";info="Native runtime is not compatible with this device."}}
            finally{if(ticket==sequence){workBusy=false;downloadLabel="";downloadFraction=null;localInstalled=gemma.installed}}
        }
    }
    fun importModel(uri:Uri,hash:String){launchWork("Verifying and importing local model"){
        gemma.importModel(uri,hash);localInstalled=gemma.installed;report("Local model imported and checksum verified.")
    }}
    fun installModel(selected:LocalModel){launchWork("Downloading ${selected.label}"){
        gemma.download(selected){bytes,total->
            withContext(Dispatchers.Main){
                downloadLabel="${bytes/1_000_000} MB" + if(total>0)" / ${total/1_000_000} MB" else ""
                downloadFraction=if(total>0)(bytes.toFloat()/total.toFloat()).coerceIn(0f,1f) else null
            }
        }
        localInstalled=gemma.installed;report("${selected.label} installed and SHA-256 verified. Ready for local inference.")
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
    fun phoneAgentCloud()=mode==Policy.Mode.CLOUD||(mode==Policy.Mode.HYBRID&&!localInstalled)
    fun phoneAgentEngine()=if(phoneAgentCloud())provider.label+" · Key "+keySlot else gemma.activeLabel+" (local)"
    fun phoneAgentReady()=if(phoneAgentCloud())hasKey() else localInstalled
    fun startPhoneTask(target:AgentTarget,task:String,drafts:Boolean,send:Boolean,cloudApproved:Boolean):Boolean{
        val routine=Routine.parse(task,target)
        if(busy||!DeviceAgent.available||!AgentBridge.state.value.connected||(routine==null&&!phoneAgentReady()))return false
        if(task.isBlank()||task.length>600||AgentProtocol.unsafeTask(task)){
            info="Task is empty, too long, or involves a protected action.";return false
        }
        val isCloud=routine==null&&phoneAgentCloud()
        if(isCloud&&!cloudApproved){info="Cloud screen processing was not authorized.";return false}
        val selected=if(isCloud)Policy.Mode.CLOUD else Policy.Mode.LOCAL
        val config=settings()
        val budget=TaskBudget(10,0)
        val request=AgentRequest(target,task,drafts,send&&drafts,if(routine==null)phoneAgentEngine() else "Built-in local",routine){system,input->
            router.complete(selected,isCloud&&cloudApproved,config,system,input,budget).text
        }
        val started=AgentBridge.start(request)
        if(!started)info="Unable to start visible device controls. Connect the service and try again."
        else info=""
        return started
    }
    fun runTask(){
        if(busy||prompt.isBlank())return
        val task=prompt.trim();val context=attached
        val permitted=consent;val selected=mode;val selectedKind=kind;val settings=settings()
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
        if(AgentBridge.state.value.running){AgentBridge.stop();return}
        budget?.stop()
        if(busy){status="Stopping…";job?.cancel();gemma.cancelDownload();info="Stopping task. No new task will start until cleanup completes."}
        else{status="Stopped";info="No task is running."}
    }
    override fun onCleared(){AgentBridge.stop();budget?.stop();gemma.cancelDownload();super.onCleared()}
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
        try{vault.clear()}catch(e:Exception){info="Unable to remove encrypted credentials; no other data was cleared.";return}
        credentialRevision++;verifiedConnection="";availableModels=emptyList()
        workspace.deleteAll();gemma.delete();files=workspace.list();localInstalled=false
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
