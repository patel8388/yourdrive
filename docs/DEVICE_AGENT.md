# YourDrive device agent — 0.5.0 alpha

## Setup
Download the device-agent debug APK from the successful Android CI workflow (not the standard APK). Both flavors use the same application ID and are mutually exclusive. Android may require a matching signing certificate for an update; uninstalling deletes local settings, keys and downloaded models.

1. Open YourDrive and select a supported installed app in Agent.
2. For open-ended tasks, configure a local model or test a cloud API key under Models. Built-in routines skip the planner. A local engine never silently falls back to cloud. Local model downloads are separate and small models may not reliably plan complex tasks.
3. Read the disclosure, open Android Accessibility settings and manually enable YourDrive Device Agent. Android may impose additional accessibility restrictions on directly installed apps; do not disable Play Protect or bypass OS protections.
4. Speak the task or enter it and tap Run task. The app name in the command takes precedence over the picker. Enable drafting if you want text entered; enable sending only if you intend to approve a send action. Start the task and, if using cloud, explicitly authorize the selected provider to receive the task and visible accessible UI text.
5. Watch the target app and live overlay. Approve or reject proposed consequential/unknown actions. Stop immediately with the overlay or return to YourDrive. Read the resulting task report in YourDrive.

## Quick checks

- **Open WhatsApp** requests the launcher directly. No model or Accessibility access is needed. Other installed apps can be opened by exact launcher name after review. YourDrive resolves these names locally. Only the listed packages are eligible for in-app automation.
- **Search YouTube for Gujarati recipes**, **Find Ahmedabad on Google Maps** and **Search Chrome for weather** use a reviewed app-specific search link. The target app receives the query and may use the internet.
- **Read the visible screen in Gmail** returns accessible text. Use Read result aloud in Agent for offline speech. A visible message can be truncated, and the last visible message may be old or written by you.
- **Read the latest message from Asha on WhatsApp** looks for an exact visible contact and a matching conversation title. Replace Asha with the saved name. If search is unavailable, open the correct conversation first and rerun.
- **WhatsApp draft to Asha: Meeting at 3** looks for an empty message field and checks the inserted text. **WhatsApp send to Asha: Meeting at 3** also requires sending enabled and final approval. Review the actual chat, recipient and message before approving. Multiple people can have the same name. Existing drafts are preserved in this routine.
- **Scroll down in Google Keep** scrolls a visible accessible region. Other tasks such as summarization require a capable model. The smallest local models may return invalid actions.
- Built-in commands primarily use English. Speech recognition options include Hindi and Gujarati. A few localized app names and open commands are recognized. Available speech packs depend on the device.

## Current execution
- Observe visible accessible nodes of the chosen package, ask the chosen model for one structured action, validate the node and action, execute it via Android Accessibility, then re-observe.
- Bounded to 10 actions and five minutes; no background or cross-app execution, coordinate tapping, or screen capture streaming. Stops on a stale screen, rejected action, protected content, leaving the selected app, cancellation or permission loss.
- Search fields and recognized navigation may run without review. Unknown taps and draft text require review. Recognized sending requires explicit session send permission plus per-action approval; stops after one send attempt. A UI change is not evidence of successful delivery.
- Password, authentication, payment, deletion and other protected actions are intentionally blocked. Screen trees may be unavailable or incomplete. Agent reports are not guaranteed to be accurate; verify against the source app.
- Supported target choices are WhatsApp, WhatsApp Business, Telegram, Gmail, Chrome, Maps, Calendar, Keep, YouTube and Google Calculator. These are allowlisted targets, not claims of tested compatibility. Actual interaction varies by app version, language, and Android device. Non-accessible content cannot be reliably read or controlled.

## Acceptance tests
Unit tests use a simulated driver: search then select a contact, review a draft and a send, read visible content, refuse unconsented sending, reject a review, refuse stale/cross-package/protected actions and malformed model responses. Android CI builds/lints both flavors. A separate Android emulator test runs the actual accessibility node reader and executor against an in-app fixture using Android instrumentation. This does not exercise service binding, a physical phone, external apps, microphone recognition or live model inference.

Physical device checklist: grant/revoke accessibility, search an installed app, read a non-sensitive visible message, type a test draft, approve a send to a consenting test contact, reject the same request, press Stop mid-task, switch app, test wrong API key and offline local inference. Verify resulting app state independently; do not use real client data or payments during testing.

## Distribution and privacy
Device-agent flavor is for direct installation, not a Google Play-approved general autonomous Accessibility agent. Standard flavor declares no Accessibility service. See Google's [AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491). Neither build is claimed Play Protect-certified. The agent uses visible/explicit sessions and in-memory task state; cloud consent may reveal app content to the chosen provider. Local mode keeps agent planning on-device, but app/network activity and Android speech settings depend on external apps and device configuration.
