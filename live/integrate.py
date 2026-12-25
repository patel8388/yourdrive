"""Compose both clients in a single package while keeping their session state separate."""
from pathlib import Path
from xml.etree import ElementTree as ET
import shutil

ANDROID = "{http://schemas.android.com/apk/res/android}"
ET.register_namespace("android",ANDROID[1:-1])

def replace(file,old,new):
    text=file.read_text()
    if old not in text:
        raise ValueError(f"Update integration for {file}: missing {old[:50]}")
    file.write_text(text.replace(old,new,1))

def add_models(root: Path,dest: Path):
    module=dest/"app"
    main=module/"src/main"
    source=root/"app/src"
    for group in ("main","deviceAgent","test","androidTestDeviceAgent"):
        output={"test":"test","androidTestDeviceAgent":"androidTest"}.get(group,"main")
        shutil.copytree(source/group/"java/com",module/f"src/{output}/java/com",dirs_exist_ok=True)
    activity=main/"java/com/shreeji/yourdrive/MainActivity.kt"
    replace(activity,"import android.Manifest","import android.Manifest\nimport inc.`fun`.joyride.R")
    replace(activity.parent/"device/ScreenCaptureService.kt","import com.shreeji.yourdrive.R","import inc.`fun`.joyride.R")
    replace(activity,"{YourDriveApp()}",'{YourDriveApp(intent.getBooleanExtra("models",false))}')
    replace(activity,"fun YourDriveApp(vm:", "fun YourDriveApp(openModels:Boolean,vm:")
    replace(activity,"if(DeviceAgent.available)Screen.AGENT else Screen.HOME",
            'if(openModels)Screen.MODELS else Screen.AGENT')
    replace(activity,'"YourDrive Agent"','"Phone agent"')
    replace(activity,'Enable YourDrive Device Agent Controls','Enable YourDrive Agent Controls')
    replace(activity,'val targets=TaskRouting.targets(vm.prompt)','''if(inc.`fun`.joyride.skydive.SkydiveForeground.active!=null){
            speechError="Stop screen sharing in Live before running a phone task.";return
        }
        val targets=TaskRouting.targets(vm.prompt)''')
    replace(activity.parent/"agent/PhoneAgentService.kt","if(job?.isActive==true", "if(inc.`fun`.joyride.skydive.SkydiveForeground.active!=null)return false\n        if(job?.isActive==true")
    live=main/"java/inc/fun/joyride/MainActivity.kt"
    # The model UI adds AppCompat. Scope its theme to the two animated buttons.
    setup=live.parent/"art/SetupViews.kt"
    for owner in ("this","context"):
        replace(setup, f"object : Button({owner})",
                "object : androidx.appcompat.widget.AppCompatButton("
                f"android.view.ContextThemeWrapper({owner}, androidx.appcompat.R.style.Theme_AppCompat_NoActionBar))")
    replace(live,"private fun startVoice() {",'''private fun startVoice() {
        if (com.shreeji.yourdrive.agent.AgentBridge.state.value.running) {
            Toast.makeText(this, "Stop the running phone task before starting Live", Toast.LENGTH_LONG).show()
            return
        }''')
    replace(module/"../kernel/service/src/inc/fun/joyride/skydive/SkydiveForeground.kt",
            'if (active != null) return START_NOT_STICKY','''if (active != null) return START_NOT_STICKY
        if (com.shreeji.yourdrive.agent.AgentBridge.state.value.running) {
            stopSelf()
            return START_NOT_STICKY
        }''')
    shutil.copy2(root/"live/ModePicker.kt",live.parent/"ModePicker.kt")
    shutil.copy2(root/"live/ModePickerTest.kt",module/"src/androidTest/java/inc/fun/joyride/ModePickerTest.kt")
    for path in ["main/res/xml/file_paths.xml","deviceAgent/res/xml/agent_accessibility.xml"]:
        shutil.copy2(source/path,main/"res/xml")
    shutil.copy2(source/"main/res/values/styles.xml",main/"res/values/agent_theme.xml")
    keys=ET.parse(source/"deviceAgent/res/values/strings.xml")
    items=keys.getroot()
    items.remove(items.find("string[@name='app_name']"))
    items.find("string[@name='agent_service_name']").text="YourDrive Agent Controls"
    keys.write(main/"res/values/agent_names.xml",encoding="utf-8")
    target=ET.parse(main/"AndroidManifest.xml")
    top=target.getroot()
    app=top.find("application")
    entry=app.find("activity")
    entry.set(ANDROID+"exported","false")
    launcher=ET.SubElement(app,"activity",{ANDROID+"name":".ModePicker",ANDROID+"exported":"true"})
    intent=entry.find("intent-filter")
    entry.remove(intent)
    launcher.append(intent)
    for folder in ["main","deviceAgent"]:
        incoming=ET.parse(source/folder/"AndroidManifest.xml").getroot()
        for permission in incoming.findall("uses-permission"):
            if permission.get(ANDROID+"name") not in [q.get(ANDROID+"name") for q in top.findall("uses-permission")]:
                top.insert(0,permission)
        top.find("queries").extend(incoming.find("queries"))
        for component in incoming.find("application"):
            name=component.get(ANDROID+"name","")
            if name.startswith("."):
                name="com.shreeji.yourdrive"+name
                component.set(ANDROID+"name",name)
            if name.endswith("QuickTile") or any(e.get(ANDROID+"name")==name for e in app):
                continue
            if component.tag=="activity":
                component.set(ANDROID+"exported","false")
                for child in list(component):component.remove(child)
            app.append(component)
    ET.indent(target)
    target.write(main/"AndroidManifest.xml",encoding="utf-8")
    replace(dest/"build.gradle.kts",'dependencies { classpath(', 'dependencies { classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.3.10"); classpath(')
    gradle=module/"build.gradle.kts"
    replace(gradle,'plugins { id("com.android.application") }','plugins { id("com.android.application"); id("org.jetbrains.kotlin.plugin.compose") }')
    replace(gradle,"    compileSdk = 37","    compileSdk = 37\n    buildFeatures { compose = true }\n    packaging.resources.excludes += \"/META-INF/{AL2.0,LGPL2.1}\"")
    deps=(root/"app/build.gradle.kts").read_text().split("dependencies {",1)[1].splitlines()
    deps.append('    implementation("androidx.appcompat:appcompat:1.7.1")')
    deps=[line for line in deps if line.strip().startswith(("implementation(","testImplementation(","androidTestImplementation(")) and
          not any(m in line for m in ["junit:junit","org.json:json","kotlinx-coroutines-android","androidx.test:runner","androidx.test.ext:junit"])]
    replace(gradle,"dependencies {\n","dependencies {\n"+"\n".join(deps)+"\n")
    shutil.copy2(root/"live/ProviderActionsTest.kt",module/"src/test/java/com/shreeji/yourdrive/ai/ProviderActionsTest.kt")
    # Preserve the real hardware test on phones. AVDs without hardware AVC
    # still run a separate true WebRTC data channel and command-bridge test.
    if dest.name=="emulator":
        test=module/"src/androidTest/java/inc/fun/joyride/LoopbackTest.kt"
        replace(test,'assertTrue("No hardware encoder", encoder.supportedCodecs.isNotEmpty())',
            '''if(encoder.supportedCodecs.isEmpty()){
            calls.close()
            egl.release()
            org.junit.Assume.assumeTrue("AVD lacks a hardware AVC encoder. Run original video test on ARM.",false)
        }''')
        # Allow slow software-rendered AVDs time to finish the same animation.
        overlay=test.parent/"OverlayTest.kt"
        overlay.write_text(overlay.read_text().replace(".await(3, TimeUnit.SECONDS)",".await(12, TimeUnit.SECONDS)"))
        shutil.copy2(root/"live/KeyStorageTest.kt",test.parent/"KeyStorageTest.kt")
        shutil.copy2(root/"live/DataChannelTest.kt",test.parent/"DataChannelTest.kt")
