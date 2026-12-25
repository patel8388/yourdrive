package inc.`fun`.joyride

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import com.shreeji.yourdrive.agent.AgentBridge
import com.shreeji.yourdrive.MainActivity as AgentActivity
import inc.`fun`.joyride.skydive.SkydiveForeground

class ModePicker : Activity() {
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private val mint=Color.rgb(65,227,189)
    private val ink=Color.rgb(240,247,255)
    private val muted=Color.rgb(185,204,223)
    private fun label(value:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply{
        text=value
        textSize=size
        setTextColor(color)
        if(bold)typeface=Typeface.DEFAULT_BOLD
        setLineSpacing(dp(3).toFloat(),1f)
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val content=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(22),dp(30),dp(22),dp(30))
        }
        val scroll=ScrollView(this).apply{
            isFillViewport=true
            setOnApplyWindowInsetsListener{view,insets->
                val safe=insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                view.setPadding(safe.left,safe.top,safe.right,safe.bottom)
                insets
            }
            addView(content,MATCH_PARENT,WRAP_CONTENT)
        }
        setContentView(scroll)
        content.addView(ImageView(this).apply{setImageResource(R.drawable.ic_yourdrive)},dp(58),dp(58))
        content.addView(label("YourDrive Live",30f,ink,true).apply{setPadding(0,dp(12),0,dp(20))})
        fun card(title:String,detail:String,action:String,run:()->Unit){
            val group=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL
                setPadding(dp(20),dp(18),dp(20),dp(18))
                background=GradientDrawable().apply{setColor(Color.rgb(21,35,55));cornerRadius=dp(22).toFloat()}
            }
            group.addView(label(title,20f,ink,true))
            group.addView(label(detail,15f,muted).apply{setPadding(0,dp(8),0,dp(16))})
            group.addView(Button(this).apply{
                text=action
                isAllCaps=false
                textSize=16f
                filterTouchesWhenObscured=true
                setTextColor(Color.rgb(8,27,36))
                background=GradientDrawable().apply{setColor(mint);cornerRadius=dp(14).toFloat()}
                setOnClickListener{run()}
            },MATCH_PARENT,dp(52))
            content.addView(group,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply{bottomMargin=dp(14)})
        }
        card("Live voice & screen","Speak while you work across apps. Shares your microphone and screen with OpenAI. Requires ChatGPT with Skydive access.","Open Live"){
            if(AgentBridge.state.value.running)startActivity(Intent(this,AgentActivity::class.java))
            else startActivity(Intent(this,MainActivity::class.java))
        }
        fun agent(models:Boolean){
            if(SkydiveForeground.active!=null){
                Toast.makeText(this,"Stop Live before opening the phone agent",Toast.LENGTH_LONG).show()
                startActivity(Intent(this,MainActivity::class.java))
            }else startActivity(Intent(this,AgentActivity::class.java).putExtra("models",models))
        }
        card("Phone agent","Give a voice or text task to a local model, Gemini or another API. Uses visible controls in one app at a time. No ChatGPT login required.","Run a phone task"){agent(false)}
        content.addView(Button(this).apply{
            text="Models & API keys"
            isAllCaps=false
            setTextColor(mint)
            textSize=17f
            background=null
            filterTouchesWhenObscured=true
            setOnClickListener{agent(true)}
        },MATCH_PARENT,dp(54))
        content.addView(label("The Live widget and Quick Settings tile start Live voice sessions.",13f,muted))
    }
}
