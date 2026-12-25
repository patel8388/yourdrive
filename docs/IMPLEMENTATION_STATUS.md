# Implementation status — 0.1.0-alpha

This is an original Android alpha implementation, not a completed production release. No third-party upstream application source was copied. The referenced LiteRT-LM dependency is pinned; model weights are not bundled.

Implemented source:
- Native Compose interface with original icon, five tabs, prompt, task status, results, and skills templates.
- Cloud BYOK providers: Gemini, OpenAI, Anthropic, OpenRouter, Groq, DeepSeek, custom HTTPS (API compatibility and account availability require live tests).
- Android Keystore AES/GCM, no backup, settings, per-task cloud consent and local-only/hybrid router.
- Gemma 4 compatible LiteRT-LM local inference adapter, SHA-256 model import, ARM64 CPU support, memory/storage check, cancel and model removal. Actual model/device performance remains unverified.
- Task runner with planner, executor, reviewer (model review of text only), bounded calls and cancellation.
- User-selected text and image OCR, one-frame Android MediaProjection OCR, preview before attachment, offline TTS using installed voice, system speech recognition via explicit confirmation.
- Private text drafts and user-controlled share, HTTPS browser handoff, clock-timer handoff, quick settings tile.
- Experimental stateless MCP 2026-07-28 discovery / manually approved tools advertised read-only; no autonomous MCP or arbitrary tool execution.
- Policy and task budget JVM unit tests, CI debug build and lint workflow.

Not implemented / not verified:
- General autonomous phone Accessibility control (excluded from Google Play-targeted app); persistent overlay; verified disability app; arbitrary shell execution.
- True parallel sub-agent runtime, full skills marketplace, direct cross-device execution, background recurring agent tasks, OCR beyond ML Kit supported Latin script, PDF OCR, audio/video model inference, AICore/NPU/GPU integration, Room-backed task memory, automated multi-cloud provider fallback.
- Model import requires user-supplied trusted checksum and compatible weights. No downloaded executable code, model bundling or confirmed hardware acceleration.
- End-to-end physical-device testing, live provider tests, malware/Play Protect scan, release signing, publishing approval. No promise of broad Skydive parity or Store approval.

Build with JDK 17, Gradle 8.13, Android SDK 36: `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. CI uses a hosted Android environment. ARM64 APK only for this alpha. 
