package com.shreeji.yourdrive.ai

import com.shreeji.yourdrive.agent.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProviderActionsTest {
    @Test fun allProvidersProduceAnExecutableScreenAction()=runBlocking{
        for (provider in Provider.entries){
            val settings=CloudSettings(provider,"model-test","https://example.org/api/v1",3)
            val key="fixture-only"
            val payload=JSONObject().put("action","click").put("id",7).toString()
            val http=OkHttpClient.Builder().addInterceptor{chain->
                val request=chain.request()
                assertTrue(request.url.toString().startsWith(settings.base()+"/"))
                val part=JSONObject().put("text",payload)
                val parts=JSONArray().put(part)
                val body=when(provider){
                    Provider.CLAUDE->{
                        assertEquals(key,request.header("x-api-key"))
                        JSONObject().put("content",parts)
                    }
                    Provider.GEMINI->{
                        assertEquals(key,request.header("x-goog-api-key"))
                        JSONObject().put("candidates",JSONArray().put(JSONObject().put("content",JSONObject().put("parts",parts))))
                    }
                    else->{
                        assertEquals("Bearer $key",request.header("Authorization"))
                        JSONObject().put("choices",JSONArray().put(JSONObject().put("message",JSONObject().put("content",payload))))
                    }
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                    .message("Fixture").body(body.toString().toResponseBody()).build()
            }.build()
            val reply=CloudClient({name->assertEquals(settings.credentialName(),name);key},http)
                .complete(settings,AgentProtocol.SYSTEM,PlannerCheck.prompt)
            assertTrue(PlannerCheck.result(reply.text,provider.name).contains("Passed"))
            assertTrue(PlannerCheck.result("Sure, I will search",provider.name).contains("failed"))
            val move=AgentProtocol.parse(reply.text)
            assertEquals(AgentMove(AgentAction.CLICK,7),move)
            assertEquals(AgentDecision.AUTO,AgentProtocol.decide(move,AgentNode(7,listOf(0),"Search","search",true,false,false),false,false))
        }
    }
}
