package inc.`fun`.joyride

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class ModePickerTest {
    private fun buttons(view:View):List<Button> = when(view) {
        is Button -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap{buttons(view.getChildAt(it))}
        else -> emptyList()
    }
    @Test fun modelsOpenWithoutChatGpt(){
        val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
        ActivityScenario.launch(ModePicker::class.java).use{scenario->
            scenario.onActivity{a->
                val choices=buttons(a.window.decorView)
                assertEquals(listOf("Open Live","Run a phone task","Models & API keys"),choices.map{it.text.toString()})
                choices.last().performClick()
            }
            for(attempt in 1..30){
                val root=ui.rootInActiveWindow
                if(root?.findAccessibilityNodeInfosByText("AI models")?.isNotEmpty()==true)return@use
                Thread.sleep(300)
            }
            fail("Provider setup did not open")
        }
    }
}
