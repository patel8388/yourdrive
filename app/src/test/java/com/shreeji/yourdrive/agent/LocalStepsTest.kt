package com.shreeji.yourdrive.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalStepsTest {
    private val app=AgentTargets.all.first()
    private fun node(id:Int,key:String,text:String,edit:Boolean=false,click:Boolean=false,value:String="")=
        AgentNode(id,listOf(id),text,"com.whatsapp:id/$key",click,edit,false,value)
    private fun screen(vararg nodes:AgentNode)=AgentSnapshot(app.pkg,nodes.contentToString(),nodes.toList())
    private val search=node(0,"search_src_text","Search",edit=true)
    private val header=node(0,"conversation_contact_name","Asha")
    private val editor=node(1,"entry","Message",edit=true)
    private val send=node(2,"send","Send",click=true)
    @Test fun inferAppAndAction(){
        val business=TaskRouting.targets("Open WhatsApp Business").single()
        assertEquals("com.whatsapp.w4b",business.pkg)
        assertTrue(TaskRouting.isLaunch("Open WhatsApp Business",business))
        assertEquals(app,TaskRouting.targets("વોટ્સએપ ખોલો").single())
        assertTrue(TaskRouting.isLaunch("व्हाट्सऐप खोलो",app))
        assertEquals(2,TaskRouting.targets("Open Gmail and WhatsApp").size)
        assertEquals("Asha",Routine.parse("Read the latest message from Asha on WhatsApp",app)?.query)
        assertEquals("Asha",Routine.parse("Open WhatsApp, find Asha's conversation and read the latest message.",app)?.query)
        assertEquals("Gujarati recipes",TaskRouting.search("Search YouTube for Gujarati recipes",AgentTargets.all.first{it.label=="YouTube"}))
        assertEquals("Ahmedabad",TaskRouting.search("Find Ahmedabad on Google Maps",AgentTargets.all.first{it.label=="Google Maps"}))
        assertEquals(Routine(RoutineKind.CHAT_DRAFT,"Asha","Meeting at 3"),Routine.parse("WhatsApp draft to Asha: Meeting at 3",app))
        assertEquals(Routine(RoutineKind.CHAT_SEND,"Het","Hello"),Routine.parse("Send a WhatsApp message to Het saying Hello",app))
        assertEquals("Het",Routine.parse("Read the latest WhatsApp message from Het",app)?.query)
        assertNull(Routine.parse("Open WhatsApp and summarize visible texts",app))
    }
    @Test fun localSearchAndSendNeverCallModel()=runBlocking{
        val task="WhatsApp send to Asha: Hello"
        val steps=listOf(screen(node(0,"menuitem_search","Search",click=true)),screen(search),
            screen(search.copy(value="Asha"),node(1,"contact_row","Asha",click=true)),
            screen(header,editor),screen(header,editor.copy(value="Hello"),send),screen(header,editor,node(2,"message_text","Hello")))
        var pos=0
        val approvals=mutableListOf<String>()
        val driver=object:AgentDriver{
            override fun snapshot()=steps[pos]
            override fun execute(snapshot:AgentSnapshot,node:AgentNode,move:AgentMove):Boolean{
                assertEquals(snapshot,steps[pos])
                assertEquals(listOf(AgentAction.CLICK,AgentAction.TYPE,AgentAction.CLICK,AgentAction.TYPE,AgentAction.CLICK)[pos],move.action)
                pos++
                return true
            }
            override fun status(value:String){}
            override suspend fun approve(detail:String):Boolean{approvals+=detail;return true}
        }
        val result=AgentLoop(driver,{},{}).run(AgentRequest(app,task,true,true,"local",Routine.parse(task,app)){_,_->error("Unexpected model")})
        assertEquals(5,pos)
        assertEquals(2,approvals.size)
        assertTrue(approvals.last().contains("Asha: Hello"))
        assertTrue(result.contains("delivery confirmation"))
    }
    @Test fun rejectAmbiguousContactAndWrongDraft(){
        val routine=Routine(RoutineKind.CHAT_SEND,"Asha","Hello")
        val local=LocalSteps(routine)
        val row=node(1,"contact_row","Asha",click=true)
        local.next(screen(search))
        assertEquals(AgentAction.STOP,local.next(screen(search,row,row.copy(id=2,path=listOf(2)))).action)
        val run=LocalSteps(routine)
        assertEquals(AgentAction.STOP,run.next(screen(header,editor.copy(value="private draft"))).action)
        assertEquals(AgentAction.TYPE,run.next(screen(header,editor)).action)
        assertEquals(AgentAction.STOP,run.next(screen(header,editor.copy(value="Wrong"),send)).action)
        assertEquals(AgentAction.STOP,run.next(screen(header.copy(label="Different"),editor.copy(value="Hello"),send)).action)
    }
    @Test fun readOnlyReturnsVisibleContent(){
        val plan=LocalSteps(Routine(RoutineKind.CHAT_READ,"Asha"))
        val out=plan.next(screen(header,node(1,"message_text","Old"),node(2,"message_text","Meeting at 4")))
        assertEquals(AgentAction.FINISH,out.action)
        assertTrue(out.text.contains("Meeting at 4"))
        assertFalse(out.text.contains("Old"))
    }
    @Test fun policyResistsSearchLabelInDraft(){
        val fake=editor.copy(label="Search now")
        assertEquals(AgentDecision.DENY,AgentProtocol.decide(AgentMove(AgentAction.TYPE,1,"malicious"),fake,false,false))
    }
}
