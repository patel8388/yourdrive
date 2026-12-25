# Implementation status — 0.4.0-alpha

This is an original Android alpha implementation, not a completed production release. No third-party upstream application source was copied. The referenced LiteRT-LM dependency is pinned; model weights are not bundled.

Implemented source:
- Device-agent flavor: single selected app, live Accessibility tree, structured observe-plan-act-check loop, visible overlay with stop and approval, bounded steps, package confinement and protected-screen checks. Standard flavor excludes the service. Simulated driver tests cover navigation, reading, reviewed drafting/sending and stop conditions; actual app compatibility is not yet established.
- Native Compose voice-first Live interface, foreground microphone, transcript, optional typed composer, task status, results, five tabs, and original branding.
- Cloud BYOK providers: Gemini, OpenAI, Anthropic, OpenRouter, Groq, DeepSeek, Mistral, Cerebras, custom HTTPS (API compatibility and account availability require live tests).
- Android Keystore AES/GCM, no backup, settings, per-task cloud consent and local-only/hybrid router.
- Gemma 4 compatible LiteRT-LM local inference adapter, pinned one-tap SHA-256 verified SmolLM2 135M, Qwen2 0.5B or Gemma 4 E2B download and advanced model import, ARM64 CPU support, memory/storage check, cancel and model removal. Actual model/device performance remains unverified.
- Task runner with planner, executor, reviewer (model review of text only), bounded calls and cancellation.
- User-selected text and image OCR, one-frame Android MediaProjection OCR, preview before attachment, offline TTS using installed voice, on-device Android speech recognition when available, external speech only with explicit consent.
- Private text drafts and user-controlled share, reviewed native app, HTTPS browser and clock-timer handoff from explicit user commands, quick settings tile.
- Experimental stateless MCP 2026-07-28 discovery / manually approved tools advertised read-only; no autonomous MCP or arbitrary tool execution.
- Policy and task budget JVM unit tests, CI debug build and lint workflow.

Not implemented / not verified:
- Unrestricted or cross-app autonomous control, persistent background overlay, verified disability app, arbitrary shell execution.
- True parallel sub-agent runtime, continuous duplex voice or live vision streaming, full skills marketplace, direct cross-device execution, background recurring agent tasks, OCR beyond ML Kit supported Latin script, PDF OCR, audio/video model inference, AICore/NPU/GPU integration, Room-backed task memory, automated multi-cloud provider fallback.
- Default model configuration is bundled; weights are a separate one-time download. Advanced import requires trusted checksum and compatible weights. No downloaded executable code, model bundling or confirmed hardware acceleration.
- End-to-end physical-device testing, live provider tests, malware/Play Protect scan, release signing, publishing approval. No promise of broad Skydive parity or Store approval.

Build with JDK 17, Gradle 8.13, Android SDK 36: `gradle :app:testStandardDebugUnitTest :app:testDeviceAgentDebugUnitTest :app:assembleStandardDebug :app:assembleDeviceAgentDebug :app:lintStandardDebug :app:lintDeviceAgentDebug`. CI uses a hosted Android environment. ARM64 APK only for this alpha. 

See [model and key update](LOCAL_MODELS_AND_KEYS.md) for current profile sizes, encrypted key slots and connection test.
