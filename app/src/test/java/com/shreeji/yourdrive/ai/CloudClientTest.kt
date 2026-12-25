package com.shreeji.yourdrive.ai

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Protocol
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudClientTest {
    private val testKey="fake-test-key-not-a-real-secret"
    private fun mock(handler:(Request)->Pair<Int,String>):OkHttpClient=OkHttpClient.Builder()
        .addInterceptor{chain->
            val result=handler(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(result.first).message("Mock response")
                .body(result.second.toResponseBody("application/json".toMediaType())).build()
        }.build()
    @Test fun legacyPrimaryAndSeparateSlots(){
        val first=CloudSettings(Provider.GEMINI,"auto","",1)
        assertEquals("GEMINI",first.credentialName())
        assertEquals("GEMINI:2",first.copy(slot=2).credentialName())
        assertEquals("GEMINI:3",first.copy(slot=3).credentialName())
        assertNotEquals(first.credentialName(),first.copy(provider=Provider.OPENAI).credentialName())
        assertEquals("gemini-3.5-flash-lite",first.copy(model="models/gemini-3.5-flash-lite").normalizedModel())
        assertNotEquals(
            CloudSettings(Provider.CUSTOM,"x","https://example.com/v1",1).credentialName(),
            CloudSettings(Provider.CUSTOM,"x","https://other.example/v1",1).credentialName())
    }
    @Test fun autoDiscoversOnlyTextModelsAndUsesSelectedKeySlot()=runBlocking{
        val requested=mutableListOf<String>()
        val lookedUp=mutableListOf<String>()
        val client=CloudClient({name->lookedUp+=name;testKey},mock{request->
            assertEquals(testKey,request.header("x-goog-api-key"))
            assertNull(request.url.queryParameter("key"))
            requested+=request.url.encodedPath
            assertEquals("generativelanguage.googleapis.com",request.url.host)
            if(request.method=="GET"){
                200 to """{"models":[{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-9-flash-image","supportedGenerationMethods":["generateContent"]},{"name":"models/embedding-001","supportedGenerationMethods":["embedContent"]}]}"""
            }else{
                val buffer=Buffer();request.body!!.writeTo(buffer)
                val body=JSONObject(buffer.readUtf8())
                assertEquals("hello",body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))
                assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent",request.url.encodedPath)
                200 to """{"candidates":[{"content":{"parts":[{"text":"internal","thought":true},{"text":"Hello!"}]}}]}"""
            }
        })
        val answer=client.complete(CloudSettings(Provider.GEMINI,"auto","",2),"system","hello")
        assertEquals("Hello!",answer.text)
        assertTrue(answer.source.contains("gemini-3.5-flash-lite"))
        assertEquals(listOf("/v1beta/models","/v1beta/models/gemini-3.5-flash-lite:generateContent"),requested)
        assertTrue(lookedUp.all{it=="GEMINI:2"})
    }
    @Test fun rejectedKeyHasDiagnosticWithoutRawSecret()=runBlocking{
        val client=CloudClient({testKey},mock{401 to """{"error":{"message":"$testKey"}}"""})
        val failure=runCatching{client.complete(CloudSettings(Provider.GEMINI,"gemini-3.5-flash-lite",""),"system","hello")}.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("HTTP 401"))
        assertFalse(failure?.message.orEmpty().contains(testKey))
    }
    @Test fun otherProviderUsesScopedBearerKey()=runBlocking{
        val client=CloudClient({name->assertEquals("MISTRAL:3",name);testKey},mock{request->
            assertEquals("https://api.mistral.ai/v1/chat/completions",request.url.toString())
            assertEquals("Bearer $testKey",request.header("Authorization"))
            assertNull(request.header("x-goog-api-key"))
            200 to """{"choices":[{"message":{"content":"OK"}}]}"""
        })
        assertEquals("OK",client.complete(CloudSettings(Provider.MISTRAL,"mistral-small-latest","",3),"s","p").text)
    }
    @Test fun missingKeyNeverCallsNetwork()=runBlocking{
        val client=CloudClient({null},mock{error("No HTTP request is allowed without a saved key")})
        assertTrue(runCatching{client.complete(CloudSettings(Provider.GEMINI,"auto",""),"s","p")}.exceptionOrNull()?.message.orEmpty().contains("Save a readable API key"))
    }
    @Test fun modelsExcludeUnsupportedMethodsAndAutoAvoidsLivePreview(){
        val result=GeminiModels.fromResponse(JSONObject("""{"models":[{"name":"models/embed","supportedGenerationMethods":["embedContent"]},{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-9-flash-preview","supportedGenerationMethods":["generateContent"]}]}"""))
        assertEquals(listOf("gemini-3.5-flash-lite","gemini-9-flash-preview"),result)
        assertEquals("gemini-3.5-flash-lite",GeminiModels.autoPick(result))
        assertNull(GeminiModels.autoPick(listOf("gemini-9-flash-preview","gemini-pro","gemini-live-flash")))
    }
    @Test fun everyCatalogDownloadPinnedAndBounded(){
        for(profile in LocalModel.entries){
            assertTrue(profile.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue(profile.url.contains(Regex("/resolve/[0-9a-f]{40}/")))
            assertTrue(profile.minFreeBytes>profile.expectedBytes)
        }
        assertTrue(LocalModel.TINY.expectedBytes<LocalModel.LITE.expectedBytes)
        assertTrue(LocalModel.LITE.expectedBytes<1_000_000_000)
    }
}
