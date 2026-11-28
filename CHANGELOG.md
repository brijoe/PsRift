# Changelog

This file separates development changes from verified outcomes. A version heading is not evidence that a GitHub Release or signed artifact has been published. See [release procedure](docs/ReleaseProcess.md) and [current test evidence](docs/Testing.md).

## Unreleased — 0.3.0-preview.1

### In development

- Android Kotlin/Compose launcher for handheld-first home, preferences, controls inspection and Chinese/English navigation.
- Native real-session Surface presentation with local menus, explicit rest confirmation, aspect-fit handling and input-overlay isolation.
- Native-statistics telemetry HUD and stale-aware sampling model; RTT is labelled as connection RTT, not end-to-end input latency.
- Session/cancellation/storage audit, including late callbacks, disposed executors, network cancellation and encrypted-record consistency.
- Qt 6 / QML SteamOS/Linux frontend with SDL2 navigation and validated Chiaki-ng CLI handoff. This is an external-backend launcher, not a new native protocol/decoder implementation.
- Architecture, build, test and release-process documentation; source-bundle, signing, checksum and credential-scan gates for a future prerelease.

### Evidence and limits

- In the preceding Android development sequence, the user confirmed actual PS5 picture and LAN rest-mode wake on Retroid Pocket 6 / Android 13.
- Audio and the complete physical-controller behavior have not been user-accepted. Prior focused tests and injected key events are not a substitute.
- Android candidate built/installed on RP6; 46 bilingual Compose semantics and 14 isolated safety checks passed. Passive live video samples (60s / 180s) are documented in [Performance report](docs/PerformanceReport.md); loss and frame-gap spikes remain. No stable-playability, physical-key or audible-quality certification is made.
- RP6 went offline during the final overlay-test install, so newer strengthened navigation/overlay checks remain pending rather than falsely passed.
- No SteamOS/x86-64 handheld or Gaming Mode result is established. Host compilation or headless startup, if completed, must identify its architecture and remain separately labelled.
- Compose UI/Foundation `1.13.0-beta01` and Material 3 `1.5.0-beta01` are pre-release dependencies. This preview is not a stable/store-certified product.
- Native ARM64 backend remains the pinned, hash-verified Momiji v1.1.4 release artifact; it was not native-source-built on the ARM64 proot host. Corresponding source and notices must accompany distribution.
- No GitHub Actions deployment, release-key signing or published GitHub Release is asserted by this changelog.

## 0.2.3-lan-wake — development milestone

- Added readiness discovery for an already-paired host, bounded LAN wake requests and waiting for a READY acknowledgement before streaming.
- Added wake-credential parsing and cancellation/timeout policy tests.
- Preserved the difference between “wake request sent”, “console ready” and “video rendered”. Fully powered-off consoles and WAN/PSN wake remain unsupported/unverified.
- User subsequently confirmed LAN rest-mode wake. See [wake milestone notes](docs/待机唤醒.md) for the original implementation record; its initial pending-test wording is historical.

## 0.2.2-input-fix — development milestone

- Added `HAT_X/HAT_Y` D-pad mapping, diagonal input and release-to-neutral behavior.
- Kept HAT and key sources independent until the final input snapshot.
- Routed joystick motion at the Activity dispatch layer rather than allowing focused UI controls to consume gameplay input.
- Added focused policy tests; complete physical-key acceptance remains pending. See [D-pad milestone notes](docs/十字键修复.md).

## 0.2.1-login-dev — development milestone

- Added browser-selectable Custom Tabs sign-in with a toolbar/menu **Finish sign-in** action and explicit PendingIntent return.
- Added strict Sony callback/state validation, expiration and callback revocation.
- Moved manual success-URL entry to an explicit fallback and warned before using a browser without the required capability.
- Added synthetic device-return and browser-policy tests; these did not prove real Sony token exchange. See [browser compatibility](docs/浏览器登录兼容性.md).

## 0.2.0-lan-dev — development milestone

- Integrated fixed-version Chiaki/Momiji ARM64 JNI bindings and a verified upstream native backend.
- Added Sony browser Account ID setup, encrypted console credential storage, LAN pairing and native audio/video/input interfaces.
- Added local PS5 discovery and separated real-session paths from the older offline UI demonstration.
- Verified JNI loading and synthetic OAuth parser behavior. Real PS5 picture was later user-confirmed; audio, full physical control and performance remain independent acceptance items.
- Preserved [AGPLv3 / upstream additional permission](COPYING), notices and native provenance. See [LAN integration history](docs/真实串流接入.md).

## 0.1.x — historical interface studies

- Bilingual standalone HTML interaction prototype and native Android Views/Canvas UI studies.
- Glass-inspired styling and original PsRift adaptive/monochrome icon assets.
- Offline simulated connection, local menus, preferences and controller-detection screens.
- Earlier injected UI checks and screenshots apply to those study builds, not automatically to the current Compose preview. Historical material is retained rather than presented as current release imagery.
