# YourDrive voice-first Android session · 0.2.0-alpha

## Reference review (25 December 2026)

- [Joyride](https://github.com/fundotinc/joyride): Android experimental port, MIT README states microphone and screen are sent to OpenAI, ChatGPT Pro with eligible Skydive access is required, and sessions have start/stop, microphone mute, a widget and Quick Settings. Its documented Accessibility implementation is not part of YourDrive's Play-targeted build. We do not use its authentication, cloud protocol, source, icon or UI.
- [StarDive](https://github.com/starixs/StarDive): the original repository found by name targets macOS/Windows and has documented guide/preview/execute modes, voice controls, BYOK and local model options, shared-screen boundaries and test tooling. Starixs additions are licensed PolyForm Noncommercial; the upstream Freefall portion is MIT. No StarDive code or artwork has been imported; YourDrive independently implements general interaction ideas. If a different iPhone repository was intended, its exact URL is needed.

## Default on-device engine

The model is **Gemma 4 E2B instruction-tuned LiteRT-LM**, pinned to the [official LiteRT community artifact](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/95d108359598714b42933b5efff29987823e688b). Download file: gemma-4-E2B-it.litertlm (~2.58 GB). SHA-256: ab7838cdfc8f77e54d8ca45eadceb20452d9f01e4bfade03e5dce27911b27e42. Model distribution reports Apache-2.0; see the model card for terms and limitations.

The APK bundles the local inference engine and default download configuration, not weights. Choose Install local AI once, confirm the download, and wait for checksum verification. HTTPS streaming is capped at 4 GB and temporary files are deleted on normal cancellation/failure. At least 3 GB free storage is required; runtime memory also varies by phone. Imported models remain an advanced option. Local mode is default and never silently sends model prompts to cloud. Reinstalling the model will replace the old verified artifact only after successful verification. Cancelled/interrupted downloads are not resumable.

### Session controls
- Foreground push-to-talk uses Android's on-device recognizer on API 31+ if available; partial transcripts appear in the session. Voice recognition stops when leaving the app. On unsupported phones, explicitly opt in to Android's external voice provider, which may send audio to a server, or type.
- Offline text-to-speech when an installed offline voice matches English/Hindi/Gujarati selection. Language availability depends on installed speech data.
- Native phone app opening, HTTPS links, and timer handoff are available even before model installation. Narrow explicit commands are parsed from user input only; a confirmation displays the specific action; model output cannot dispatch Android actions.
- One-frame MediaProjection screen OCR always requests Android permission and requires a user review before attachment. Not a video stream, hidden screen monitor or autonomous GUI clicker.
- Existing text, file, image OCR, draft, planning and provider settings remain. The model produces guidance, drafts or plans; its review does not prove external actions. Quick Settings opens the app, not an always-on remote session.

### Device acceptance
1. Install APK and open Live. Confirm default Local mode (prior chosen settings preserved on upgrade).
2. Try "Open Settings", confirm, check actual settings launch; cancel another action and ensure no launch. Try timer from voice/type.
3. Install model over Wi-Fi; verify progress and cancellation. Install fully and disable Wi-Fi/data, then ask a text question. Test microphone and offline voice with available speech data.
4. Share one non-sensitive app/screen; inspect OCR preview and attach. Ask for guidance.
5. Test Stop, mode change, screen capture cancellation, missing target apps and low storage. Check data clear and reinstallation.
6. Validate on physical ARM64 devices across Android 11/13/14/15/16, then undertake Play Protect scan, release signing and Play policy review. A CI build does not certify these checks.

Not yet available: continuous duplex live voice, live vision streaming, arbitrary app clicking/typing, persistent floating overlay, third-party payment/message automation, full GUI agent, 32-bit build, or Play Store approval.
