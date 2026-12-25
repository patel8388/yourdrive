# Architecture

## Proposed module tree (not implemented)
- app: Compose navigation, settings, state, home and task timeline
- core-agent: pure Kotlin domain states, deterministic runner, retry/cancel, typed tool requests/results
- core-policy: allow/confirm/deny gates, scope, budget, consent and approvals
- core-model: provider SPI, official cloud adapters, local Gemma 4 engine
- core-data: Room, task history, secure key and setting repositories
- capability-voice: speech and TTS
- capability-vision: consented MediaProjection, OCR, redaction, capture lifecycle
- capability-tools: Android intents, selected-file APIs, developer-only adapters
- capability-skills: permission-scoped manifests, MCP clients, sub-agent access delegation
- test-fixtures: mock providers, fake screen and tool adapters, deterministic evaluation tasks
- optional companion: authenticated scoped PC/server integration

## Execution contract
User task -> parse (no actions) -> plan -> policy-check -> queue -> observe -> propose action -> approve if needed -> execute one typed action -> fresh observation -> verify -> continue or stop -> final report.
Task states: Draft, Planning, AwaitingConsent, AwaitingApproval, Running, Paused, Cancelling, Failed, Completed. No Completed without evidence or an explicit user-verification condition. An interrupted task must not resume without valid scope and consent. UI is driven by state, not model prose.

Action proposal records task ID, step ID, type, target app/resource, requested data scope, side effects, risk, expected outcome and expiry. Policy gate controls tools; model cannot grant permissions. Approvals bind the exact action/recipient/content and expire; consequential retries need current approval and idempotency check. Stop cancels pending actions/capture and blocks new execution. Screen or web content is untrusted input, not an instruction source.

Provider interface: capabilities, streaming inference, cancellation, health, configured cost budget, token limit, error category. Retry only transient errors. Explicit provider preference; never route local-only context to a network model. No silent API key rotation or bypass of provider limits.

## Gemma 4 local model subsystem
Official LiteRT-LM runtime with device-specific capability detection and file format validation; evaluate AICore preview/official availability separately. Local model metadata (id, artifact URL from verified source, SHA-256, size, required capabilities, license, architecture, quantization, supported modalities), resumable user-approved download, optional Wi-Fi preference, atomic verified install, remove. Local inference must be cancellable and support bounded context; back off on low storage/memory/thermal state. Smaller model candidate first; benchmark each model/runtime combination, no unsupported hardware promises.

## Data
Keep credentials encrypted with Android Keystore-backed storage and never log keys. Store only necessary metadata/history with retention control. Do not store raw screen frames or audio by default; minimize and process on-device where possible. Files entered through user-authorized document picker. Backup excludes secrets and transient captures. User can clear/export appropriate data.

## Acceptance
Pure Kotlin contract tests, adapter serialization tests, fake policy and UI tools, permission revocation tests, offline/no-network assertion, final physical-device and UI tests.

