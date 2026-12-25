# YourDrive Live · 0.6.0 debug

A separate direct-install Android client based on [Joyride](https://github.com/fundotinc/joyride/tree/a4afc71f01ec98d5f09ac5f3c7927a62e9ee77b6). It installs alongside YourDrive Device Agent without reading that app's keys or files.

## Before starting

- Requires Android 13+ and an ARM phone. The upstream client requires an eligible ChatGPT account with Skydive access. Check account eligibility before granting access. A Gemini key or local model cannot substitute for this backend.
- Live sessions transmit microphone audio and screen content to OpenAI. Android Accessibility can interact across apps, including tapping, swiping and entering text. The original Device Agent's per-send approval and single-app limits do not apply to Live. Use test data first. Keep sensitive apps, messages and notifications off screen.
- Install the APK from the **YourDrive Live** workflow. Open YourDrive Live, complete the introduction, then sign in through the browser. Enable **YourDrive Live Controls** in Android Accessibility only if you want to grant control.
- Tap **Start**, review Android's microphone and screen-sharing prompts, and speak a task. For a first test, ask to open Calculator and calculate 27 plus 15. Check for 42 on screen.
- Use **Stop** in the app, notification or active quick settings tile to end sharing. Muting the microphone alone leaves screen sharing active. Revoke controls in Android settings when no longer needed.
- The menu offers a home widget and Quick Settings tile. Sessions are limited by the upstream timer. This is an independent experimental client with no affiliation with OpenAI, no guaranteed account availability, and no Play certification claim.

## Reproduce the build

The entire original tree is under [joyride](../joyride), including MIT and Apache notices, runtime, Gradle wrapper, native client sources, tests, assets and upstream documentation. The Live workflow verifies its Git tree ID before building. Changes are applied in a generated directory by [prepare.py](prepare.py). See [NOTICE.md](NOTICE.md). No upstream signing key, private service, or user credential is included.

Use JDK 21, Node 24, Gradle 9.6.1, Android SDK 37 and build-tools 37.0.0. From the repository root run

```sh
python3 live/prepare.py
cd live/build/phone
node --test tests/*.test.mjs
gradle --no-daemon testDebugUnitTest lintRelease assembleDebug
```

The Android instrumentation job prepares an x86_64 build for a disposable Android 14 emulator. It exercises the upstream local tests, including WebRTC loopback. This cannot verify live account authorization, remote actions or physical device behavior. The deliverable APK is built separately for ARM.
