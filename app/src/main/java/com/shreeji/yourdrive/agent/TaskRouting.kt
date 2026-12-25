package com.shreeji.yourdrive.agent

/** Parse user input only. Screen text and model replies cannot launch packages. */
object TaskRouting {
    private val names=mapOf(
        "com.whatsapp.w4b" to "whats ?app business|વોટ્સએપ બિઝનેસ|व्हाट्सऐप बिजनेस",
        "com.whatsapp" to "whats ?app|વોટ્સએપ|વ્હોટ્સએપ|व्हाट्सऐप|व्हाट्सएप",
        "org.telegram.messenger" to "telegram|ટેલિગ્રામ|टेलीग्राम",
        "com.google.android.gm" to "g ?mail|જીમેલ|जीमेल",
        "com.android.chrome" to "(?:google )?chrome|ક્રોમ|क्रोम",
        "com.google.android.apps.maps" to "(?:google )?maps|ગૂગલ મેપ્સ|गूगल मैप्स",
        "com.google.android.calendar" to "(?:google )?calendar|કેલેન્ડર|कैलेंडर",
        "com.google.android.keep" to "google keep|keep notes",
        "com.google.android.youtube" to "you ?tube|યુટ્યુબ|यूट्यूब",
        "com.google.android.calculator" to "(?:google )?calculator|કેલ્ક્યુલેટર|कैलकुलेटर"
    )
    private val apps=names.mapValues{Regex("(?i)(?<![\\p{L}\\p{M}0-9])(?:${it.value})(?![\\p{L}\\p{M}0-9])")}
    fun targets(task:String):List<AgentTarget>{
        var remaining=task
        return apps.mapNotNull{(pkg,regex)->
            if(!regex.containsMatchIn(remaining))null else {
                remaining=regex.replace(remaining," ")
                AgentTargets.all.first{it.pkg==pkg}
            }
        }
    }
    private val launch=Regex("""(?i)^(?:please )?(?:open|launch|start) (.+?)\s*[.!?]?$""")
    fun openName(task:String)=launch.matchEntire(task.trim())?.groupValues?.get(1)
    fun isLaunch(task:String,target:AgentTarget):Boolean{
        val name=openName(task)?:Regex("""^(.+?) (?:ખોલો|खोलो|खोलें)[.!?]?$""").matchEntire(task.trim())?.groupValues?.get(1)?:return false
        return apps[target.pkg]?.matches(name)==true
    }
    fun operation(task:String,target:AgentTarget):String{
        val app=apps.getValue(target.pkg).pattern
        return task.trim().replace(Regex("(?i)^(send|draft) (?:a )?(?:$app) message to "),"\$1 to ")
            .replace(Regex("(?i)^(send|draft) (?:a )?message (?:on|in) (?:$app) to "),"\$1 to ")
            .replace(Regex("(?i)^read (?:the )?(latest|last) (?:$app) message from "),"read \$1 message from ")
            .replace(Regex("(?i)^(?:please )?(?:(?:open|launch|start|in|on|using) )?(?:$app)\\s*[,.:]?\\s*(?:and |then )?"),"")
            .replace(Regex("(?i) (?:in|on|using) (?:$app)[.!?]?$"),"").trim()
    }
    fun search(task:String,target:AgentTarget):String?{
        val body=operation(task,target).replace(
            Regex("(?i)^(?:please )?search (?:${apps.getValue(target.pkg).pattern}) for "),"search for ")
        return Regex("""(?i)^(?:search(?: for)?|find|look up) (.+)$""").matchEntire(body)?.groupValues?.get(1)?.trim()
            ?.takeIf{it.isNotBlank()&&it.length<=180&&!Regex("(?i) (?:and|then) ").containsMatchIn(it)}
    }
    fun looksLikeTask(task:String)=Regex("""(?i)^(?:please )?(?:open|launch|start|search|find|send|read|scroll|tap|type|reply|message|draft|go to)\b""").containsMatchIn(task.trim())
}

enum class RoutineKind { READ, SEARCH, CHAT_READ, CHAT_DRAFT, CHAT_SEND, SCROLL_DOWN, SCROLL_UP }
data class Routine(val kind:RoutineKind,val query:String="",val message:String=""){
    companion object {
        fun parse(task:String,target:AgentTarget):Routine?{
            val body=TaskRouting.operation(task,target)
            if(body.matches(Regex("(?i)read (?:the )?(?:visible |current |this )?(?:screen|text|messages?)[.!?]?")))return Routine(RoutineKind.READ)
            if(body.equals("scroll down",true))return Routine(RoutineKind.SCROLL_DOWN)
            if(body.equals("scroll up",true))return Routine(RoutineKind.SCROLL_UP)
            TaskRouting.search(task,target)?.let{return Routine(RoutineKind.SEARCH,it)}
            if(target.pkg !in setOf("com.whatsapp","com.whatsapp.w4b","org.telegram.messenger"))return null
            val read=Regex("""(?i)^(?:read (?:the )?(?:latest |last |visible )?messages? (?:from|by) (.{1,65}?)|(?:find |open )?(.{1,65}?)(?:'s|’s)?(?: chat| conversation)? and read (?:the )?(?:latest |last |visible )?messages?)[.!?]?$""").matchEntire(body)
            if(read!=null)return Routine(RoutineKind.CHAT_READ,read.groupValues.drop(1).first{it.isNotBlank()}.trim())
            val write=Regex("""(?i)^(send|draft|message) (?:a message to |message to |to )?(.{1,65}?)(?:\s*[:,]\s*| saying | that says | saying, )(.{1,500})$""").matchEntire(body)?:return null
            val (verb,name,text)=write.destructured
            if(name.isBlank()||text.isBlank())return null
            return Routine(if(verb.equals("send",true))RoutineKind.CHAT_SEND else RoutineKind.CHAT_DRAFT,name.trim(),text.trim())
        }
    }
}

/** Deterministic local navigation. Each step is chosen from fresh accessible controls. */
class LocalSteps(private val plan:Routine){
    private var searched=false
    private var opened=false
    private var typed=false
    private var scrolled=false
    private fun stop(reason:String)=AgentMove(AgentAction.STOP,text=reason)
    private fun finish(value:String)=AgentMove(AgentAction.FINISH,text=value.take(1400))
    private fun click(n:AgentNode)=AgentMove(AgentAction.CLICK,n.id)
    private fun AgentNode.key()=resource.substringAfterLast('/').lowercase()
    private fun AgentNode.matchesName()=label.trim().equals(plan.query,true)
    private fun AgentNode.searchBox()=edit&&AgentProtocol.searchField(this)
    fun next(screen:AgentSnapshot):AgentMove{
        val nodes=screen.nodes
        if(plan.kind==RoutineKind.READ){
            val visible=nodes.filter{!it.edit&&!it.click}.map{it.label}.filter{it.isNotBlank()}.distinct()
            return if(visible.isEmpty())stop("No readable text on this screen.") else finish(visible.joinToString("\n"))
        }
        if(plan.kind in setOf(RoutineKind.SCROLL_DOWN,RoutineKind.SCROLL_UP)){
            if(scrolled)return finish("Scroll action accepted. Check the visible content.")
            val n=nodes.firstOrNull{it.scroll}?:return stop("No scrollable region.")
            scrolled=true
            return AgentMove(if(plan.kind==RoutineKind.SCROLL_DOWN)AgentAction.SCROLL_DOWN else AgentAction.SCROLL_UP,n.id)
        }
        val field=nodes.firstOrNull{it.searchBox()}
        val editor=nodes.singleOrNull{it.edit&&!it.searchBox()&&it.key() in setOf("entry","message_input","chat_edit_text","message_edit_text")}
        val header=nodes.any{it.matchesName()&&it.key() in setOf("conversation_contact_name","conversation_contact","chat_title","action_bar_title","title","toolbar_title")}
        if(plan.kind!=RoutineKind.SEARCH&&header&&field==null){
            if(plan.kind==RoutineKind.CHAT_READ){
                val messages=nodes.filter{!it.edit&&it.key() in setOf("message_text","message","chat_message_text","text_message")&&it.label.isNotBlank()}
                val last=messages.lastOrNull()?:return stop("Chat opened. No identifiable message text is visible.")
                return finish("${plan.query} · Last visible message\n${last.label}")
            }
            if(editor==null)return stop("No identifiable message editor. Nothing sent.")
            if(!typed){
                if(editor.value.isNotBlank())return stop("Existing draft preserved. Clear it in the app before retrying.")
                typed=true
                return AgentMove(AgentAction.TYPE,editor.id,plan.message)
            }
            if(editor.value!=plan.message)return stop("Draft does not match your request. Nothing sent.")
            if(plan.kind==RoutineKind.CHAT_DRAFT)return finish("Draft verified in ${plan.query}. Nothing sent.")
            val send=nodes.singleOrNull{it.click&&AgentProtocol.isOutbound(it)&&it.key() in setOf("send","send_button","send_message_button")}
            return if(send!=null)click(send) else stop("Draft ready. No unique Send button. Nothing sent.")
        }
        if(opened||typed)return stop("Could not verify the chat title for ${plan.query}. No message sent.")
        if(!searched){
            if(field!=null){
                searched=true
                return AgentMove(AgentAction.TYPE,field.id,plan.query)
            }
            val search=nodes.firstOrNull{it.click&&(it.label.lowercase() in setOf("search","search chats","search mail","search in mail","શોધો","खोजें")||it.key() in setOf("menuitem_search","search","search_icon","search_button","search_bar"))}
            if(search!=null)return click(search)
        }
        if(plan.kind==RoutineKind.SEARCH){
            return if(searched&&field?.value==plan.query)finish("Entered “${plan.query}” in search. Check the results in the app.")
            else stop("Could not verify the search field.")
        }
        val rows=nodes.filter{!it.edit&&it.matchesName()}.mapNotNull{label->
            nodes.filter{it.click&&it.path.isNotEmpty()&&label.path.take(it.path.size)==it.path}
                .maxByOrNull{it.path.size}
        }.distinctBy{it.path}
        if(rows.size!=1)return stop("Found ${rows.size} exact matches for ${plan.query}. Open the correct chat and try again.")
        opened=true
        return click(rows.single())
    }
}
