package com.shreeji.yourdrive.agent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*
import java.security.MessageDigest

/** Device-agent flavor only. System-bound and inactive unless the user starts an in-app session. */
class PhoneAgentService:AccessibilityService(),AgentController {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var job:Job?=null
    private var active:AgentRequest?=null
    private var overlay:LinearLayout?=null
    private var heading:TextView?=null
    private var detail:TextView?=null
    private var accept:Button?=null
    private var reject:Button?=null
    private var response:CompletableDeferred<Boolean>?=null
    private var markedStop=false
    private val wm get()=getSystemService(Context.WINDOW_SERVICE) as WindowManager
    override fun onServiceConnected(){
        super.onServiceConnected()
        AgentBridge.connect(this)
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?){
        // Events never contribute text or content. The loop reads only its selected foreground app.
    }
    override fun onInterrupt(){stop()}
    override fun onUnbind(intent:Intent?):Boolean{
        stop();AgentBridge.disconnect(this);return super.onUnbind(intent)
    }
    override fun onDestroy(){stop();scope.cancel();AgentBridge.disconnect(this);super.onDestroy()}
    private fun publish(stage:String){
        val current=AgentBridge.state.value
        AgentBridge.update(current.copy(stage=stage))
        heading?.text="YourDrive · $stage"
    }
    private fun log(value:String){
        val state=AgentBridge.state.value
        AgentBridge.update(state.copy(events=(state.events+value).takeLast(24)))
    }
    private fun locked()=(getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    override fun start(request:AgentRequest):Boolean{
        if(job?.isActive==true || active!=null || request.target !in AgentTargets.all || locked())return false
        if(!showOverlay())return false
        active=request;markedStop=false
        AgentBridge.update(AgentRunState(true,true,"Opening ${request.target.label}",listOf("User started a bounded ${request.engine} session.")))
        job=scope.launch{
            var result="Session stopped."
            try {
                result=withTimeout(5*60*1000L){
                    // The foreground Activity launches the selected app. Do not launch from service.
                    var ready=false
                    repeat(25){
                        if(!ready){
                            delay(320)
                            ready=foregroundPackage()==request.target.pkg
                        }
                    }
                    if(!ready)return@withTimeout "Selected app did not open or a permission dialog is blocking it."
                    coroutineScope {
                        val work=async {
                            AgentLoop(object:AgentDriver{
                                override fun snapshot()=snapshotFor(request)
                                override fun execute(snapshot:AgentSnapshot,node:AgentNode,move:AgentMove)=executeFor(request,snapshot,node,move)
                                override suspend fun approve(detail:String)=review(detail)
                                override fun status(value:String)=publish(value)
                            },::log).run(request)
                        }
                        val watchdog=launch {
                            var missed=0
                            while(isActive){
                                delay(500)
                                if(locked()){work.cancel(CancellationException("Phone locked"));break}
                                // Never inspect node content outside target. Overlay focus can briefly alter active window.
                                if(foregroundPackage()!=request.target.pkg)missed++ else missed=0
                                if(missed>=4){work.cancel(CancellationException("Selected application lost focus"));break}
                            }
                        }
                        try{work.await()}finally{watchdog.cancel()}
                    }
                }
            }catch(e:TimeoutCancellationException){result="Stopped: session timed out."}
            catch(e:CancellationException){result=if(markedStop)"Stopped by user." else "Stopped: app left foreground or controls were interrupted."}
            catch(e:LinkageError){result="Stopped: local AI engine not compatible with this device."}
            catch(e:Exception){result="Stopped: ${e.message?.take(180) ?: "unable to complete safely"}"}
            finally{
                response?.complete(false);response=null
                active=null;hideOverlay()
                val old=AgentBridge.state.value
                AgentBridge.update(old.copy(running=false,stage="Session ended",result=result))
            }
        }
        return true
    }
    override fun stop(){
        markedStop=true;response?.complete(false)
        job?.cancel()
        hideOverlay()
    }
    private fun foregroundPackage():String?{
        if(locked())return null
        return rootInActiveWindow?.packageName?.toString()
    }
    private fun nodeProtected(node:AccessibilityNodeInfo):Boolean{
        if(node.isPassword)return true
        if(Build.VERSION.SDK_INT>=34&&node.isAccessibilityDataSensitive)return true
        val input=node.inputType
        val variation=input and android.text.InputType.TYPE_MASK_VARIATION
        val type=input and android.text.InputType.TYPE_MASK_CLASS
        return (type==android.text.InputType.TYPE_CLASS_TEXT && variation in setOf(
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))||
            (type==android.text.InputType.TYPE_CLASS_NUMBER&&variation==android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }
    private fun labels(node:AccessibilityNodeInfo):String=listOfNotNull(node.text?.toString(),node.contentDescription?.toString(),
        node.hintText?.toString()).filter{it.isNotBlank()}.distinct().joinToString(" ").replace(Regex("[\\r\\n]+")," ").take(160)
    private fun childLabels(node:AccessibilityNodeInfo,pkg:String,depth:Int=0):String{
        if(depth>2||node.packageName?.toString()!=pkg||!node.isVisibleToUser||nodeProtected(node))return ""
        val own=labels(node)
        if(AgentProtocol.sensitive(own+" "+node.viewIdResourceName.orEmpty().replace('_',' ')))error("Potential protected content detected. Session stopped.")
        if(own.isNotBlank())return own
        val out=mutableListOf<String>()
        for(i in 0 until minOf(node.childCount,8)){
            val c=node.getChild(i)?:continue
            out+=childLabels(c,pkg,depth+1)
        }
        return out.filter{it.isNotBlank()}.joinToString(" ").take(160)
    }
    private fun snapshotFor(request:AgentRequest):AgentSnapshot? {
        if(active!==request||locked())return null
        val root=rootInActiveWindow?:return null
        if(root.packageName?.toString()!=request.target.pkg)return null
        val nodes=mutableListOf<AgentNode>()
        var visited=0
        fun walk(node:AccessibilityNodeInfo,path:List<Int>,depth:Int){
            if(depth>20||visited++>=220||!node.isVisibleToUser||node.packageName?.toString()!=request.target.pkg)return
            if(nodeProtected(node))error("Protected/password field detected. Session stopped without reading it.")
            val raw=labels(node)
            val rid=node.viewIdResourceName.orEmpty().take(120)
            if(AgentProtocol.sensitive(raw+" "+rid.replace('_',' ')))error("Potential authentication or protected content detected. Session stopped.")
            // Redact common long numeric identifiers instead of passing them to a planner.
            val label=(if(raw.isBlank()&&node.isClickable)childLabels(node,request.target.pkg) else raw)
                .replace(Regex("(?<![0-9])[0-9][0-9 -]{11,22}[0-9](?![0-9])"),"[redacted]")
            val click=node.isClickable&&node.isEnabled
            val edit=node.isEditable&&node.isEnabled
            val scroll=node.isScrollable&&node.isEnabled
            if(nodes.size<55&&(label.isNotBlank()||click||edit||scroll))
                nodes+=AgentNode(nodes.size,path,label.take(120),rid,click,edit,scroll)
            for(i in 0 until minOf(node.childCount,40)){
                if(visited>=220)break
                node.getChild(i)?.let{walk(it,path+i,depth+1)}
            }
        }
        walk(root,emptyList(),0)
        val stable=root.windowId.toString()+"|"+nodes.joinToString("|"){it.toString()}
        val stamp=MessageDigest.getInstance("SHA-256").digest(stable.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 0xff)}
        return AgentSnapshot(request.target.pkg,stamp,nodes)
    }
    private fun executeFor(request:AgentRequest,snapshot:AgentSnapshot,node:AgentNode,move:AgentMove):Boolean{
        if(active!==request||locked())return false
        val current=snapshotFor(request)?:return false
        if(current.stamp!=snapshot.stamp||current.nodes.firstOrNull{it.id==node.id}!=node)return false
        val root=rootInActiveWindow?:return false
        if(root.packageName?.toString()!=request.target.pkg)return false
        var target=root
        for(index in node.path){target=target.getChild(index)?:return false}
        if(!target.isVisibleToUser||target.packageName?.toString()!=request.target.pkg||nodeProtected(target)||!target.isEnabled)return false
        return when(move.action){
            AgentAction.CLICK->target.isClickable&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            AgentAction.TYPE->target.isEditable&&target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,move.text)
            })
            AgentAction.SCROLL_DOWN->target.isScrollable&&target.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            AgentAction.SCROLL_UP->target.isScrollable&&target.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            else->false
        }
    }
    private suspend fun review(message:String):Boolean{
        val pending=CompletableDeferred<Boolean>();response=pending
        detail?.text=message
        detail?.visibility=android.view.View.VISIBLE
        accept?.visibility=android.view.View.VISIBLE;reject?.visibility=android.view.View.VISIBLE
        return try{withTimeoutOrNull(45_000L){pending.await()}==true}
        finally{
            response=null
            detail?.text="";detail?.visibility=android.view.View.GONE
            accept?.visibility=android.view.View.GONE;reject?.visibility=android.view.View.GONE
        }
    }
    private fun showOverlay():Boolean{
        return try{
            val layout=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL
                setPadding(20,12,20,12)
                background=GradientDrawable().apply{setColor(Color.rgb(11,27,40));cornerRadius=24f;setStroke(2,Color.rgb(65,227,189))}
            }
            heading=TextView(this).apply{setTextColor(Color.WHITE);textSize=15f;text="YourDrive · Starting task"}
            detail=TextView(this).apply{setTextColor(Color.WHITE);textSize=14f;visibility=android.view.View.GONE}
            val buttons=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
            accept=Button(this).apply{text="Approve";visibility=android.view.View.GONE;setOnClickListener{response?.complete(true)}}
            reject=Button(this).apply{text="Reject";visibility=android.view.View.GONE;setOnClickListener{response?.complete(false)}}
            val stop=Button(this).apply{text="Stop";setOnClickListener{this@PhoneAgentService.stop()}}
            layout.addView(heading);layout.addView(detail)
            buttons.addView(accept);buttons.addView(reject);buttons.addView(stop);layout.addView(buttons)
            val params=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP}
            wm.addView(layout,params);overlay=layout;true
        }catch(e:Exception){hideOverlay();false}
    }
    private fun hideOverlay(){
        overlay?.let{runCatching{wm.removeViewImmediate(it)}}
        overlay=null;heading=null;detail=null;accept=null;reject=null
    }
}
