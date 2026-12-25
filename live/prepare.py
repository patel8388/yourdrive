"""Build YourDrive Live from the checked-in MIT snapshot. Never edit upstream in place."""
from pathlib import Path
import shutil
import sys

root = Path(__file__).resolve().parent.parent
upstream = root / "joyride"
dest = root / "live" / "build" / ("emulator" if "--emulator" in sys.argv else "phone")
if dest.exists():
    shutil.rmtree(dest)
shutil.copytree(upstream, dest, ignore=shutil.ignore_patterns(".gradle", "build", "local.properties"))
main = dest / "app/src/main"
src = main / "java/inc/fun/joyride"
res = main / "res"
tests = dest / "app/src/androidTest/java/inc/fun/joyride"
def patch(path, changes, notice=False):
    data = path.read_text()
    for original, replacement in changes:
        if original not in data:
            raise RuntimeError(f"Review upstream change in {path.name}: {original[:60]}")
        data = data.replace(original, replacement)
    if notice:
        data = "// Modified by Shreeji Tech Ventures for YourDrive Live (branding and session disclosure).\n" + data
    path.write_text(data)

gradle = [
    ('applicationId = "inc.fun.joyride"', 'applicationId = "com.shreeji.yourdrive.live"'),
    ('versionName = "0.1.27"', 'versionName = "0.6.0-live"'),
]
if "--emulator" in sys.argv:
    gradle.append(('listOf("arm64-v8a", "armeabi-v7a")', 'listOf("x86_64")'))
patch(dest / "app/build.gradle.kts", gradle)
shutil.copy2(upstream / "LICENSE", main / "assets/licenses/joyride-MIT.txt")
shutil.copy2(root / "live/NOTICE.md", main / "assets/licenses/YourDrive-Live.md")
shutil.copy2(root / "app/src/main/res/drawable/ic_yourdrive.xml", res / "drawable/ic_yourdrive.xml")
patch(res / "mipmap-anydpi/ic_launcher.xml", [("@drawable/cursor", "@drawable/ic_yourdrive")])
patch(res / "drawable/ic_launcher_background.xml", [("@color/joy_wash", "#0B1324")])
patch(res / "values/colors.xml", [("#459DFF", "#41E3BD")])
patch(res / "values/styles.xml", [("#000000", "#0B1324"), ("#67B3FF", "#41E3BD")])
patch(res / "values/galaxy.xml", [("Joyride.", "YourDrive Live.")])
patch(dest / "app/src/debug/res/values/strings.xml", [
    ("Joyride Dev", "YourDrive Live"), ("Joyride Controls (Dev)", "YourDrive Live Controls")])
sharing = "Live sessions share your screen and microphone with ChatGPT. Requires Skydive access. Stop ends sharing and control."
patch(res / "values/strings.xml", [
    ("While in use, Joyride shares microphone and screen input with ChatGPT.", sharing),
    ("An experiment by ", "Based on Joyride by "),
    ("Joyride", "YourDrive Live"),
    ("Based on YourDrive Live by ", "Based on Joyride by "),
    ("Hi, I'm Joy.", "Welcome to YourDrive Live."),
    ("Start a voice session with Joy.", "Start a YourDrive Live session."),
    ("to let Joy use any apps you have installed.", "to allow taps, swipes and typing across apps while sharing your screen."),
])
patch(src / "MainActivity.kt", [
    ("I'm powered by ChatGPT", "Connect YourDrive Live"),
    ("I can use any app you ask me to", "Allow phone control"),
    ("Touch and hold Joyride,", "Touch and hold YourDrive Live,"),
    ("https://discord.gg/qYBbGmwBhr", "https://github.com/patel8388/yourdrive/blob/main/live/README.md"),
    ("screen.setBackgroundColor(Color.BLACK)", "screen.setBackgroundColor(0xff0b1324.toInt())"),
])
patch(src / "art/SetupViews.kt", [
    ("0xffe6e6e6", "0xfff0f7ff"), ("0xffa1a1a6", "0xffb5c5d7"),
    ("cornerRadius = dp(100)", "cornerRadius = dp(18)"),
    ("if (primary) Color.WHITE else 0xff262626.toInt()", "if (primary) 0xff41e3bd.toInt() else 0xff20354c.toInt()"),
    ("You can ask me to do anything on your phone and I can do it ", "Give a voice command and watch the phone. "),
    ("really, really fast.", "Stop at any time."),
    ("Join our Discord", "Session guide"),
    ("val size = context.dp(204)", """val size = context.dp(204)
        addView(context.label("YourDrive Live", size = 20, color = 0xff41e3bd.toInt(), weight = 700).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(MATCH_PARENT, context.dp(48), Gravity.TOP or Gravity.START).apply {
            topMargin = context.dp(8)
            marginStart = context.dp(22)
            marginEnd = context.dp(72)
        })
        control.background = GradientDrawable().apply {
            setColor(0xff152337.toInt())
            cornerRadius = context.dp(44).toFloat()
            setStroke(context.dp(2), 0xff41e3bd.toInt())
        }"""),
    ('button.text = if (live) "Stop" else "Start"', '''button.text = if (live) "Stop" else "Start"
        button.setTextColor(if (live) 0xffffae9e.toInt() else 0xff41e3bd.toInt())'''),
], notice=True)
# Keep assertions about the displayed labels aligned with this edition.
patch(tests / "SetupTest.kt", [
    ("Start Joyride", "Start YourDrive Live"),
    ("Start a voice session with Joy.", "Start a YourDrive Live session."),
    ("An experiment by fun.inc", "Based on Joyride by fun.inc"),
    ("Hi, I'm Joy.", "Welcome to YourDrive Live."),
    ("You can ask me to do anything on your phone and I can do it really, really fast.", "Give a voice command and watch the phone. Stop at any time."),
    ('sentence.indexOf("really")', 'sentence.indexOf("Stop")'),
    ("I'm powered by ChatGPT", "Connect YourDrive Live"),
    ("While in use, Joyride shares microphone and screen input with ChatGPT.", sharing),
    ("I can use any app you ask me to", "Allow phone control"),
    ("Join our Discord", "Session guide")
])
print(dest)

# Add the same tested local and external-provider engine as Device Agent.
from integrate import add_models
add_models(root, dest)
