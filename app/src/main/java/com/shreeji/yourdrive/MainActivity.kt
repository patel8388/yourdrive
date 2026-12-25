package com.shreeji.yourdrive

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shreeji.yourdrive.ai.LocalModel
import com.shreeji.yourdrive.agent.*
import com.shreeji.yourdrive.device.LocalSpeech
import com.shreeji.yourdrive.device.PhoneActions
import com.shreeji.yourdrive.core.PhoneCommand
import com.shreeji.yourdrive.ai.Provider
import com.shreeji.yourdrive.core.Policy
import com.shreeji.yourdrive.core.TaskKind
import com.shreeji.yourdrive.device.ScreenCaptureService
import com.shreeji.yourdrive.device.ScreenPreview
import com.shreeji.yourdrive.ui.DriveViewModel
import java.util.Locale

private val Midnight=Color(0xFF0B1324)
private val Panel=Color(0xFF152337)
private val Mint=Color(0xFF41E3BD)
private val Muted=Color(0xFFB5C5D7)
private val DarkColors=darkColorScheme(primary=Mint,onPrimary=Midnight,secondary=Mint,background=Midnight,
    onBackground=Color.White,surface=Panel,onSurface=Color.White,surfaceVariant=Color(0xFF21334D),onSurfaceVariant=Muted)

class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme=DarkColors){YourDriveApp()} }
    }
}

private enum class Screen(val label:String,val glyph:String) { AGENT("Agent","✦"), HOME("Ask","◉"), MODELS("Models","◇"), WORKSPACE("Files","▤"), TOOLS("Tools","⊕"), PRIVACY("Privacy","◎") }
private data class Confirm(val title:String,val detail:String,val label:String,val run:()->Unit)

@Composable
private fun YourDriveApp(vm:DriveViewModel=viewModel()){
    val context=LocalContext.current
    var page by remember { mutableStateOf(if(DeviceAgent.available)Screen.AGENT else Screen.HOME) }
    val agentState by AgentBridge.state.collectAsState()
    var confirmation by remember { mutableStateOf<Confirm?>(null) }
    var hash by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    val tts=remember{TextToSpeech(context.applicationContext){status->ttsReady=status==TextToSpeech.SUCCESS}}
    DisposableEffect(Unit){onDispose{tts.stop();tts.shutdown()}}
    val preview by ScreenPreview.state.collectAsState()
    var speechError by remember{mutableStateOf("")}
    var listening by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf(false) }
    var autoSpeak by remember { mutableStateOf(true) }
    var language by remember { mutableStateOf("en-IN") }
    var actionStatus by remember { mutableStateOf("") }
    val localSpeech=remember(context){LocalSpeech(context)}
    fun stopVoice(){localSpeech.stop();listening=false;tts.stop()}
    DisposableEffect(context,localSpeech){
        val owner=context as? LifecycleOwner
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){stopVoice()}}
        owner?.lifecycle?.addObserver(observer)
        onDispose{owner?.lifecycle?.removeObserver(observer);localSpeech.stop()}
    }
    fun installProfile(profile:LocalModel){
        confirmation=Confirm("Install ${profile.label} locally","Download ${profile.sizeLabel} over HTTPS; ${profile.minFreeBytes/1_000_000} MB free storage recommended for installation. The new model replaces the current one only after SHA-256 verification. Model inference then runs locally.","Download",{vm.installModel(profile)})
    }
    var chosenApp by remember { mutableStateOf<AgentTarget?>(null) }
    var drafts by remember { mutableStateOf(true) }
    var send by remember { mutableStateOf(false) }
    fun startDeviceTask(task:String){
        page=Screen.AGENT
        if(task.length>600){speechError="Shorten the task to 600 characters.";return}
        val apps=TaskRouting.targets(task)
        if(apps.size>1){speechError="This session can operate one app. Name just one app.";return}
        val chosen=apps.singleOrNull()?:chosenApp
        val pm=context.packageManager
        if(chosen==null){
            val name=TaskRouting.openName(task)
            if(name!=null){
                // Resolve exact launcher labels locally. No app list is passed to a model.
                val launchers=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val matches=pm.queryIntentActivities(launchers,0).filter{it.loadLabel(pm).toString().equals(name,true)}
                val match=matches.singleOrNull()
                if(match==null){speechError="No unique installed app named $name. Use the exact launcher name.";return}
                val component=android.content.ComponentName(match.activityInfo.packageName,match.activityInfo.name)
                confirmation=Confirm("Open $name?",match.activityInfo.packageName,"Open",{
                    runCatching{context.startActivity(Intent.makeMainActivity(component))}.onSuccess{actionStatus="Launch requested for $name."}
                        .onFailure{speechError="Android could not launch $name."}
                })
                return
            }
            speechError="Name the app in your command or select it below.";return
        }
        val intent=pm.getLaunchIntentForPackage(chosen.pkg)
        if(intent==null){speechError="Could not find ${chosen.label} on this device.";return}
        if(TaskRouting.isLaunch(task,chosen)){
            runCatching{context.startActivity(intent)}.onSuccess{actionStatus="Launch requested for ${chosen.label}."}
                .onFailure{speechError="Android could not launch ${chosen.label}."}
            return
        }
        if(AgentProtocol.unsafeTask(task)){speechError="This task involves a protected action.";return}
        val query=TaskRouting.search(task,chosen)
        val base=when(chosen.pkg){
            "com.google.android.apps.maps"->"geo:0,0?q="
            "com.google.android.youtube"->"https://www.youtube.com/results?search_query="
            "com.android.chrome"->"https://www.google.com/search?q="
            else->null
        }
        if(query!=null&&base!=null){
            confirmation=Confirm("Search ${chosen.label}?","Send this search to ${chosen.label}\n$query","Search",{
                val search=Intent(Intent.ACTION_VIEW,Uri.parse(base+Uri.encode(query))).setPackage(chosen.pkg)
                runCatching{context.startActivity(search)}.onSuccess{actionStatus="Search opened in ${chosen.label}."}
                    .onFailure{speechError="This version of ${chosen.label} cannot handle the search link."}
            })
            return
        }
        if(!AgentBridge.state.value.connected){speechError="Enable device controls below, then run this task again.";return}
        val routine=Routine.parse(task,chosen)
        if(routine==null&&!vm.phoneAgentReady()){speechError="This task needs a planner. Choose a local model or cloud key in Models.";return}
        val cloud=routine==null&&vm.phoneAgentCloud()
        val allowDraft=drafts
        val allowSend=send&&drafts
        if(routine?.kind==RoutineKind.CHAT_SEND&&!allowSend){speechError="Enable sending below. You will review the exact message before it goes out.";return}
        if(routine?.kind==RoutineKind.CHAT_DRAFT&&!allowDraft){speechError="Enable drafts below to enter text.";return}
        val disclosure=when{
            routine!=null->"Built-in controls process visible text on this phone. No model or API key required."
            cloud->"Your task and visible accessible text, including unrelated messages on screen, will go to ${vm.provider.label} at each step."
            else->"The on-device model will process visible app text. No cloud fallback."
        }
        confirmation=Confirm("Run in ${chosen.label}?","$task\n\n$disclosure\n\nUp to 10 steps or 5 minutes. Use Stop anytime. Drafts and sending require approval.","Run task",{
            stopVoice();speechError=""
            if(vm.startPhoneTask(chosen,task,allowDraft,allowSend,cloud)){
                send=false
                runCatching{context.startActivity(intent)}.onFailure{AgentBridge.stop();speechError="Unable to launch the selected app."}
            }else speechError="Could not start. Check your controls and model settings."
        })
    }
    fun submitRequest(text:String){
        if(vm.busy||text.isBlank())return
        vm.prompt=text.trim().take(12000);vm.consent=false;transcript=vm.prompt;actionStatus="";speechError=""
        val targets=TaskRouting.targets(vm.prompt)
        val command=PhoneCommand.parse(vm.prompt)
        if(DeviceAgent.available&&command?.kind!=PhoneCommand.Kind.WEBSITE&&(targets.isNotEmpty()||command==null&&(page==Screen.AGENT||TaskRouting.openName(vm.prompt)!=null))){
            startDeviceTask(vm.prompt)
            return
        }
        if(command!=null){
            val capability=when(command.kind){
                PhoneCommand.Kind.APP->Policy.Action.OPEN_APP
                PhoneCommand.Kind.WEBSITE->Policy.Action.OPEN_HTTPS
                PhoneCommand.Kind.TIMER->Policy.Action.SET_TIMER
            }
            if(Policy.decide(capability,true,true,vm.mode)!=Policy.Decision.APPROVE){speechError="Phone action not permitted.";return}
            confirmation=Confirm("Review phone action",command.description(),"Open",{
                actionStatus=PhoneActions.open(context,command)
            });return
        }
        if(TaskRouting.looksLikeTask(vm.prompt)&&(!DeviceAgent.available||vm.prompt.startsWith("open ",true))&&
            (targets.isNotEmpty()||vm.prompt.startsWith("open ",true))){
            speechError=if(DeviceAgent.available)"Choose a supported app in Agent." else "Standard edition has no phone controls. Install YourDrive Device Agent for in-app tasks."
            return
        }
        when(vm.mode){
            Policy.Mode.LOCAL -> if(vm.localInstalled)vm.runTask()else{
                speechError="Choose a lightweight or full local model, or set up a cloud key.";page=Screen.MODELS
            }
            else -> {
                if(vm.mode==Policy.Mode.HYBRID&&vm.localInstalled){vm.runTask()}
                else if(!vm.hasKey()){speechError="Save an API key for the selected provider and key slot first.";page=Screen.MODELS}
                else confirmation=Confirm("Allow cloud processing?","Send this request and any attached text to ${vm.provider.label}. This is not on-device inference.","Send",{
                    vm.consent=true;vm.runTask()
                })
            }
        }
    }
    fun startLocalVoice(){
        if(vm.busy)return
        tts.stop();speechError="";listening=true;transcript=""
        localSpeech.start(language,{transcript=it},{text->listening=false;submitRequest(text)},{message->listening=false;speechError=message})
    }
    val microphone=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted)startLocalVoice()else speechError="Microphone permission was not granted. You can type instead."
    }
    val voice=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        if(r.resultCode==Activity.RESULT_OK){
            val text=r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if(!text.isNullOrBlank())submitRequest(text)
        }
    }
    val pickText=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri->uri?.let(vm::attachFile)}
    val pickImage=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let(vm::ocrImage)}
    val pickModel=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let{vm.importModel(it,hash.trim())}}
    val capture=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        val data=r.data
        if(r.resultCode==Activity.RESULT_OK&&data!=null){
            runCatching { context.startForegroundService(Intent(context,ScreenCaptureService::class.java).putExtra("permission",data).putExtra("result",r.resultCode)) }
                .onFailure{speechError="Unable to start screen sharing."}
        }
    }
    fun launchCapture(){
        val manager=context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        runCatching{capture.launch(manager.createScreenCaptureIntent())}.onFailure{speechError="Screen sharing unavailable."}
    }
    fun launchVoice(){
        val i=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
        runCatching{voice.launch(i)}.onFailure{speechError="No speech recognition provider is installed."}
    }
    fun speak(text:String){
        if(!ttsReady){speechError="Text-to-speech not ready.";return}
        val offline=tts.voices?.firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language==Locale.forLanguageTag(language).language}
        if(offline==null){speechError="No offline speech voice is installed for this language.";return}
        tts.voice=offline;tts.speak(text.take(3500),TextToSpeech.QUEUE_FLUSH,null,"yourdrive-response")
    }
    fun openHttps(url:String){
        if(!Policy.validHttpsUrl(url)){speechError="Enter a valid HTTPS link.";return}
        runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{speechError="No browser is available."}
    }
    LaunchedEffect(vm.results){if(vm.results!=null && autoSpeak && page==Screen.HOME)speak(vm.results!!.answer.text)}
    Scaffold(containerColor=Midnight,
        bottomBar={
            NavigationBar(containerColor=Panel){
                Screen.entries.filter{DeviceAgent.available||it!=Screen.AGENT}.forEach{s->NavigationBarItem(selected=page==s,onClick={if(page!=s){stopVoice();page=s}},
                    icon={Text(s.glyph,fontSize=21.sp,fontWeight=FontWeight.Bold)},label={Text(s.label,fontSize=11.sp)},
                    colors=NavigationBarItemDefaults.colors(indicatorColor=Color(0xFF25534E),selectedIconColor=Mint,selectedTextColor=Mint))}
            }
        }
    ){padding->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Image(painterResource(R.drawable.ic_yourdrive),contentDescription="YourDrive logo",modifier=Modifier.size(48.dp))
                Column(Modifier.weight(1f)){Text(if(DeviceAgent.available)"YourDrive Agent" else "YourDrive Standard",fontSize=21.sp,fontWeight=FontWeight.Bold)
                    Text(if(DeviceAgent.available)"Phone controls" else "Voice and text only",fontSize=12.sp,color=Muted)}
                Pill(vm.mode.name.lowercase().replaceFirstChar{it.uppercase()})
            }
            if(vm.busy&&!agentState.running){
                val fraction=vm.downloadFraction
                if(fraction!=null)LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth(),color=Mint,trackColor=Panel)
                else LinearProgressIndicator(Modifier.fillMaxWidth(),color=Mint,trackColor=Panel)
                if(vm.downloadLabel.isNotBlank())Text(vm.downloadLabel,color=Muted,fontSize=13.sp)
                Row(verticalAlignment=Alignment.CenterVertically){Text(vm.status,Modifier.weight(1f),color=Mint);OutlinedButton(onClick=vm::stop){Text("Stop")}}
            }
            if(vm.info.isNotBlank()) Text(vm.info,color=Muted,fontSize=13.sp)
            if(speechError.isNotBlank())Text(speechError,color=MaterialTheme.colorScheme.error,fontSize=13.sp)
            when(page){
                Screen.AGENT->{
                    val inferred=TaskRouting.targets(vm.prompt).singleOrNull()
                    val target=inferred?:chosenApp
                    val builtIn=target?.let{Routine.parse(vm.prompt,it)!=null||TaskRouting.isLaunch(vm.prompt,it)}==true
                    var appMenu by remember{mutableStateOf(false)}
                    Text(if(listening)"Listening…" else if(agentState.running)agentState.stage else "What should I do?",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold)
                    if(actionStatus.isNotBlank())Text(actionStatus,color=Mint)
                    if(agentState.running||agentState.result.isNotBlank())Section("Latest task"){
                        if(agentState.result.isNotBlank()){
                            Text(agentState.result)
                            TextButton(onClick={speak(agentState.result)}){Text("Read result aloud")}
                        }
                        if(agentState.running)Button(onClick={AgentBridge.stop()}){Text("Stop task")}
                        agentState.events.takeLast(4).forEach{Text(it,color=Muted,fontSize=12.sp)}
                    }
                    Section("Phone task"){
                        Button(onClick={
                            if(listening)stopVoice()
                            else if(localSpeech.available()){
                                if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)startLocalVoice()
                                else microphone.launch(Manifest.permission.RECORD_AUDIO)
                            }else confirmation=Confirm("Android speech provider","On-device speech is unavailable; external Android voice provider may use the internet.","Use provider",::launchVoice)
                        },enabled=!vm.busy,modifier=Modifier.fillMaxWidth().height(52.dp)){Text(if(listening)"Stop listening" else "Speak task")}
                        if(listening)Text(transcript,color=Mint)
                        OutlinedTextField(vm.prompt,{vm.prompt=it.take(600);speechError="";actionStatus=""},Modifier.fillMaxWidth(),
                            label={Text("Command")},placeholder={Text("Read the latest message from Asha on WhatsApp")},minLines=2,enabled=!vm.busy&&!listening)
                        Button(onClick={submitRequest(vm.prompt)},enabled=!vm.busy&&!listening&&vm.prompt.isNotBlank(),modifier=Modifier.fillMaxWidth().height(52.dp)){
                            Text("Run task"+(target?.let{" · ${it.label}"}?:""))
                        }
                        Text(if(builtIn)"Built-in task · no model needed" else if(vm.phoneAgentReady())vm.phoneAgentEngine() else "Open apps and run built-in tasks without a model",color=Mint,fontSize=13.sp)
                        Box{
                            OutlinedButton(onClick={appMenu=true},enabled=!vm.busy){Text(inferred?.let{"Detected · ${it.label}"}?:chosenApp?.label?:"Select app if unnamed")}
                            DropdownMenu(appMenu,{appMenu=false},modifier=Modifier.heightIn(max=380.dp)){
                                DropdownMenuItem(text={Text("Auto-detect")},onClick={chosenApp=null;appMenu=false})
                                AgentTargets.all.forEach{app->
                                    val installed=context.packageManager.getLaunchIntentForPackage(app.pkg)!=null
                                    DropdownMenuItem(text={Text(app.label+if(installed)"" else " (not installed)")},enabled=installed,onClick={chosenApp=app;appMenu=false})
                                }
                            }
                        }
                        FlowModes(listOf("English","Hindi","Gujarati"),when(language){"hi-IN"->"Hindi";"gu-IN"->"Gujarati";else->"English"},!listening&&!vm.busy){
                            language=when(it){"Hindi"->"hi-IN";"Gujarati"->"gu-IN";else->"en-IN"}
                        }
                    }
                    Pill(if(agentState.connected)"Controls connected" else "Controls off · opening apps still works")
                    if(!agentState.connected)Section("Enable device controls"){
                        Text("This direct-install edition needs Android Accessibility access. Only an explicitly started task reads the selected app; no background monitoring. You can disable the service in Android settings or stop any session.",fontSize=13.sp)
                        Button(onClick={
                            confirmation=Confirm("Enable YourDrive controls?","Android will open Accessibility settings. Enable YourDrive Device Agent Controls only if you consent to visible UI access for tasks in the selected app. You can revoke it at any time.","Open settings",{
                                runCatching{context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))}
                                    .onFailure{speechError="Accessibility settings unavailable."}
                            })
                        },enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Open Accessibility settings")}
                    }
                    Section("Task permissions"){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(checked=drafts,onCheckedChange={drafts=it;if(!it)send=false},enabled=!vm.busy)
                            Text("Allow drafting and editable fields (review required)",fontSize=13.sp)
                        }
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(checked=send,onCheckedChange={send=it},enabled=!vm.busy&&drafts)
                            Text("Allow sending only after on-screen approval",fontSize=13.sp)
                        }
                    }
                    Section("Try a command"){
                        listOf("Open WhatsApp","Search YouTube for Gujarati recipes","Find Ahmedabad on Google Maps","Read the latest message from Asha on WhatsApp","WhatsApp draft to Asha: Meeting at 3").forEach{example->
                            TextButton(enabled=!vm.busy,onClick={vm.prompt=example;speechError=""}){Text(example)}
                        }
                    }
                }
                Screen.HOME->{
                    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp)){
                        Text(if(listening)"Listening" else if(vm.busy)"Working" else "Ready to help",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold)
                        Text(if(listening)"Speak your request" else if(vm.busy)vm.status else "Talk to YourDrive",color=Muted)
                        VoiceOrbit(listening,vm.busy)
                        Button(onClick={
                            if(listening)stopVoice()
                            else if(localSpeech.available()){
                                if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)startLocalVoice()
                                else microphone.launch(Manifest.permission.RECORD_AUDIO)
                            }else confirmation=Confirm("Android speech provider","On-device speech is unavailable. The external Android speech service may transmit audio to its provider. Use it only if you agree; typing remains local.","Use provider",::launchVoice)
                        },enabled=!vm.busy,modifier=Modifier.fillMaxWidth(0.82f).height(56.dp)){
                            Text(if(listening)"Stop listening" else "Start speaking",fontSize=18.sp,fontWeight=FontWeight.SemiBold)
                        }
                        Text(if(localSpeech.available())"On-device speech available" else "Local speech unavailable · type or opt in to Android voice",color=Muted,fontSize=12.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){
                            OutlinedButton(onClick={
                                stopVoice()
                                confirmation=Confirm("Read one screen","Android will ask which screen or app to share. One frame is processed locally for text only; review before attaching.","Share screen",::launchCapture)
                            },enabled=!vm.busy&&!preview.running){Text("See screen")}
                            OutlinedButton(onClick={stopVoice();typed=!typed},enabled=!vm.busy){Text(if(typed)"Hide text" else "Type")}
                            TextButton(onClick={
                                stopVoice();vm.stop();confirmation=null
                                if(preview.running)context.startService(Intent(context,ScreenCaptureService::class.java).setAction("STOP"))
                            }){Text("Stop")}
                        }
                        if(transcript.isNotBlank())Text(transcript,color=Color.White,fontSize=16.sp)
                        if(actionStatus.isNotBlank()) Text(actionStatus,color=Mint,fontSize=14.sp)
                    }
                    if(vm.mode==Policy.Mode.LOCAL&&!vm.localInstalled)Section("Set up private AI"){
                        Text("Local models from 143 MB",color=Mint,fontWeight=FontWeight.SemiBold)
                        Text("Choose the smallest model, balanced model, or Gemma 4. No API key is required after installation.",fontSize=13.sp,color=Muted)
                        Button(onClick={page=Screen.MODELS},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Choose local AI")}
                        OutlinedButton(onClick={page=Screen.MODELS},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Set up cloud API key")}
                    }else if(vm.mode==Policy.Mode.LOCAL){
                        Text("${vm.gemma.activeLabel} ready · local inference only",color=Mint,fontSize=12.sp)
                        TextButton(onClick={page=Screen.MODELS},enabled=!vm.busy){Text("Change model or use cloud")}
                    }else{
                        Section("Cloud model"){
                            Text("${vm.provider.label} · Key ${vm.keySlot}",color=Mint)
                            Text(vm.keyStatus(),fontSize=12.sp,color=Muted)
                            TextButton(onClick={page=Screen.MODELS},enabled=!vm.busy){Text("Manage API keys and models")}
                        }
                    }
                    if(typed)Section("Your request"){
                        FlowModes(TaskKind.entries.map{it.label},vm.kind.label,!vm.busy){v->vm.kind=TaskKind.entries.first{it.label==v}}
                        OutlinedTextField(vm.prompt,{vm.prompt=it.take(12000);vm.consent=false},Modifier.fillMaxWidth(),label={Text("Describe a task")},minLines=2,enabled=!vm.busy)
                        Button(onClick={submitRequest(vm.prompt)},enabled=!vm.busy&&vm.prompt.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Run request")}
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={pickText.launch(arrayOf("text/*","application/json"))},enabled=!vm.busy){Text("Text file")}
                            OutlinedButton(onClick={pickImage.launch(arrayOf("image/*"))},enabled=!vm.busy){Text("Image")}
                        }
                        Text("Try “Open WhatsApp” or “Set timer for 5 minutes”. Phone actions require confirmation.",color=Muted,fontSize=12.sp)
                    }
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        var langMenu by remember{mutableStateOf(false)}
                        Box{
                            OutlinedButton(onClick={langMenu=true},enabled=!listening&&!vm.busy){Text(when(language){"hi-IN"->"Hindi";"gu-IN"->"Gujarati";else->"English"})}
                            DropdownMenu(langMenu,{langMenu=false}){
                                listOf("en-IN" to "English","hi-IN" to "Hindi","gu-IN" to "Gujarati").forEach{(code,name)->
                                    DropdownMenuItem(text={Text(name)},onClick={language=code;langMenu=false})
                                }
                            }
                        }
                        Switch(checked=autoSpeak,onCheckedChange={autoSpeak=it;if(!it)tts.stop()})
                        Text("Speak replies",fontSize=12.sp,color=Muted)
                    }
                    if(preview.running){OutlinedButton(onClick={context.startService(Intent(context,ScreenCaptureService::class.java).setAction("STOP"))}){Text("Stop screen capture")}}
                    if(preview.error.isNotBlank())Text(preview.error,color=Muted)
                    if(preview.text.isNotBlank())Section("Screen text preview"){
                        Text(preview.text.take(1400),fontSize=13.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Button(onClick={vm.attachText(preview.text,"Screen OCR");ScreenPreview.clear()},enabled=!vm.busy){Text("Attach")}
                            TextButton(onClick={ScreenPreview.clear()}){Text("Discard")}
                        }
                    }
                    if(vm.attached.isNotBlank())Section(vm.attachedName){
                        Text(vm.attached.take(1500),fontSize=13.sp)
                        if(vm.attached.length>1500) Text("Preview shortened; up to 16,000 characters are attached.",color=Muted,fontSize=12.sp)
                        TextButton(onClick=vm::clearAttachment,enabled=!vm.busy){Text("Remove attachment")}
                    }
                    if(vm.timeline.isNotEmpty())Section("Task activity"){vm.timeline.forEach{Text("•  $it",fontSize=13.sp)}}
                    vm.results?.let{r->
                        Section("Result · ${r.answer.source}"){
                            Text(r.answer.text)
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                Button(onClick=vm::saveResult,enabled=!vm.busy){Text("Save")}
                                OutlinedButton(onClick={speak(r.answer.text)}){Text("Speak")}
                                TextButton(onClick={tts.stop()}){Text("Mute")}
                            }
                        }
                        r.plan?.let{Section("Planner"){Text(it,fontSize=13.sp)}}
                        r.review?.let{Section("Model review · not external verification"){Text(it,fontSize=13.sp)}}
                    }
                    Section("Skills"){
                        listOf("Summarize selected content" to TaskKind.AGENT,"Prepare a document draft" to TaskKind.DRAFT,"Create a research checklist" to TaskKind.AGENT).forEach{(s,k)->
                            OutlinedButton(onClick={typed=true;vm.prompt=s;vm.kind=k;vm.consent=false},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text(s)}
                        }
                    }
                }
                Screen.MODELS->{
                    Text("AI models",style=MaterialTheme.typography.headlineMedium)
                    FlowModes(Policy.Mode.entries.map{it.name},vm.mode.name,!vm.busy){vm.selectMode(Policy.Mode.valueOf(it))}
                    Section("Cloud accounts & keys"){
                        var expanded by remember{mutableStateOf(false)}
                        var key by remember(vm.provider,vm.keySlot,vm.customEndpoint){mutableStateOf("")}
                        var modelMenu by remember{mutableStateOf(false)}
                        Box{
                            OutlinedButton(onClick={expanded=true},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text(vm.provider.label)}
                            DropdownMenu(expanded,{expanded=false}){
                                Provider.entries.forEach{p->
                                    DropdownMenuItem(text={Text(p.label)},onClick={vm.selectProvider(p);expanded=false})
                                }
                            }
                        }
                        if(vm.provider==Provider.CUSTOM)OutlinedTextField(vm.customEndpoint,vm::editEndpoint,Modifier.fillMaxWidth(),label={Text("HTTPS API base URL")},singleLine=true,enabled=!vm.busy)
                        Text("Select a key slot (manual switching)",fontSize=12.sp,color=Muted)
                        FlowModes(listOf("Key 1","Key 2","Key 3"),"Key ${vm.keySlot}",!vm.busy){vm.selectSlot(it.last().digitToInt())}
                        Text(vm.keyStatus(),fontWeight=FontWeight.SemiBold,color=if(vm.hasKey())Mint else Muted)
                        OutlinedTextField(key,{key=it.take(4096)},Modifier.fillMaxWidth(),
                            label={Text(if(vm.hasKey())"Replace saved API key (optional)" else "Paste API key")},
                            visualTransformation=PasswordVisualTransformation(),
                            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Password),
                            singleLine=true,enabled=!vm.busy)
                        OutlinedTextField(vm.model,vm::editModel,Modifier.fillMaxWidth(),label={Text("Model identifier")},enabled=!vm.busy,singleLine=true)
                        if(vm.provider==Provider.GEMINI){
                            Text("Auto chooses an available stable Flash-Lite or Flash model. Or enter an exact model ID.",fontSize=12.sp,color=Muted)
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                OutlinedButton(onClick={vm.editModel("auto")},enabled=!vm.busy){Text("Use Auto")}
                                OutlinedButton(onClick={
                                    confirmation=Confirm("Fetch Gemini models","Send only the saved API key to Google's model-list endpoint. No task or file content is sent.","Fetch",vm::refreshCloudModels)
                                },enabled=!vm.busy&&vm.hasKey()){Text("Refresh models")}
                            }
                            if(vm.availableModels.isNotEmpty())Box{
                                OutlinedButton(onClick={modelMenu=true},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Choose from ${vm.availableModels.size} models")}
                                DropdownMenu(modelMenu,{modelMenu=false},modifier=Modifier.heightIn(max=300.dp)){
                                    vm.availableModels.forEach{id->DropdownMenuItem(text={Text(id)},onClick={vm.editModel(id);modelMenu=false})}
                                }
                            }
                            TextButton(onClick={openHttps("https://aistudio.google.com/apikeys")}){Text("Get a Gemini API key")}
                        }
                        Button(onClick={if(vm.saveCloud(key))key=""},enabled=!vm.busy&&(key.isNotBlank()||vm.hasKey()),modifier=Modifier.fillMaxWidth()){Text("Save key & settings")}
                        OutlinedButton(onClick={
                            confirmation=Confirm("Test ${vm.provider.label}","Send a fictional screen with three buttons to check action planning with this provider using saved Key ${vm.keySlot} and the selected model. It may consume quota or incur a small API charge. No real screen, files or conversation are sent.","Test",vm::testCloud)
                        },enabled=!vm.busy&&vm.hasKey()&&key.isBlank(),modifier=Modifier.fillMaxWidth()){Text("Test connection & actions")}
                        if(vm.verifiedConnection.isNotBlank())Text(vm.verifiedConnection,color=if(vm.verifiedConnection.contains("failed"))MaterialTheme.colorScheme.error else Mint,fontSize=13.sp)
                        Button(onClick={if(vm.activateCloud())page=if(DeviceAgent.available)Screen.AGENT else Screen.HOME},enabled=!vm.busy&&vm.hasKey()&&key.isBlank(),modifier=Modifier.fillMaxWidth()){Text("Use cloud AI")}
                        TextButton(onClick={confirmation=Confirm("Remove selected key?","Other key slots and provider credentials stay saved.","Remove",vm::removeKey)},enabled=!vm.busy&&vm.keyStatus()!="Not saved"){Text("Remove selected key")}
                        Text("Keys are encrypted on this phone and never displayed after saving. Cloud use is confirmed per request. Key slots do not rotate automatically.",fontSize=12.sp,color=Muted)
                    }
                    Section("Local AI · offline"){
                        Text(vm.gemma.deviceInfo(),fontSize=13.sp,color=Muted)
                        Text(if(vm.localInstalled)"Installed: ${vm.gemma.activeLabel} · ${vm.gemma.modelBytes/1_000_000} MB" else "No local model installed.")
                        LocalModel.entries.forEach{profile->
                            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Text(profile.title,fontWeight=FontWeight.SemiBold,color=Mint)
                                Text(profile.description,fontSize=12.sp,color=Muted)
                                OutlinedButton(onClick={installProfile(profile)},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){
                                    Text(if(vm.gemma.activeProfile==profile)"Reinstall" else "Install ${profile.label}")
                                }
                            }
                        }
                        Text("Only one model is kept. Smaller models trade reasoning quality for storage and speed. Compatibility and RAM usage depend on the phone.",fontSize=12.sp,color=Muted)
                        OutlinedButton(onClick={vm.selectMode(Policy.Mode.LOCAL);page=if(DeviceAgent.available)Screen.AGENT else Screen.HOME},enabled=!vm.busy&&vm.localInstalled,modifier=Modifier.fillMaxWidth()){Text("Use local AI")}
                        if(vm.localInstalled)OutlinedButton(onClick=vm::testLocalActions,enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Test local action planning")}
                        if(vm.localInstalled)TextButton(onClick={confirmation=Confirm("Remove local model?","The current model will be deleted. You can download or import it again.","Remove",vm::deleteModel)}){Text("Remove model")}
                        HorizontalDivider()
                        Text("Other Gemma and LiteRT models",fontWeight=FontWeight.SemiBold)
                        Text("Gemma 3 270M (~304 MB) and Gemma 3 1B (~584 MB) require accepting the official Hugging Face license. Download the .litertlm file there, then use verified import.",fontSize=12.sp,color=Muted)
                        TextButton(onClick={openHttps("https://huggingface.co/litert-community/gemma-3-270m-it/tree/main")}){Text("Gemma 3 270M")}
                        TextButton(onClick={openHttps("https://huggingface.co/litert-community/Gemma3-1B-IT/tree/main")}){Text("Gemma 3 1B")}
                        OutlinedTextField(hash,{hash=it.take(64)},Modifier.fillMaxWidth(),label={Text("Trusted model SHA-256")},singleLine=true,enabled=!vm.busy)
                        Button(onClick={pickModel.launch(arrayOf("*/*"))},enabled=!vm.busy&&hash.matches(Regex("[a-fA-F0-9]{64}")),modifier=Modifier.fillMaxWidth()){Text("Import model")}
                    }
                }
                Screen.WORKSPACE->{
                    Text("Private workspace",style=MaterialTheme.typography.headlineMedium)
                    Text("Saved text drafts remain on this device until you choose to share them.",color=Muted)
                    if(vm.files.isEmpty())Section("No saved drafts"){Text("Run a task and select Save to keep the result.")}
                    vm.files.forEach{f->Section(f.name){
                        Text("${f.length()} bytes",color=Muted,fontSize=12.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={vm.loadDraft(f);page=Screen.HOME},enabled=!vm.busy){Text("Attach")}
                            Button(onClick={
                                confirmation=Confirm("Share selected draft","Open Android's share chooser for ${f.name}. You choose the destination.","Share",{
                                    runCatching{
                                        val i=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM,vm.workspace.share(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        context.startActivity(Intent.createChooser(i,"Share draft"))
                                    }.onFailure{speechError="Unable to share this draft."}
                                })
                            },enabled=!vm.busy){Text("Share")}
                        }
                    }}
                }
                Screen.TOOLS->{
                    Text("Tools & connections",style=MaterialTheme.typography.headlineMedium)
                    Section("Browser & timer"){
                        var url by remember{mutableStateOf("")}
                        var minutes by remember{mutableStateOf("5")}
                        OutlinedTextField(url,{url=it},Modifier.fillMaxWidth(),label={Text("HTTPS link")},singleLine=true)
                        OutlinedButton(onClick={val target=url.trim();confirmation=Confirm("Open website",target,"Open",{openHttps(target)})},enabled=Policy.validHttpsUrl(url.trim())&&!vm.busy){Text("Open in browser")}
                        OutlinedTextField(minutes,{minutes=it.take(3)},Modifier.fillMaxWidth(),label={Text("Timer minutes (1–120)")},singleLine=true)
                        OutlinedButton(onClick={val seconds=minutes.toInt()*60
                            confirmation=Confirm("Open timer","Open your clock app with a ${minutes.toInt()} minute timer. Review in the clock app.","Continue",{
                                runCatching{context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH,seconds).putExtra(AlarmClock.EXTRA_SKIP_UI,false))}
                                    .onFailure{speechError="No compatible clock app."}
                            })
                        },enabled=(minutes.toIntOrNull()?:0) in 1..120&&!vm.busy){Text("Open timer")}
                    }
                    Section("Quick Settings"){
                        Text("Add YourDrive AI from Android’s Quick Settings tile editor for fast access. No persistent overlay or Accessibility permission is used.",fontSize=13.sp)
                    }
                    Section("MCP · read-only tools"){
                        var endpoint by remember{mutableStateOf("")}
                        var token by remember{mutableStateOf("")}
                        var arguments by remember{mutableStateOf("{}")}
                        Text("Experimental stateless HTTPS MCP (2026-07-28). Server read-only claims are not guarantees. No model-triggered calls.",fontSize=12.sp,color=Muted)
                        OutlinedTextField(endpoint,{endpoint=it},Modifier.fillMaxWidth(),label={Text("MCP endpoint")},singleLine=true,enabled=!vm.busy)
                        OutlinedTextField(token,{token=it},Modifier.fillMaxWidth(),label={Text("Optional bearer token")},visualTransformation=PasswordVisualTransformation(),enabled=!vm.busy)
                        Button(onClick={val target=endpoint.trim()
                            confirmation=Confirm("Connect to MCP server","Send a tool discovery request to $target. Only connect to a server you trust.","Discover",{vm.connectMcp(target,token);token=""})
                        },enabled=vm.mode!=Policy.Mode.LOCAL&&Policy.validHttpsUrl(endpoint.trim())&&!vm.busy){Text("Discover tools")}
                        if(vm.mode==Policy.Mode.LOCAL)Text("Network tools are disabled in Local mode.",color=Muted,fontSize=12.sp)
                        vm.discovery?.let{d->
                            Text("Connected: ${d.endpoint}",fontSize=12.sp,color=Muted)
                            OutlinedTextField(arguments,{arguments=it.take(8000)},Modifier.fillMaxWidth(),label={Text("Tool arguments JSON")},minLines=2,enabled=!vm.busy)
                            d.tools.forEach{tool->Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
                                Text(tool.name,fontWeight=FontWeight.SemiBold);Text(tool.description,fontSize=12.sp,color=Muted)
                                OutlinedButton(onClick={val reviewed=arguments;val name=tool.name
                                    confirmation=Confirm("Review MCP request","${d.endpoint}\nTool: $name\nArguments: $reviewed\nOnly proceed if the call is truly read-only and the input is safe to share.","Call",{vm.callMcp(tool,reviewed)})
                                },enabled=tool.readOnly&&!vm.busy&&vm.mode!=Policy.Mode.LOCAL){Text(if(tool.readOnly)"Review call" else "Not allowed")}
                            }}
                        }
                        if(vm.mcpResult.isNotBlank())Text(vm.mcpResult,fontSize=12.sp)
                    }
                }
                Screen.PRIVACY->{
                    Text("Privacy & permissions",style=MaterialTheme.typography.headlineMedium)
                    Section("You're in control"){
                        Text("No account is required. Local inference never uses a cloud model unless Hybrid mode and per-task consent are selected.")
                        Text("Screen capture is one-frame, user-consented, processed locally. Credentials are encrypted. Documents stay in private storage.",fontSize=13.sp,color=Muted)
                        Text(if(DeviceAgent.available)"Device automation is confined to visible, explicitly started sessions for a selected app. No background monitoring, password entry, payments, or hidden screen access." else "No Accessibility automation, arbitrary shell execution, password entry, payments, or hidden screen access.",fontSize=13.sp,color=Muted)
                    }
                    Section("Clear private data"){
                        Text("Remove saved credentials, drafts, imported model, and current task context. This does not delete files or history stored by external providers.",fontSize=13.sp)
                        OutlinedButton(onClick={confirmation=Confirm("Permanently clear local data?","Your saved credentials, private drafts and imported model will be removed.","Clear local data",vm::clearPrivateData)},enabled=!vm.busy){Text("Clear local data")}
                    }
                    Text("YourDrive AI 0.4.0-alpha · Shreeji Tech Ventures",fontSize=12.sp,color=Muted)
                    Text("Development release. Device testing and distribution review pending.",fontSize=12.sp,color=Muted)
                }
            }
        }
    }
    confirmation?.let{c->AlertDialog(onDismissRequest={confirmation=null},title={Text(c.title)},text={Text(c.detail)},confirmButton={Button(onClick={confirmation=null;c.run()}){Text(c.label)}},dismissButton={TextButton(onClick={confirmation=null}){Text("Cancel")}})}
}

@Composable private fun VoiceOrbit(listening:Boolean,working:Boolean){
    val tone=if(listening)Mint else if(working)Color(0xFF86B9FF) else Color(0xFF41E3BD)
    Canvas(Modifier.size(178.dp)){
        val c=center
        drawCircle(tone.copy(alpha=0.09f),radius=size.minDimension*.48f)
        drawCircle(tone.copy(alpha=0.35f),radius=size.minDimension*.45f,style=Stroke(width=2.dp.toPx()))
        drawCircle(tone.copy(alpha=0.55f),radius=size.minDimension*.34f,style=Stroke(width=2.dp.toPx()))
        drawCircle(tone.copy(alpha=0.12f),radius=size.minDimension*.29f)
        val heights=listOf(.18f,.38f,.58f,.28f,.48f,.20f)
        heights.forEachIndexed{index,h->
            val x=c.x+(index-2.5f)*size.width*.065f
            val half=size.height*h*.24f
            drawLine(tone,Offset(x,c.y-half),Offset(x,c.y+half),strokeWidth=5.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
@Composable private fun Pill(text:String){Surface(color=Color(0xFF20423D),shape=MaterialTheme.shapes.large){Text(text,Modifier.padding(horizontal=10.dp,vertical=6.dp),fontSize=12.sp,color=Mint)}}
@Composable private fun Section(title:String,content:@Composable ColumnScope.()->Unit){
    Card(colors=CardDefaults.cardColors(containerColor=Panel),modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            content()
        }
    }
}
@Composable private fun FlowModes(options:List<String>,selected:String,enabled:Boolean,onSelect:(String)->Unit){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        options.forEach{label->FilterChip(selected=label==selected,onClick={onSelect(label)},label={Text(label,fontSize=12.sp)},enabled=enabled,modifier=Modifier.weight(1f))}
    }
}
