# YourDrive AI — Master plan

Owner: Shreeji Tech Ventures. Product name: YourDrive AI. Tagline: Your phone. Your AI. Your control.

## Product intent
An Android-first, local-first, original agent that interprets speech or text, plans a bounded task, observes user-authorized context, runs permitted tools, verifies outcomes and reports results. Prefer direct app APIs and intents, not screen automation where a safer integration exists. Native Android first, optional secure desktop/server companion later.

## Scope
1. Original Jetpack Compose home, chat, model settings, task sessions, skills, history, workspace and privacy settings.
2. Voice input, TTS, multilingual interface (English/Hindi/Gujarati first), persistent visible session notification, movable optional assistant overlay, pause/stop.
3. Consented screen context and OCR; protected screen content never captured. Minimize/redact before model processing; app/window sharing preferred.
4. Provider adapters for official Gemini/OpenAI/Claude/Groq/DeepSeek/OpenRouter APIs, Ollama, user-configured compatible endpoints. BYOK secure storage. User-controlled provider selection, fallback and per-task budget; no quota evasion or unlimited-free promise.
5. **Gemma 4 local-phone option**: LiteRT-LM on supported CPU/GPU, AICore only where compatible and officially available; model manifest, verified artifact checksum, user-selected download, storage/memory check, context limits, cancel/delete, thermal guard. Candidate lower-footprint E2B first, evaluate E4B on higher-capability phones; no claim that all phones or modalities work. Strict offline mode never silently sends data to cloud. Hybrid mode requires disclosure and consent for cloud processing.
6. Plan/act/observe/verify engine with constrained tool schema, step budget, timeouts, retry, stop, idempotency and evidence. Explicit confirmations for external/consequential actions.
7. Scoped skills and MCP manifest, explicit per-tool permission and sandbox. Sub-agents for planning/research/verification with no authority beyond parent task.
8. Storage Access Framework for selected documents; draft creation, optional developer workspace; safe non-executable skill manifests. Any advanced execution must be isolated and not distributed through prohibited channels.
9. Local history, searchable preferences, data export/delete, opt-in scheduling and notifications. No uncontrolled background screen capture.
10. Optional authenticated companion, least privileges, no inbound unauthenticated phone access. Encrypted transport and explicit pairing.

## Build and distribution
Kotlin, Jetpack Compose, coroutines, Room, Android Keystore-backed credential storage, OkHttp, MediaProjection with system consent, Storage Access Framework. Min SDK 30 proposed; API-specific features capability-gated. Current compile/target SDK and dependency versions chosen from official documentation at implementation. Optional server: FastAPI, Render and Neon, not a requirement for local-only use.
Standard variant: approved APIs, intents, user-led screen assistance, narrow rule-based workflows, no prohibited Accessibility automation or hidden dynamic enablement.
Developer variant: explicit opt-in tests in approved sessions and legitimately installed distribution, with platform protections, visible controls and scoped permissions. Not a way to bypass Play policy or Play Protect. Policy review each release.

## Testing contract
Automated unit/integration/regression tests throughout development. Owner receives one consolidated final test phase instead of approvals at every milestone. Benchmark representative Android 11/13/14/15 phones including 4/6/8/16 GB RAM devices, both text and optional screen/audio capabilities. Final signed APK / AAB and reproducible build instructions, known constraints, test logs, SBOM, privacy disclosure, source attribution and signed artifact checksums. Google Play Protect enabled during install and scan. Google Play distribution only if applicable policy declarations/review pass; do not claim certification before evidence. Full feature parity to any proprietary service is not promised.

See ARCHITECTURE, ROADMAP, SAFETY_AND_PRIVACY and UPSTREAM_AUDIT.

