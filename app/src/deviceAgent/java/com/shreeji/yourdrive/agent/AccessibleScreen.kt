package com.shreeji.yourdrive.agent

import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import java.security.MessageDigest

internal class AccessibleScreen(private val rootProvider:()->AccessibilityNodeInfo?,private val allowed:()->Boolean) {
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
    fun snapshotFor(targetApp:AgentTarget):AgentSnapshot? {
        if(!allowed())return null
        val root=rootProvider()?:return null
        if(root.packageName?.toString()!=targetApp.pkg)return null
        val nodes=mutableListOf<AgentNode>()
        var visited=0
        fun walk(node:AccessibilityNodeInfo,path:List<Int>,depth:Int){
            if(depth>20||visited++>=220||!node.isVisibleToUser||node.packageName?.toString()!=targetApp.pkg)return
            if(nodeProtected(node))error("Protected/password field detected. Session stopped without reading it.")
            val raw=labels(node)
            val rid=node.viewIdResourceName.orEmpty().take(120)
            if(AgentProtocol.sensitive(raw+" "+rid.replace('_',' ')))error("Potential authentication or protected content detected. Session stopped.")
            // Redact common long numeric identifiers instead of passing them to a planner.
            val label=(if(raw.isBlank()&&node.isClickable)childLabels(node,targetApp.pkg) else raw)
                .replace(Regex("(?<![0-9])[0-9][0-9 -]{11,22}[0-9](?![0-9])"),"[redacted]")
            val click=node.isClickable&&node.isEnabled
            val edit=node.isEditable&&node.isEnabled
            val scroll=node.isScrollable&&node.isEnabled
            if(nodes.size<120&&(label.isNotBlank()||click||edit||scroll))
                nodes+=AgentNode(nodes.size,path,label,rid,click,edit,scroll,
                    if(edit && !(Build.VERSION.SDK_INT>=26 && node.isShowingHintText))node.text?.toString().orEmpty().take(501) else "")
            for(i in 0 until minOf(node.childCount,40)){
                if(visited>=220)break
                node.getChild(i)?.let{walk(it,path+i,depth+1)}
            }
        }
        walk(root,emptyList(),0)
        val stable=root.windowId.toString()+"|"+nodes.joinToString("|"){it.toString()}
        val stamp=MessageDigest.getInstance("SHA-256").digest(stable.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 0xff)}
        return AgentSnapshot(targetApp.pkg,stamp,nodes)
    }
    fun executeFor(targetApp:AgentTarget,snapshot:AgentSnapshot,node:AgentNode,move:AgentMove):Boolean{
        if(!allowed())return false
        val current=snapshotFor(targetApp)?:return false
        if(current.stamp!=snapshot.stamp||current.nodes.firstOrNull{it.id==node.id}!=node)return false
        val root=rootProvider()?:return false
        if(root.packageName?.toString()!=targetApp.pkg)return false
        var target=root
        for(index in node.path){target=target.getChild(index)?:return false}
        if(!target.isVisibleToUser||target.packageName?.toString()!=targetApp.pkg||nodeProtected(target)||!target.isEnabled)return false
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
}
