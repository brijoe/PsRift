# Changelog

This file separates development changes from verified outcomes. A version heading is not evidence that a GitHub Release or signed artifact has been published. See [release procedure](docs/ReleaseProcess.md) and [current test evidence](docs/Testing.md).

## Unreleased — 0.3.0-preview.1

### Current official Momiji v1.1.5 alignment (user requested)

- Switched the packaged ARM64 JNI to the unmodified official Momiji1.1.5 artifact, SHA256 `932bf0dca10e0d9f5443b0f622c3e7aa7f8a7ec45fc9cf283712a6ae1bc9bcdc`; source pin `126bb0da0851a6260237cc8fc0b39ebb40a66a62` / tag `v1.1.5`. [BackendManifest](android/native/BackendManifest.json) is authoritative.
- Verified official APK size14259298bytes, SHA256 `8005d60b01775e6cbdf2cd5963e70c0370d1653fd8dacfab7974792c99bc5ca8`, and signer certificate SHA256 `d0e5ef0d6627e1177b7acb9ff1c1288695770bf2febd607115479b7bb7c9c5b8`. This is an upstream artifact, not a local patched rebuild.
- Upstream audio-decoder changes fix exit freezing/non-response, including cleanup after input-buffer failure and bounded shutdown; JNI source interface is unchanged. They do not certify lower playback latency or cured audio/video stutter.
- v1.1.5 app/test build and RP6 update succeeded; actual installed `base.apk` JNI hash matched the official artifact, and14NativeBackendChecks passed (JNI profile/load, absent experimental export and OAuth parser). No data clearing, automatic reconnect or console rest occurred. Playback improvement is still unverified. Existing Release remains unpublished.

### Historical v1.1.4 rollback (user requested)

- Restored the byte-identical official Momiji1.1.4 ARM64 JNI (`19b4d421…`) and reinstalled RP6 without uninstalling or clearing pairing data. Verified the native hash inside the actual installed APK;14JNI/backend checks passed. Native rebuild fixes/diagnostics and the buffer experiment are not active. No new stream or playability claim was made.
- UI changes are preserved. No more native substitution, automatic streaming or version publication is implied by historical experiments below.

### First-batch settings (user requested)

- Added presets plus custom360p/540p/720p/1080p,30/60fps, resolution-based recommended bitrate or2–100Mbps step/quick selection. Manual changes select Custom, legacy preset requests remain unchanged.
- Explicit SDR H264/H265 selection retained. Session requests are resolved once; display-only FIT/FILL/STRETCH and SIMPLE/DETAIL stats can change from the stream menu without reconnecting. At that milestone, the original v1.1.4 reference JNI remained byte-identical; current v1.1.5 alignment is described above.
- RP6 installed;130bilingual Compose and70overlay checks passed without a console session.42settings and20display-bound policy checks passed;30fps heuristic no longer uses60fps thresholds. [Settings details](docs/StreamSettings.md). Stutter is not certified fixed.

### Historical development and investigations

- Passive capture is now explicitly `CAPTURED_NOT_CERTIFIED` with `playabilityCertified:false`. Report analysis separates missing evidence from zero fps, exposes long sampled stalls and counts intentional plus actual PCM silence.16deterministic report tests pass; no new playback-quality PASS is implied.

- Added the upstream session-scoped Wi-Fi low-latency lease that was missing from PsRift.12host ownership tests and8Android framework lease checks pass. The APK was updated in the background without switching Momiji's pairing page. The actual streaming/latency effect remains unverified and is not claimed as a fix.
- Installed official Momiji1.1.4 side-by-side on RP6 for a [reference comparison](docs/ReferenceComparison.md). Pairing remains user-owned; no performance outcome from the reference app is yet established.

- Audio/video stutter remains an active user-reported defect, not certified as fixed. The seamless-only60fps Surface hint matches upstream; subsequent rebuilt-JNI installation and passive playback are recorded separately from the earlier skipped install.
- Rebuilt and installed the pinned native backend from source on ARM64 Ubuntu with Clang18.1.3/LLD18, verified official NDK r26b sysroot/compiler-rt/static libc++, Android API26/ARM64. Applied the audio timeout-unlock fix and additive native diagnostics. Historical withdrawn stripped JNI SHA256: `70a308ef1e9096f310a05a7341e74637d492b4d908d7d25268532e5971b300f8`. The earlier unmodified APK-extracted `19b4d421…` JNI remains backed-up provenance/fallback history. See [Native rebuild](docs/NativeRebuild.md).
- A separate fresh source-tree build applied the patches and fully linked after an interrupted scripted invocation was resumed manually; no unattended one-shot script or bit-identical-build claim is made. The verification artifact did not replace the current JNI.
- The first90-second RP6 passive run produced video at about3s and returned real schema1/16-long diagnostic samples. It still recorded481 audio underflows/81792 missing sample frames, with0 audio/video input-buffer failures. **The lock fix did not resolve stutter; neither root cause nor audible quality is confirmed.**

- Android Kotlin/Compose frameless console-stage home; controller inspection is nested in Settings. Vector D-pad/button-keycap hints respond to input mode and page actions.
- Explicit keyboard/gamepad input-mode focus, stale action cleanup across page/visibility changes. Home passive discovery stops immediately on pause; resumed home rechecks metadata and re-acquires focus. Observed console state expires after30 seconds.
- RP6 Compose regression now covers86 bilingual checks, including pause/resume owner cleanup. Passive home discovery is explicitly distinguished from stream/wake requests in test output.
- Dialog-local A/B handlers and explicit default-cancel focus, tested with actual window-dispatched injected keys. Touchscreen-to-gamepad return paths and focused-action hints are now covered.
- Frameless staged loading screen with cancel, actual-frame readiness, bounded first-frame deadline and non-destructive stalled-frame notice. No timer pretends that video has appeared.
- Discovery now keeps UNKNOWN separate from READY in the home and pairing lists. Login-PIN submission rearms the native connection watchdog; pre-frame B cancellation is covered without establishing a console connection.
- Native real-session Surface presentation with local menus, explicit rest confirmation, aspect-fit handling and input-overlay isolation.
- Native-statistics telemetry HUD and stale-aware sampling model; RTT is labelled as connection RTT, not end-to-end input latency.
- Session/cancellation/storage audit, including late callbacks, disposed executors, network cancellation and encrypted-record consistency.
- Qt 6 / QML SteamOS/Linux frontend with SDL2 navigation and validated Chiaki-ng CLI handoff. This is an external-backend launcher, not a new native protocol/decoder implementation.
- Architecture, build, test and release-process documentation; source-bundle, signing, checksum and credential-scan gates for a future prerelease.

### Evidence and limits

- In the preceding Android development sequence, the user confirmed actual PS5 picture and LAN rest-mode wake on Retroid Pocket 6 / Android 13.
- Audio and the complete physical-controller behavior have not been user-accepted. Prior focused tests and injected key events are not a substitute.
- Android candidate built/installed on RP6; 76 bilingual Compose semantics, 44 loading/overlay presentation and 14 isolated safety checks passed. Passive live video samples (60s / 180s) are documented in [Performance report](docs/PerformanceReport.md); loss and frame-gap spikes remain. No stable-playability, physical-key or audible-quality certification is made.
- After reconnecting RP6, the revised console-stage home passed 76 bilingual Compose checks (including D-pad/A focus paths), and frameless loading/stream overlays passed 44 bilingual presentation checks. VideoReadiness18 and StreamProfile15 pure-Java checks passed. These injected/synthetic checks do not certify full physical input.
- Requested profiles now share a single configuration source: 720p/10 Mbps, 1080p/15 Mbps, 1080p/25 Mbps, all targeting60fps. UI explicitly distinguishes requested bitrate from measured throughput.
- Version publication is paused at the user's request; source updates and device tests continue, with the existing Release draft kept unpublished.
- No SteamOS/x86-64 handheld or Gaming Mode result is established. Host compilation or headless startup, if completed, must identify its architecture and remain separately labelled.
- Compose UI/Foundation `1.13.0-beta01` and Material 3 `1.5.0-beta01` are pre-release dependencies. This preview is not a stable/store-certified product.
- The historical source-rebuilt v1.1.4 JNI used local patches and verified NDK target inputs, then was withdrawn. Current v1.1.5 uses an unmodified official artifact with no local native patches. Corresponding source, fixed submodule revisions and notices must accompany any future distribution. Historical rebuilt-native diagnostics expose actual audio shortfalls; they do not certify current audible quality or playability.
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
