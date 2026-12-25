/* Adapted from Joyride's MIT LoopbackTest. Copyright (c) 2026 Thomas Dimson
 * and contributors. Exercises the real transport independently of video on CI. */
package inc.`fun`.joyride.skydive

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.webrtc.*
import java.nio.ByteBuffer

class DataChannelTest {
    @Test fun localWebRtcCommandRoundTrip():Unit=runBlocking{
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        val factory=PeerConnectionFactory.builder().createPeerConnectionFactory()
        val config=PeerConnection.RTCConfiguration(emptyList()).apply{
            sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy=PeerConnection.BundlePolicy.MAXBUNDLE
        }
        val left=PeerEvents()
        val right=PeerEvents()
        val a=factory.createPeerConnection(config,left)!!
        val b=factory.createPeerConnection(config,right)!!
        listOf(a,b).forEach { it.setAudioPlayout(false);it.setAudioRecording(false) }
        a.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY))
        val init=DataChannel.Init().apply{negotiated=true;id=0}
        val client=a.createDataChannel("",init)
        val server=b.createDataChannel("",init)
        val received=Channel<String>(8)
        val messages=Channel<String>(8)
        val sent=Channel<String>(8)
        val ready=CompletableDeferred<Unit>()
        val opened=CompletableDeferred<Unit>()
        val calls=SkydiveCalls(context,{sent.trySend(it)},{ready.complete(Unit)},
            {ready.completeExceptionally(IllegalStateException("Closed"))}) {method,p,ack->
            if(method=="type_text")received.trySend(p.getString("text"))
            ack(true)
        }
        fun observe(channel:DataChannel,consume:(String)->Unit){
            channel.registerObserver(object:DataChannel.Observer{
                override fun onBufferedAmountChange(previous:Long){}
                override fun onStateChange(){if(channel===server&&channel.state()==DataChannel.State.OPEN)opened.complete(Unit)}
                override fun onMessage(buffer:DataChannel.Buffer)=consume(Charsets.UTF_8.decode(buffer.data).toString())
            })
        }
        fun DataChannel.text(data:String){check(send(DataChannel.Buffer(ByteBuffer.wrap(data.toByteArray()),false)))}
        observe(client){calls.post("event",it)}
        observe(server){messages.trySend(it)}
        var progress="peer connection"
        try{
            withTimeout(55000L){
                val offer=Description().also{a.createOffer(it,MediaConstraints())}.await()!!
                Description().also{a.setLocalDescription(it,offer)}.await()
                left.gathered.await()
                Description().also{b.setRemoteDescription(it,a.localDescription)}.await()
                val answer=Description().also{b.createAnswer(it,MediaConstraints())}.await()!!
                Description().also{b.setLocalDescription(it,answer)}.await()
                right.gathered.await()
                calls.post("start",JSONObject().put("id","demo").put("task","type").put("ink",true))
                Description().also{a.setRemoteDescription(it,b.localDescription)}.await()
                progress="opening channel"
                opened.await()
                progress="session handshake"
                server.text("""{"type":"session.created","session":{"id":"demo"}}""")
                client.text(sent.receive())
                val request=JSONObject(messages.receive())
                assertEquals("input.text.append",request.getString("type"))
                server.text(JSONObject().put("type","input.accepted").put("delivery","inference_transport")
                    .put("client_event_id",request.getString("event_id")).toString())
                progress="accepting task"
                ready.await()
                progress="delivering action"
                // Deliberately synthetic metadata. This test sends no screen or audio.
                val stamp=System.currentTimeMillis()+2208988800000L
                calls.post("frame",JSONObject().put("frame_id",stamp).put("input_video_capture_ntp_ms",stamp)
                    .put("width",540).put("height",1212).put("input_window",7))
                server.text("""{"type":"computer.commands","batch_seq":0,"updates":[{"op":"ready","command_id":"1","input_video_capture_ntp_ms":$stamp,"command":{"type":"computer.text","text":"Hello from YourDrive"}}]}""")
                assertEquals("Hello from YourDrive",received.receive())
                progress="acknowledging action"
                client.text(sent.receive())
                assertEquals("succeeded",JSONObject(messages.receive()).getJSONArray("results").getJSONObject(0).getString("status"))
            }
        }catch(e:TimeoutCancellationException){
            throw AssertionError("Timed out during $progress. ICE "+a.iceConnectionState()+" / "+b.iceConnectionState()+" Data "+client.state()+" / "+server.state(),e)
        }finally{
            calls.close()
            client.unregisterObserver();server.unregisterObserver()
            client.dispose();server.dispose()
            a.dispose();b.dispose();factory.dispose()
        }
    }
}
