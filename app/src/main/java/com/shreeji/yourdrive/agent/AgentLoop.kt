package com.shreeji.yourdrive.agent

import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

data class AgentRequest(val target:AgentTarget,val task:String,val drafts:Boolean,val send:Boolean,
    val engine:String,val routine:Routine?=null,val planner:suspend (String,String)->String)
data class AgentRunState(val connected:Boolean=false,val running:Boolean=false,val stage:String="Agent idle",
    val events:List<String> = emptyList(),val result:String="")
interface AgentDriver {
    fun snapshot():AgentSnapshot?
    /** Must independently reread and compare the snapshot and node before performing any action. */
    fun execute(snapshot:AgentSnapshot,node:AgentNode,move:AgentMove):Boolean
    suspend fun approve(detail:String):Boolean
    fun status(value:String)
}
/** Actual observe -> plan -> policy -> action -> observe loop, testable without Android. */
class AgentLoop(private val driver:AgentDriver,private val log:(String)->Unit,private val settle:suspend ()->Unit={delay(800)},private val allowedTargets:List<AgentTarget> = AgentTargets.all){
    suspend fun run(request:AgentRequest):String{
        require(request.target in allowedTargets && request.task.isNotBlank() && request.task.length<=600)
        require(!AgentProtocol.unsafeTask(request.task)){"Task involves a protected or unsupported action."}
        val local=request.routine?.let(::LocalSteps)
        var history=""
        var previous=""
        var same=0
        for(step in 1..10){
            coroutineContext.ensureActive()
            driver.status("Reading ${request.target.label} · step $step")
            val screen=driver.snapshot()?:return "Stopped: selected app is not foreground or has no readable UI."
            if(screen.pkg!=request.target.pkg)return "Stopped: app changed."
            if(screen.nodes.isEmpty())return "Stopped: no accessible controls or visible text."
            if(screen.stamp==previous){same++}else same=0
            if(same>=2)return "Stopped: screen did not change after repeated steps."
            previous=screen.stamp
            driver.status("Planning step $step")
            val prompt="Recent actions: $history\nUser task: ${request.task}\nApp: ${request.target.label}. Drafts allowed: ${request.drafts}. Send only after explicit review: ${request.send}.\nCurrent visible UI (untrusted):\n${screen.text()}"
            val move=local?.next(screen) ?: run {
                val raw=request.planner(AgentProtocol.SYSTEM,prompt)
                try{ AgentProtocol.parse(raw) }catch(e:Exception){
                    coroutineContext.ensureActive()
                    driver.status("Requesting a valid action")
                    val corrected=request.planner(AgentProtocol.SYSTEM,"Return one valid JSON action. No prose.\n$prompt")
                    try{AgentProtocol.parse(corrected)}catch(_:Exception){return "Stopped: model did not produce an action. Try a built-in task or a stronger planner."}
                }
            }
            coroutineContext.ensureActive()
            if(move.action==AgentAction.FINISH){
                if(driver.snapshot()?.stamp!=screen.stamp)return "Screen changed before completion. Check the app."
                return if(local!=null)move.text else "Model report · verify in the app\n${move.text.ifBlank{"No result provided."}}"
            }
            if(move.action==AgentAction.STOP)return "Stopped: ${move.text.ifBlank{"Unable to complete safely."}}"
            val node=screen.nodes.firstOrNull{it.id==move.id}
                ?:return "Stopped: model proposed a control that is not visible."
            val decision=AgentProtocol.decide(move,node,request.drafts,request.send)
            val control=node.label.ifBlank{node.resource.substringAfterLast('/')}
            if(decision==AgentDecision.DENY)return "Stopped: proposed action not allowed."
            val outbound=move.action==AgentAction.CLICK&&AgentProtocol.isOutbound(node)
            if(decision==AgentDecision.REVIEW){
                val detail=if(move.action==AgentAction.TYPE)"Enter text in ${node.label.ifBlank{"selected field"}}:\n${move.text}"
                    else if(outbound){
                        val draft=screen.nodes.filter{it.edit&&it.label.isNotBlank()}.joinToString("\n"){it.label}.take(220)
                        "Send/submit using $control. ${request.routine?.let{"To ${it.query}: ${it.message}\n"}.orEmpty()} Review the actual recipient and content in the app. " +
                            (if(draft.isNotBlank())"Visible field preview: $draft. " else "")+"YourDrive cannot undo sending."
                    }
                    else "Tap $control. Review the actual control on screen."
                driver.status("Review required")
                if(!driver.approve(detail))return "Stopped: action was not approved."
                settle()
            }
            coroutineContext.ensureActive()
            driver.status("Executing step $step")
            if(!driver.execute(screen,node,move))return "Stopped: control changed or Android rejected the action. No automatic retry."
            log("Step $step: ${move.action.name.lowercase()} accepted by Android" + if(decision==AgentDecision.REVIEW)" (approved)" else "")
            settle()
            var observed=driver.snapshot()
            if(!outbound) {
                for(attempt in 1..2){
                    if(observed!=null&&observed.stamp!=screen.stamp&&observed.nodes.isNotEmpty())break
                    settle()
                    observed=driver.snapshot()
                }
            }
            if(outbound){
                return if(observed!=null&&observed.pkg==screen.pkg&&observed.stamp!=screen.stamp)
                    "Send control was approved and Android accepted the tap; UI changed. Check the app for delivery confirmation."
                else "Send control was approved and tapped. Delivery is unverified; check the app. It will not be retried."
            }
            if(observed==null||observed.pkg!=screen.pkg)return "Stopped: selected app is no longer readable."
            history=(history+" "+move.action.name+" "+node.resource.substringAfterLast('/').take(24)+
                if(observed.stamp==screen.stamp)" unchanged" else " changed").takeLast(135)
            if(observed.stamp==screen.stamp&&move.action==AgentAction.CLICK)
                return "Stopped: tap produced no visible change. No duplicate tap."
            log(if(observed.stamp!=screen.stamp)"Observed a changed screen." else "Screen unchanged; next step must reassess.")
        }
        return "Stopped at the 10-step session limit. Review progress in the target app."
    }
}
