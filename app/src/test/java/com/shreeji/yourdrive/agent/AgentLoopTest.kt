package com.shreeji.yourdrive.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AgentLoopTest {
    private val target=AgentTargets.all.first()
    private fun node(id:Int,label:String,resource:String="",click:Boolean=false,edit:Boolean=false,scroll:Boolean=false)=
        AgentNode(id,listOf(id),label,resource,click,edit,scroll)
    private fun snap(stamp:String,vararg nodes:AgentNode)=AgentSnapshot(target.pkg,stamp,nodes.toList())
    private class Fixture(val screens:List<AgentSnapshot>,val approvals:Boolean=true,val stale:Boolean=false):AgentDriver{
        var index=0;val performed=mutableListOf<AgentMove>();val reviewed=mutableListOf<String>()
        override fun snapshot()=screens.getOrNull(index)
        override fun execute(snapshot:AgentSnapshot,node:AgentNode,move:AgentMove):Boolean{
            if(stale||snapshot!=screens.getOrNull(index))return false
            performed+=move;index++;return true
        }
        override suspend fun approve(detail:String):Boolean{reviewed+=detail;return approvals}
        override fun status(value:String){}
    }
    @Test fun completesMultistepSearchDraftAndReviewedSend()=runBlocking {
        val fixture=Fixture(listOf(
            snap("a",node(0,"Search","search",click=true)),
            snap("b",node(0,"Search chats","search_src_text",edit=true)),
            snap("c",node(0,"Asha","conversation_row",click=true)),
            snap("d",node(0,"Message","entry",edit=true)),
            snap("e",node(0,"Hello","entry",edit=true),node(1,"Send","send",click=true)),
            snap("f",node(0,"Hello"))
        ))
        val actions=ArrayDeque(listOf("""{"action":"click","id":0}""","""{"action":"type","id":0,"text":"Asha"}""",
            """{"action":"click","id":0}""","""{"action":"type","id":0,"text":"Hello"}""","""{"action":"click","id":1}"""))
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Send Asha Hello",true,true,"mock"){_,_->actions.removeFirst()})
        assertEquals(5,fixture.performed.size)
        assertEquals(2,fixture.reviewed.size)
        assertTrue(result.contains("UI changed"))
        assertTrue(result.contains("delivery confirmation"))
    }
    @Test fun sendWithoutConsentDenied()=runBlocking {
        val fixture=Fixture(listOf(snap("a",node(0,"Send","send",click=true))))
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Read latest message",false,false,"mock"){_,_->"""{"action":"click","id":0}"""})
        assertTrue(fixture.performed.isEmpty());assertTrue(result.contains("not allowed"))
    }
    @Test fun refusedApprovalNeverExecutes()=runBlocking{
        val fixture=Fixture(listOf(snap("a",node(0,"Send","send",click=true))),approvals=false)
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Send hello",true,true,"mock"){_,_->"""{"action":"click","id":0}"""})
        assertTrue(fixture.performed.isEmpty());assertTrue(result.contains("not approved"))
    }
    @Test fun staleScreenNeverExecutes()=runBlocking{
        val fixture=Fixture(listOf(snap("a",node(0,"Search","search",click=true))),stale=true)
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Find Asha",false,false,"mock"){_,_->"""{"action":"click","id":0}"""})
        assertTrue(fixture.performed.isEmpty());assertTrue(result.contains("changed"))
    }
    @Test fun refusesCrossPackageScreen()=runBlocking{
        val fixture=Fixture(listOf(AgentSnapshot("other.app","a",listOf(node(0,"Search",click=true)))))
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Find Asha",false,false,"mock"){_,_->error("Planner must not see other app")})
        assertTrue(result.contains("app changed"))
    }
    @Test fun readOnlyResultWithoutAction()=runBlocking{
        val fixture=Fixture(listOf(snap("a",node(0,"Meeting at 3 PM"))))
        val result=AgentLoop(fixture,{},{}).run(AgentRequest(target,"Read the visible message",false,false,"mock"){_,prompt->
            assertTrue(prompt.contains("Meeting at 3 PM"))
            """{"action":"finish","text":"Meeting at 3 PM"}"""
        })
        assertTrue(fixture.performed.isEmpty());assertTrue(result.contains("Meeting at 3 PM"))
    }
    @Test fun protectedAndUnsupportedActionsDenied(){
        assertTrue(AgentProtocol.sensitive("Enter verification code"))
        assertTrue(AgentProtocol.unsafeTask("Delete chat"))
        assertEquals(AgentDecision.DENY,AgentProtocol.decide(AgentMove(AgentAction.CLICK,0),node(0,"Pay now",click=true),true,true))
        assertEquals(AgentDecision.DENY,AgentProtocol.decide(AgentMove(AgentAction.TYPE,0,"hello"),node(0,"Password",edit=true),true,true))
        assertEquals(AgentDecision.REVIEW,AgentProtocol.decide(AgentMove(AgentAction.CLICK,0),node(0,"Reply",click=true),true,false))
        for(raw in listOf("""{"action":"shell","id":0}""","""{"action":"click","id":0,"extra":"x"}""","""{"action":"click","id":0} {"action":"click","id":1}""","""{"action":"click","id":-1}"""))
            assertTrue(runCatching{AgentProtocol.parse(raw)}.isFailure)
    }
}
