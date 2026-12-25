# Delivery roadmap and verification

Owner requested complete development and one final consolidated owner test, not manual acceptance per phase. Automated checks run continuously.

| Phase | Deliverable | Automated/internal gate |
|---|---|---|
| 00 | Plan, upstream inventory, original logo, security policy | Documentation and metadata |
| 01 | Native Android foundation | Gradle build, lint and Compose smoke |
| 02 | Chat, secure BYOK | Provider mock tests, key redaction |
| 03 | Provider router | Fallback, quota errors, cost/time limits |
| 04 | Voice, overlay, notification | Permission revoke and stop |
| 05 | Screen AI, OCR | Capture consent, revoke, rotation; protected content respected |
| 06 | Phone APIs/tools | Scoped actions, blocked actions, verification |
| 07 | Agent loop | Cancel/retry, bounded plan, approval/injection tests |
| 08 | Multi-agent | Limits, delegated scope, reconciliation |
| 09 | MCP and skills | Manifest validation, per-tool access |
| 10 | Workspaces | User-picked URI, sandbox/path safety |
| 11 | Gemma 4 offline | Model checksum, airplane-mode inference, RAM/storage/thermal and fallback tests |
| 12 | Memory, scheduling | Retention, export/delete, approved reminders |
| 13 | Companion | Authenticated pairing, revoked scopes |
| 14 | Security and reliability | Fuzz, regression, SBOM, dependency review, physical devices |
| 15 | Final release | APK/AAB, signed hashes, complete reports, Play Protect scan and policy review |

## Consolidated final report template
- Exact commit, build environment, machine toolchain, dependency versions, artifact hashes.
- Unit, integration, instrumentation, policy and regression suite pass/fail/skipped with counts, logs and reproduction steps.
- Real-device matrix: Android 11/13/14/15 baseline, 4/6/8/16 GB RAM; test install, permission flows, voice, offline/cloud/hybrid, stop, interruptions, memory, storage, model performance, power/thermal. Feature-specific API support documented.
- Benchmarks: latency, memory peak, battery load, task success with labeled test tasks, consent gate results. Targets defined before tests, not claims.
- APK signed with owner-controlled signing process, AAB for Play, verified checksums; install/scan with Play Protect enabled; report actual result, not guarantee.
- List every completed, limited, unsupported, untested or deferred feature. Release only if critical security and regression gates pass. Owner review final report and real-world test.

