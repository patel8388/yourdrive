# Upstream candidate audit — 2026-12-25

All 22 named public repositories were located through the GitHub repository metadata API. Reported SPDX identifiers, repository descriptions, archive status and default branch were inspected. **This is a metadata inventory, not a source-level license/security/quality audit.** No source code has been incorporated. Stars and recent activity do not prove quality.

| Candidate | Reported license | Proposed feature investigation |
|---|---|---|
| [fundotinc/joyride](https://github.com/fundotinc/joyride) | MIT | foreground voice session (no proprietary session reuse) |
| [LarryWg/freedive](https://github.com/LarryWg/freedive) | MIT | floating companion and visible session stop |
| [AlexanderDetkov/droid](https://github.com/AlexanderDetkov/droid) | GPL-3.0 | multi-step UX; independent implementation |
| [StarLight1212/open-skydive-mobile](https://github.com/StarLight1212/open-skydive-mobile) | MIT | hands-free voice and readback |
| [joungminsung/OpenPhoneUse](https://github.com/joungminsung/OpenPhoneUse) | MIT | scoped mobile interactions and provider abstraction |
| [ManojDevarajulu/PocketAgent](https://github.com/ManojDevarajulu/PocketAgent) | AGPL-3.0 | floating voice bubble and BYOK concepts; independent implementation |
| [Exorust/opencyclone](https://github.com/Exorust/opencyclone) | Apache-2.0 | confirmation UX and sensitive-action policy |
| [imoonkey/closepaw](https://github.com/imoonkey/closepaw) | Apache-2.0 | execution and recovery ideas |
| [airp2018/Open-AutoGLM-SIGI](https://github.com/airp2018/Open-AutoGLM-SIGI) | MIT | embedded phone-agent runtime research |
| [Core-Mate/OpenGUI](https://github.com/Core-Mate/OpenGUI) | NOASSERTION | GUI agent evaluation and vision research; no reuse until license resolved |
| [1zhangyy1/momoding](https://github.com/1zhangyy1/momoding) | GPL-3.0 | user-created widgets and mini apps; independent implementation |
| [Mangi-11/Eta](https://github.com/Mangi-11/Eta) | GPL-3.0 | OS integration ideas only; no sandbox bypass or root dependency |
| [RyanHidayat96/AI-ssistant](https://github.com/RyanHidayat96/AI-ssistant) | GPL-3.0 | local model concepts; independent implementation |
| [MadeAgents/TopoClaw](https://github.com/MadeAgents/TopoClaw) | Apache-2.0 | optional authenticated cross-device connector |
| [WSK-build/DSHBox](https://github.com/WSK-build/DSHBox) | GPL-3.0 | mobile workspace ideas; independent implementation |
| [muzhou07/DroidAgent](https://github.com/muzhou07/DroidAgent) | MIT | sandboxed workspaces and tool calls |
| [NoHarry/kmp-agent-runtime](https://github.com/NoHarry/kmp-agent-runtime) | MIT | agent loop, skills and sub-agent harness |
| [raine-x/codeforge-mobile](https://github.com/raine-x/codeforge-mobile) | NOASSERTION | coding workspace; no reuse until license resolved |
| [jbaehova/pua-android](https://github.com/jbaehova/pua-android) | Apache-2.0 | developer/test automation only; no hidden display |
| [hsd221/android-phone-bridge](https://github.com/hsd221/android-phone-bridge) | Apache-2.0 | per-app permission-scoped MCP bridge |
| [zai-org/Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) | Apache-2.0 | optional visual reasoning model with separate weights review |
| [stepfun-ai/gelab-zero](https://github.com/stepfun-ai/gelab-zero) | MIT | GUI agent reasoning/evaluation, separate weights review |

## Reuse policy

- MIT and Apache-2.0 (14): prioritized for further review, not pre-approved imports. Inspect license texts, NOTICE, every dependency, files/assets and model weights; pin an exact commit and review source provenance, vulnerabilities, tests, build and performance.
- GPL-3.0 (5), AGPL-3.0 (1): investigate abstract features; independent implementation unless the owner makes a deliberate compatibility and distribution decision. Do not copy code into a differently licensed project.
- NOASSERTION (2): no code copying or distribution until actual licensing is resolved.
- Do not integrate any unofficial ChatGPT session/token mechanisms, proprietary app UI/assets, root/LSPosed sandbox bypass, hidden screen actions, or arbitrary remote execution. Use approved APIs and narrowly scoped controls instead.

Proposed license for original source: Apache-2.0 pending owner approval. Document upstream changes, attribution and licenses in THIRD_PARTY_NOTICES before merging any third-party code.

For each future integration: record source URL, immutable commit, exact files, license and copyright, transitive dependency inventory, security review, test results, integration decision, alternative and maintenance owner. Check actual tests rather than assuming every candidate has them.

