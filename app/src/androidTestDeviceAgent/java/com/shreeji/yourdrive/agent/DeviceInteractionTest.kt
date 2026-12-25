package com.shreeji.yourdrive.agent

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shreeji.yourdrive.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android accessibility nodes in a test-only inbox. No external accounts or network. */
@RunWith(AndroidJUnit4::class)
class DeviceInteractionTest {
    @Test fun actualClicksSearchAndVerifiedDraft(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ui=instrumentation.uiAutomation
        ui.serviceInfo=ui.serviceInfo.apply{flags=flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS}
        val app=AgentTarget("Test inbox",instrumentation.targetContext.packageName)
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            lateinit var draft:EditText
            scenario.onActivity{a->
                val panel=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(30,160,30,30)}
                a.setContentView(panel)
                fun add(view:View,id:String){
                    view.accessibilityDelegate=object:View.AccessibilityDelegate(){
                        override fun onInitializeAccessibilityNodeInfo(host:View,info:AccessibilityNodeInfo){
                            super.onInitializeAccessibilityNodeInfo(host,info)
                            info.viewIdResourceName="${app.pkg}:id/$id"
                        }
                    }
                    panel.addView(view)
                }
                val search=Button(a).apply{text="Search"}
                add(search,"search")
                search.setOnClickListener{
                    panel.removeAllViews()
                    val field=EditText(a).apply{hint="Search";showSoftInputOnFocus=false}
                    add(field,"search_src_text")
                    field.doAfterTextChanged{value->
                        if(value.toString()=="Asha"){
                            val contact=Button(a).apply{text="Asha"}
                            add(contact,"contact_row")
                            contact.setOnClickListener{
                                panel.removeAllViews()
                                add(TextView(a).apply{text="Asha"},"conversation_contact_name")
                                draft=EditText(a).apply{hint="Message";showSoftInputOnFocus=false}
                                add(draft,"entry")
                            }
                        }
                    }
                }
            }
            ui.waitForIdle(500,5000)
            val surface=AccessibleScreen({ui.rootInActiveWindow},{true})
            assertNull(surface.snapshotFor(AgentTargets.all.first()))
            val log=mutableListOf<String>()
            var reviews=0
            val driver=object:AgentDriver{
                override fun snapshot()=surface.snapshotFor(app)
                override fun execute(snapshot:AgentSnapshot,node:AgentNode,move:AgentMove)=surface.executeFor(app,snapshot,node,move)
                override suspend fun approve(detail:String):Boolean{reviews++;return detail.contains("Hello")}
                override fun status(value:String){log.add(value)}
            }
            val request=AgentRequest(app,"Draft to Asha: Hello",true,false,"fixture",Routine(RoutineKind.CHAT_DRAFT,"Asha","Hello")){_,_->error("Unexpected model")}
            val result=runBlocking{AgentLoop(driver,{log.add(it)},allowedTargets=listOf(app)).run(request)}
            assertTrue("$result $log",result.contains("Draft verified"))
            assertEquals(1,reviews)
            scenario.onActivity{assertEquals("Hello",draft.text.toString())}
        }
    }
}
