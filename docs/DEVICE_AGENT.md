# YourDrive device agent — 0.4.0 alpha

## Setup
Download the device-agent debug APK from the successful Android CI workflow (not the standard APK). Both flavors use the same application ID and are mutually exclusive. Android may require a matching signing certificate for an update; uninstalling deletes local settings, keys and downloaded models.

1. Open YourDrive and select a supported installed app in Agent.
2. Configure a local model or configure and test a cloud API key under Settings. A local engine never silently falls back to cloud. Local model downloads are separate and small models may not reliably plan complex tasks.
3. Read the disclosure, open Android Accessibility settings and manually enable YourDrive Device Agent. Android may impose additional accessibility restrictions on directly installed apps; do not disable Play Protect or bypass OS protections.
4. Enter or speak a task. Enable drafting if you want text entered; enable sending only if you intend to approve a send action. Start the task and, if using cloud, explicitly authorize the selected provider to receive the task and visible accessible UI text.
5. Watch the target app and live overlay. Approve or reject proposed consequential/unknown actions. Stop immediately with the overlay or return to YourDrive. Read the resulting task report in YourDrive.

## Current execution
- Observe visible accessible nodes of the chosen package, ask the chosen model for one structured action, validate the node and action, execute it via Android Accessibility, then re-observe.
- Bounded to 10 actions and five minutes; no background or cross-app execution, coordinate tapping, or screen capture streaming. Stops on a stale screen, rejected action, protected content, leaving the selected app, cancellation or permission loss.
- Search fields and recognized navigation may run without review. Unknown taps and draft text require review. Recognized sending requires explicit session send permission plus per-action approval; stops after one send attempt. A UI change is not evidence of successful delivery.
- Password, authentication, payment, deletion and other protected actions are intentionally blocked. Screen trees may be unavailable or incomplete. Agent reports are not guaranteed to be accurate; verify against the source app.
- Supported target choices are WhatsApp, WhatsApp Business, Telegram, Gmail, Chrome, Maps, Calendar, Keep, YouTube and Google Calculator. These are allowlisted targets, not claims of tested compatibility. Actual interaction varies by app version, language, and Android device. Non-accessible content cannot be reliably read or controlled.

## Acceptance tests
Automated tests use a simulated driver: search then select a contact, review a draft and a send, read visible content, refuse unconsented sending, reject a review, refuse stale/cross-package/protected actions and malformed model responses. Android CI builds/lints both flavors. These are not physical-device or live-model tests.

Physical device checklist: grant/revoke accessibility, search an installed app, read a non-sensitive visible message, type a test draft, approve a send to a consenting test contact, reject the same request, press Stop mid-task, switch app, test wrong API key and offline local inference. Verify resulting app state independently; do not use real client data or payments during testing.

## Distribution and privacy
Device-agent flavor is for direct installation, not a Google Play-approved general autonomous Accessibility agent. Standard flavor declares no Accessibility service. See Google's [AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491). Neither build is claimed Play Protect-certified. The agent uses visible/explicit sessions and in-memory task state; cloud consent may reveal app content to the chosen provider. Local mode keeps agent planning on-device, but app/network activity and Android speech settings depend on external apps and device configuration.
