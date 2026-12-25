package com.shreeji.yourdrive.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AgentController {
    fun start(request:AgentRequest):Boolean
    fun stop()
}
/** In-process only. No broadcast, exported command API, or persisted screen data. */
object AgentBridge {
    private val mutable=MutableStateFlow(AgentRunState())
    val state:StateFlow<AgentRunState> = mutable.asStateFlow()
    private var controller:AgentController?=null
    fun connect(value:AgentController){controller=value;mutable.value=AgentRunState(connected=true,stage="Controls connected")}
    fun disconnect(value:AgentController){if(controller===value){controller=null;mutable.value=mutable.value.copy(connected=false,running=false,stage="Controls disconnected")}}
    fun update(value:AgentRunState){mutable.value=value}
    fun start(request:AgentRequest)=controller?.start(request)==true
    fun stop(){controller?.stop()}
}
