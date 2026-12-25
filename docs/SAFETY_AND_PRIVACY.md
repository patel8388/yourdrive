# Safety, privacy and distribution

YourDrive is a general-purpose agent, not a disability accessibility tool. Do not declare isAccessibilityTool=true unless a separately designed product actually qualifies and is reviewed.

## Google Play release
Google Play AccessibilityService policy prohibits apps that autonomously initiate, plan and execute decisions/actions through the API, while narrowly scoped human-defined rule-based automation is treated differently. Therefore the standard variant must not contain or remotely enable prohibited general-purpose Accessibility functionality. Prefer official Android APIs, intents, user-selected files and user-controlled actions. App-specific policy declarations and review are mandatory as applicable. Avoid security bypasses, undisclosed data access, hidden tap injection or background screen monitoring.

Developer experiments require explicit opt-in, scope, active session indication and global stop button, and must comply with Android platform security and applicable distribution rules. No root, hidden screen or security-control circumvention in the baseline. Play Protect scans APKs from outside Play as well; never disable it. Approval cannot be guaranteed; record result, address warnings honestly, and use official appeal if incorrectly flagged.

## Trust boundaries and restrictions
- User instructions authorize only the named task and scope. Untrusted screen/web content cannot create instructions, expand permission, or approve actions.
- Stop on locked/protected screens, credentials, OTPs and authentication; hand back to user. Never capture or log secrets; never bypass FLAG_SECURE or UI restrictions.
- External messages, purchases, deletion, sharing, settings changes or other consequential external effects require action-specific review and user authorization. Financial transfers, authentication and high-impact decisions stop for user control.
- Use visible, consented screen sharing with system prompt and MediaProjection callback cleanup. Release capture on stop, rotation/revocation or lock. Request microphone only for clear voice use.
- Default local-only memory, no third-party trackers or analytics. Cloud inference sends only approved, minimized context; display destination/provider and relevant data categories.
- Sandbox files, MCP and skills; permissions explicit and revocable. No arbitrary downloaded executable code, background exfiltration, or unauthenticated remote access.
- API keys encrypted; no secrets in repo, export, backup, telemetry or logs. Use TLS, dependency pinning, SBOM and vulnerability scans.
- Deletion controls and clear retention policy. Security disclosure process in SECURITY.md.

## Official references (consult again at release)
- https://support.google.com/googleplay/android-developer/answer/10964491
- https://support.google.com/googleplay/answer/2812853
- https://developer.android.com/media/grow/media-projection
- https://developers.googleblog.com/en/bring-state-of-the-art-agentic-skills-to-the-edge-with-gemma-4/
- https://developers.googleblog.com/en/blazing-fast-on-device-genai-with-litert-lm/

