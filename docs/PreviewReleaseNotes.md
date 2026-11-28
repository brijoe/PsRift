# PsRift 0.3.0-preview.1

**Historical candidate notes / 历史候选版说明，不是稳定版本。**

Publication is paused at the user's request. This file describes the earlier candidate draft, not the current working build. Current UI/loading test evidence is maintained in [Testing](Testing.md) and [Changelog](../CHANGELOG.md). No Release edit/upload/publish operation should be inferred from local source updates.

## Android

- Kotlin + Jetpack Compose launcher: bilingual home, preferences, controller inspection, pairing management and guarded removal.
- Reworked native streaming overlays: aspect-fit video Surface, compact menu, cancel/back paths, rest confirmation, input neutralization, PS/touchpad controls.
- Live telemetry HUD: actual bitrate, decoder frames released per second, connection-time RTT, interval loss, decode timing, frame gaps and audio-buffer statistic. Toggle in stream menu or Settings.
- Safer lifecycle/credential handling: late callbacks, disposed executors, cancellable OAuth requests, cross-instance encrypted-store serialization, account replacement safeguards.
- Bounded discovery/wake flow with an authenticated unicast fallback when discovery is filtered.

## SteamOS / Linux

A native Qt6/QML + SDL2 launcher preview is included in source. It starts a separately installed Chiaki-ng using a verified CLI contract. It is **not** an in-process streaming implementation. Current build/smoke evidence is ARM64 Ubuntu proot only; no SteamOS/x86-64 binary or hardware validation is claimed. Do not install an ARM64 Linux binary on Steam Deck.

## Verified locally

- Android debug app and instrumentation APK build with the committed Gradle 9.6.1 wrapper.
- RP6 Android13: 46 bilingual Compose semantics checks, 14 isolated storage/OAuth/lifecycle checks.
- Pure Java policy tests: browser12 + wake15 + D-pad17 + session83 + input gate9 + telemetry14 + stream UI/input21 = 171 checks.
- JavaScript core: 28 tests.
- Linux ARM64: native C++/Qt build, launch-policy CTest and offscreen QML interpreter startup.
- Actual passive RP6 video runs: 60s including wake and 180s awake. Details and sanitized raw data: [Performance report](PerformanceReport.md).

## Performance outcome and known limits

The 180s passive scene sample showed around60fps on many observations and about8ms mean decode time, but packet-loss bursts and frame-gap peaks remain. The scene was uncontrolled and almost static (very low actual bitrate); this is **not a stable-playability certification** or proof of high-motion gaming performance. Connection RTT is not end-to-end input latency. Audible audio quality, full physical inputs, thermal endurance and WAN streaming remain unverified.

RP6 temporarily went offline during regression, then recovered. The final native stream overlays passed 36 bilingual presentation checks (no console connection or commands). Physical controls remain manual acceptance; older UI-only test counts do not certify the new Compose launcher.

## Artifact and source information

- APK is explicitly **debug-signed**, not signed with a maintained production release key.
- Public signer certificate SHA256: `2c0f4d718a00304579564574b841ee14c4a54ee5d8e1a2d5436b046955f4f98c`.
- Application ID: `io.github.brijoe.psrift`; ARM64-v8a only; Android8+ minimum, target33. Current Compose/Material dependencies are prerelease.
- The same debug signer as preceding local builds allows an update without intentionally clearing app data. A differently signed future release may require migration/re-pairing; do not uninstall blindly.
- Native backend is the unmodified, hash-verified Momiji1.1.4 release artifact, not a native rebuild on this host. [Provenance](Building.md#native-backend-provenance).
- Root GitHub auto-generated source archives do not expand submodules. Use the dedicated source-with-submodules archive supplied with this preview.
- AGPLv3 plus upstream OpenSSL additional permission; full corresponding sources, nested dependency revisions and notices are included. No Sony official binaries or decompiled source are included.

No GitHub Actions workflow is asserted: local scripts/gates are supplied; repository workflow publication requires separately scoped authorization. Checksums accompany final assets. Keep signing keys, OAuth URLs, PINs and raw logs private.
