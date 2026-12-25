package com.shreeji.yourdrive

import android.app.Activity
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shreeji.yourdrive.ai.McpTool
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

private enum class Screen(val label:String,val glyph:String) { HOME("Home","⌂"), MODELS("Models","◇"), WORKSPACE("Files","▤"), TOOLS("Tools","⊕"), PRIVACY("Privacy","◎") }
private data class Confirm(val title:String,val detail:String,val label:String,val run:()->Unit)

@Composable
private fun YourDriveApp(vm:DriveViewModel=viewModel()){
    val context=LocalContext.current
    var page by remember { mutableStateOf(Screen.HOME) }
    var confirmation by remember { mutableStateOf<Confirm?>(null) }
    var hash by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    val tts=remember{TextToSpeech(context.applicationContext){status->ttsReady=status==TextToSpeech.SUCCESS}}
    DisposableEffect(Unit){onDispose{tts.stop();tts.shutdown()}}
    val preview by ScreenPreview.state.collectAsState()
    var speechError by remember{mutableStateOf("")}
    val voice=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        if(r.resultCode==Activity.RESULT_OK){
            val text=r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if(!text.isNullOrBlank()){vm.prompt=text;vm.consent=false}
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
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
        runCatching{voice.launch(i)}.onFailure{speechError="No speech recognition provider is installed."}
    }
    fun speak(text:String){
        if(!ttsReady){speechError="Text-to-speech not ready.";return}
        val offline=tts.voices?.firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language==Locale.getDefault().language}
        if(offline==null){speechError="No offline speech voice is installed for this language.";return}
        tts.voice=offline;tts.speak(text.take(3500),TextToSpeech.QUEUE_FLUSH,null,"yourdrive-response")
    }
    fun openHttps(url:String){
        if(!Policy.validHttpsUrl(url)){speechError="Enter a valid HTTPS link.";return}
        runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{speechError="No browser is available."}
    }
    Scaffold(containerColor=Midnight,
        bottomBar={
            NavigationBar(containerColor=Panel){
                Screen.entries.forEach{s->NavigationBarItem(selected=page==s,onClick={page=s},
                    icon={Text(s.glyph,fontSize=21.sp,fontWeight=FontWeight.Bold)},label={Text(s.label,fontSize=11.sp)},
                    colors=NavigationBarItemDefaults.colors(indicatorColor=Color(0xFF25534E),selectedIconColor=Mint,selectedTextColor=Mint))}
            }
        }
    ){padding->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Image(painterResource(R.drawable.ic_yourdrive),contentDescription="YourDrive logo",modifier=Modifier.size(48.dp))
                Column(Modifier.weight(1f)){Text("YourDrive AI",fontSize=23.sp,fontWeight=FontWeight.Bold)
                    Text("Your phone. Your AI. Your control.",fontSize=12.sp,color=Muted)}
                Pill(vm.mode.name.lowercase().replaceFirstChar{it.uppercase()})
            }
            if(vm.busy){
                LinearProgressIndicator(Modifier.fillMaxWidth(),color=Mint,trackColor=Panel)
                Row(verticalAlignment=Alignment.CenterVertically){Text(vm.status,Modifier.weight(1f),color=Mint);OutlinedButton(onClick=vm::stop){Text("Stop")}}
            }
            if(vm.info.isNotBlank()) Text(vm.info,color=Muted,fontSize=13.sp)
            if(speechError.isNotBlank())Text(speechError,color=MaterialTheme.colorScheme.error,fontSize=13.sp)
            when(page){
                Screen.HOME->{
                    Text("What can I do for you?",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold)
                    FlowModes(TaskKind.entries.map{it.label},vm.kind.label,!vm.busy){v->vm.kind=TaskKind.entries.first{it.label==v}}
                    OutlinedTextField(vm.prompt,{vm.prompt=it.take(12000);vm.consent=false},Modifier.fillMaxWidth(),label={Text("Describe a task")},minLines=4,enabled=!vm.busy)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        OutlinedButton(onClick={confirmation=Confirm("Voice input","Android's speech recognition provider may use the internet even if YourDrive is in local mode.","Continue",::launchVoice)},enabled=!vm.busy){Text("Voice")}
                        OutlinedButton(onClick={pickText.launch(arrayOf("text/*","application/json"))},enabled=!vm.busy){Text("Text file")}
                        OutlinedButton(onClick={pickImage.launch(arrayOf("image/*"))},enabled=!vm.busy){Text("Image")}
                    }
                    OutlinedButton(onClick={
                        confirmation=Confirm("Read one screen","Android will ask you to choose a screen or app. One frame is processed locally for text; review it before attaching. Avoid confidential screens.","Share screen",::launchCapture)
                    },enabled=!vm.busy&&!preview.running,modifier=Modifier.fillMaxWidth()){Text("Read screen (one frame)")}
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
                    if(vm.mode!=Policy.Mode.LOCAL){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Checkbox(vm.consent,{vm.consent=it},enabled=!vm.busy)
                            Text("Allow this task's prompt and attached text to be sent to ${vm.provider.label}" + if(vm.mode==Policy.Mode.HYBRID)" if local inference fails." else ".",fontSize=13.sp)
                        }
                    }else Text("Local AI only. No cloud model fallback.",color=Mint,fontSize=12.sp)
                    Button(onClick=vm::runTask,enabled=!vm.busy&&vm.prompt.isNotBlank()&&(vm.mode!=Policy.Mode.CLOUD||vm.consent),modifier=Modifier.fillMaxWidth()){Text(if(vm.kind==TaskKind.ASK)"Ask YourDrive" else "Run task")}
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
                            OutlinedButton(onClick={vm.prompt=s;vm.kind=k;vm.consent=false},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text(s)}
                        }
                    }
                }
                Screen.MODELS->{
                    Text("AI models",style=MaterialTheme.typography.headlineMedium)
                    FlowModes(Policy.Mode.entries.map{it.name},vm.mode.name,!vm.busy){vm.selectMode(Policy.Mode.valueOf(it))}
                    Section("Gemma 4 · Local"){
                        Text(vm.gemma.deviceInfo(),fontSize=13.sp,color=Muted)
                        Text(if(vm.localInstalled)"Verified artifact imported · ${vm.gemma.modelBytes/1_048_576} MB" else "No local model installed.")
                        Text("Import a compatible .litertlm model from its official distribution. ARM64 CPU inference, text-first. Speed and compatibility depend on your device.",fontSize=12.sp,color=Muted)
                        OutlinedTextField(hash,{hash=it.take(64)},Modifier.fillMaxWidth(),label={Text("Trusted model SHA-256")},singleLine=true,enabled=!vm.busy)
                        Button(onClick={pickModel.launch(arrayOf("*/*"))},enabled=!vm.busy&&hash.matches(Regex("[a-fA-F0-9]{64}")),modifier=Modifier.fillMaxWidth()){Text("Import model")}
                        OutlinedButton(onClick={openHttps("https://huggingface.co/litert-community")},enabled=!vm.busy){Text("Browse official model community")}
                        if(vm.localInstalled)TextButton(onClick={confirmation=Confirm("Remove local model?","The imported model will be deleted. You can re-import it later.","Remove",vm::deleteModel)}){Text("Remove model")}
                    }
                    Section("Cloud provider"){
                        var expanded by remember{mutableStateOf(false)}
                        var key by remember(vm.provider){mutableStateOf("")}
                        Box{OutlinedButton(onClick={expanded=true},enabled=!vm.busy,modifier=Modifier.fillMaxWidth()){Text(vm.provider.label)}
                            DropdownMenu(expanded,{expanded=false}){Provider.entries.forEach{p->DropdownMenuItem(text={Text(p.label)},onClick={vm.selectProvider(p);expanded=false})}}}
                        OutlinedTextField(vm.model,{vm.model=it;vm.consent=false},Modifier.fillMaxWidth(),label={Text("Model identifier")},enabled=!vm.busy,singleLine=true)
                        if(vm.provider==Provider.CUSTOM)OutlinedTextField(vm.customEndpoint,{vm.customEndpoint=it;vm.consent=false},Modifier.fillMaxWidth(),label={Text("HTTPS API base URL")},singleLine=true,enabled=!vm.busy)
                        OutlinedTextField(key,{key=it},Modifier.fillMaxWidth(),label={Text(if(vm.hasKey())"New API key (optional)" else "API key")},visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!vm.busy)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button(onClick={vm.saveCloud(key);key=""},enabled=!vm.busy){Text("Save")}
                            TextButton(onClick=vm::removeKey,enabled=!vm.busy){Text("Remove key")}
                        }
                        Text("Credential is stored with Android Keystore encryption. Provider usage and fees follow your own API account. No hidden fallback.",fontSize=12.sp,color=Muted)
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
                        Text("No background Accessibility automation, arbitrary shell execution, password entry, payments, or hidden screen access.",fontSize=13.sp,color=Muted)
                    }
                    Section("Clear private data"){
                        Text("Remove saved credentials, drafts, imported model, and current task context. This does not delete files or history stored by external providers.",fontSize=13.sp)
                        OutlinedButton(onClick={confirmation=Confirm("Permanently clear local data?","Your saved credentials, private drafts and imported model will be removed.","Clear local data",vm::clearPrivateData)},enabled=!vm.busy){Text("Clear local data")}
                    }
                    Text("YourDrive AI 0.1.0-alpha · Shreeji Tech Ventures",fontSize=12.sp,color=Muted)
                    Text("Development release. Device testing and distribution review pending.",fontSize=12.sp,color=Muted)
                }
            }
        }
    }
    confirmation?.let{c->AlertDialog(onDismissRequest={confirmation=null},title={Text(c.title)},text={Text(c.detail)},confirmButton={Button(onClick={confirmation=null;c.run()}){Text(c.label)}},dismissButton={TextButton(onClick={confirmation=null}){Text("Cancel")}})}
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
