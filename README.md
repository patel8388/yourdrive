# YourDrive AI

<p align="center"><img src="branding/yourdrive-icon.svg" alt="YourDrive AI logo" width="112"/></p>

<p align="center"><strong>Your phone. Your AI. Your control.</strong><br/>An original Android-first, local-first AI agent by Shreeji Tech Ventures.</p>

## YourDrive Live · v0.6.0

[Live Android setup and privacy](live/README.md) · [Live builds](https://github.com/patel8388/yourdrive/actions/workflows/live.yml) · [Full Joyride source](joyride)

For continuous voice and cross-app screen control, use **YourDrive Live** on Android 13+ with an eligible Skydive account. This edition uses the Joyride engine and shares microphone audio and the screen with OpenAI during sessions. The same APK offers **Run a phone task** with downloadable local models, Gemini or other API keys, independent of ChatGPT sign-in. Live voice and the task agent use different Android controls. The standalone Device Agent remains available separately.

## YourDrive Device Agent

**0.5.0-alpha — Device agent experiment.** The separately installed device-agent flavor opens to a task screen, launches a selected app, observes its Android Accessibility UI and performs bounded multi-step navigation, reading and reviewed drafting/sending. The standard flavor retains the voice assistant without Accessibility control. CI and physical-device validation are separate gates.

The original Device Agent implementation remains separate. Live includes Joyride under its [MIT license](joyride/LICENSE) and retains the [nOS artwork notices](joyride/app/src/main/assets/licenses/nos-setup.txt).

Start with **Open WhatsApp** or **Search YouTube for Gujarati recipes**. The Agent tab routes voice and typed commands to the same dispatcher. Built-in tasks require no AI model. Select Models for open-ended tasks. The standard build is labeled separately and lacks in-app controls.

## Project documentation

- [Source comparison of 22 phone agent repositories](docs/PHONE_AGENT_REVIEW.md)

- [Device-agent setup, limitations and acceptance tests](docs/DEVICE_AGENT.md)
- [Lightweight model catalog and API key setup](docs/LOCAL_MODELS_AND_KEYS.md)
- [Voice-first session and default local model](docs/VOICE_LOCAL.md)
- [Master product and implementation plan](docs/MASTER_PLAN.md)
- [22-repository source and license audit](docs/UPSTREAM_AUDIT.md)
- [Architecture and task engine](docs/ARCHITECTURE.md)
- [Safety, privacy and distribution](docs/SAFETY_AND_PRIVACY.md)
- [Milestones and release acceptance gates](docs/ROADMAP.md)
- [Brand guidelines](branding/BRAND.md)
- [Security policy](SECURITY.md)
- [Contribution guidelines](CONTRIBUTING.md)

## Planned deliverables

- Native Kotlin/Jetpack Compose Android app, Android 11+ baseline; feature-specific OS checks.
- Original floating assistant, text and voice conversation, task timeline, provider settings.
- Official or user-authorized model APIs; default on-device Google Gemma 4 via LiteRT-LM / compatible AICore and other approved local models; no required central account for BYOK use.
- App intents and permitted APIs, user-consented screen analysis; separately reviewed developer-only experiments.
- Agent orchestration, skills, MCP integrations, file workspaces and sub-agents.
- A visible execution session, user approvals for consequential actions, global pause/stop and auditable outcomes.

## Distribution strategy

Standard build targets Google Play with applicable policy review. Device-agent build is for direct installation and explicitly user-consented experiments; it is not intended for Google Play distribution under the current autonomous Accessibility policy; it will not bypass Android security or privacy controls. No Google Play approval is claimed. CI debug APKs are available from successful workflow runs.

## License

Proposed license for original YourDrive code: Apache-2.0, pending owner confirmation. No third-party code has been incorporated. Each upstream dependency must be reviewed and pinned with required attribution before integration. See the upstream audit.

## Development status

See [implementation status](docs/IMPLEMENTATION_STATUS.md) for implemented source, limitations and build instructions. Automated checks are run throughout development; owner testing is consolidated at release. See [Android CI](.github/workflows/android.yml).

