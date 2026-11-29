# Testing, evidence & performance

A runnable binary, an accepted handshake, a rendered frame, audible sound and working physical controls are **separate results**. Test outcomes must identify the exact commit/version, platform, device and conditions. This page is the current evidence summary; older [implementation notes](实现状态.md) and [integration notes](真实串流接入.md) retain milestone history and can contain outdated “pending” descriptions.

## Current v1.1.5 alignment — installed and JNI checked

At the user's explicit request, the packaged Android backend is the unmodified official Momiji v1.1.5 ARM64 JNI (`932bf0dca10e0d9f5443b0f622c3e7aa7f8a7ec45fc9cf283712a6ae1bc9bcdc`), with source tag `v1.1.5` / commit `126bb0da0851a6260237cc8fc0b39ebb40a66a62`. Official APK size14259298bytes, SHA256 `8005d60b01775e6cbdf2cd5963e70c0370d1653fd8dacfab7974792c99bc5ca8` and signer certificate SHA256 `d0e5ef0d6627e1177b7acb9ff1c1288695770bf2febd607115479b7bb7c9c5b8` were verified. The [backend manifest](../android/native/BackendManifest.json) is authoritative for current identity. No local native patches or experimental diagnostic exports are active.

The upstream change addresses freezing/non-response when leaving a stream: audio input-buffer failure now reaches mutex cleanup, and decoder shutdown uses bounded input/output waits, shutdown signalling and codec stop. JNI interface source is unchanged. **Android app/test builds succeeded; RP6 update succeeded after explicit user approval to end the active client session. The installed base.apk was pulled and its JNI SHA256 verified against the official artifact.14backend checks passed** (native load/preset, absent experimental export, OAuth parser). Pairing/preferences were not cleared; no automatic reconnect or console rest was requested. Binary comparison also showed the same31JNI export names in1.1.4 and1.1.5. Earlier counts below do not automatically transfer to this backend. Playback audio/video stutter remains unresolved; no latency or sound-quality improvement is inferred from the version update. Release publication remains paused.

### Historical v1.1.4 rollback

The previous official v1.1.4 JNI (`19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084`) replaced the rebuilt70a library on RP6. Its installed APK was pulled and native entry verified byte-for-byte;14backend checks passed. No console session was started and pairing/preferences were not cleared during that rollback. This is v1.1.4 evidence only. Additional audio diagnostics below describe historical experimental test builds, not the current official v1.1.5 backend.

## Current evidence

| Area | Established evidence | Still not established |
|---|---|---|
| Android real PS5 video | User confirmed actual PS5 picture on Retroid Pocket 6 / Android 13 in the 0.2.x development sequence | All resolutions/codecs, every game, newest Compose preview regression or a latency guarantee |
| LAN wake | User confirmed rest-mode wake/remote use in the development sequence | PSN/WAN wake, fully powered-off console wake, all router/firmware combinations |
| Physical controls | HAT capability was observed; D-pad key/HAT merging and input gating have focused tests | User confirmation of the complete physical D-pad/stick/trigger/touchpad path and final subjective feel |
| Audio | Source-rebuilt JNI ran on RP6; schema1 recorded481 actual audio underflow callbacks and81792 missing sample frames during a90-second passive stream | **Audible stutter remains unresolved**; root cause, real audio quality/routing and long-duration synchronization are not accepted |
| Android UI | RP6: current frameless console stage passed 130 bilingual Compose checks including first-batch custom stream settings including explicit focus/D-pad/A navigation, real-window A/B cancellation in dialogs, safe default cancel focus, injected touchscreen-to-gamepad mode changes, and pause/resume releasing discovery and reacquiring current focus; stream loading and overlays passed 70 bilingual presentation checks including display/stats subpanel return paths including pre-frame B cancellation; isolated backend safety16 and browser-return19 also passed | Injected events and synthetic first-frame callbacks are not physical controller or live streaming proof; audible quality, full physical input and newest live first-frame timeout flow still require device acceptance |
| Core policies | Pure-Java/JavaScript tests cover state, cancellation, input merging and parsing | Every native race, JNI memory lifetime, device-specific behavior or a formal security audit |
| SteamOS frontend | Qt/C++ build succeeded on ARM64 Ubuntu proot, 2CTest targets passed (launch policy plus real fake-backend subprocess integration), and QML loaded using software/offscreen interpreter smoke mode | No SteamOS/x86-64 handheld run, Gaming Mode test or live PS5 session has been confirmed |
| Telemetry/performance | 60-second and 180-second passive live runs rendered real video. [Performance report](PerformanceReport.md) and [sanitized raw sample](evidence/RP6PassiveStream180.json) record measurements and failures | High-motion bitrate, thermal endurance, audible quality and input latency are unverified; observed loss/frame-gap spikes prevent a stable-playability certification |

A user-confirmed earlier video/wake result remains valuable, but does not automatically pass a new build after UI, compiler, threading or lifecycle changes.

Earlier frameless-loading build with the upstream JNI: a30-second passive real session received its first actual-frame indication about12 seconds after launch, remained non-terminal, then disconnected without requesting console rest. Its all-poll summary covered20.5 seconds: mean released-frame fps53.6, actual bitrate4.71 Mbps, mean interval loss1.744% / peak15.770%, decode mean6.94ms / peak29.32ms, peak frame gap300.5ms. This confirms loading-to-real-video integration, **not stable playability**. Scene was uncontrolled, no gameplay input was sent. Version publication is paused; only code and device validation continue.

## Active audio/video acceptance issue

The user reports delayed/stuttering picture and broken built-in-speaker audio with both endpoints on Wi-Fi. The [earlier investigation](AudioVideoStutterInvestigation.md) distinguishes idle-link jitter, shared native receive/decode backpressure and a reproduced source-level audio mutex leak; its old packaged-library statements describe that earlier investigation stage. A historical native backend was [rebuilt and installed](NativeRebuild.md), with the unlock fix and additive diagnostics, SHA256 `70a308ef1e9096f310a05a7341e74637d492b4d908d7d25268532e5971b300f8`. It was withdrawn, followed by the official v1.1.4 rollback. Both are historical; the current packaged official v1.1.5 identity and pending validation are described above. None of these changes establishes that playback stutter is fixed.

A90-second passive RP6 run received video at about3 seconds, remained non-terminal, and disconnected without requesting console rest. Native schema1/16-long diagnostic samples prove that the new export executed. Whole native-poll summary:89.6s/180samples, mean released-frame fps55.2, bitrate6.86Mbps, interval loss mean1.322%/maximum14.286%, decode mean7.79ms/maximum45.24ms, maximum frame gap343.5ms. Audio counters:481 underflows,81792 missing sample frames,6 overflows/6016bytes,0 catch-up skips. Audio input8679calls and video input4864calls both had0 failures; maximum waits were3.584ms and15.668ms respectively. Scene was uncontrolled; this is not a controlled gaming benchmark.

**Audio/video stutter is still not fixed or accepted.** No audio-input failure occurred during this sample, so the patched failure branch does not explain the continuing underflows. These are concrete playback-shortfall observations, not a confirmed network or decoder-backpressure root cause. See [native-run evidence](NativeRebuild.md#first-real-device-run) for diagnostic meanings and toolchain/build boundaries. Version publication remains paused, and no report is externally submitted by these local documentation updates.

HUD overhead correction: native stats/diagnostics remain sampled by the single existing owner, but text formatting now occurs only on the500ms UI refresh when the HUD is visible. The former second formatting path in the stats callback was removed; terminal states stop refreshing. Android app/test builds pass and hidden/visible text behavior has added presentation checks, but the updated checks have not run on device while the user configures the reference app. No stutter improvement is claimed from this cleanup.

Audio diagnostic HUD freshness: latest interval underflow/missing-frame deltas and cumulative totals are labelled separately. A local2500ms deadline marks old diagnostics stale; a repeated native timestamp cannot refresh its lifetime. Counter resets/schema changes restart interval collection rather than emitting negative deltas.15pure-Java diagnostic checks pass; Android build passes. Native counters/ABI and the currently installed library are unchanged.

## Report integrity

Use `python3 scripts/analyzeStreamSample.py path/to/sample.json` to inspect not only averages but observation coverage, zero-fps fraction, longest sampled zero-fps run and total emitted PCM silence (actual missing plus deliberate buffer silence). The48kHz conversion is an explicit assumption because the current ABI does not export negotiated sample rate. `python3 scripts/testStreamSampleMetrics.py` passes16 deterministic checks for missing-versus-zero, schema/reset handling and full silence accounting. A sampled zero-fps interval is not an exact optical freeze duration; unobserved time is not counted as healthy video or invented stall evidence.

The immediate rollback sample had72zero-fps observations out of76valid observations (94.74%) and a46.028s sampled zero-fps run despite an earlier first frame. Instrumentation now labels capture `CAPTURED_NOT_CERTIFIED` and stores `playabilityCertified:false`; successful capture/exit is not a smooth-playback PASS.

## Local deterministic checks

Run the [JavaScript tests](../package.json) and generated-artifact check:

```sh
npm ci
npm test
npm run check:build
python3 scripts/verifyNative.py
```

The native hash check validates provenance only. It does not exercise networking or decode video.

Pure-Java policies can be run without Android or JUnit:

```sh
bash scripts/testNativePolicy.sh
```

The consolidated non-device regression entry point is:

```sh
python3 scripts/verifyDevelopment.py
# Optional build-only gates, never device execution:
ANDROID_HOME=/path/to/sdk python3 scripts/verifyDevelopment.py --android --linux-ui
```

On this ARM64 host, add `--aapt2 /root/android-sdk/native-arm64/aapt2`. All tools/dependencies must already be installed; the runner does not download tools, call ADB, install APKs or publish versions. It records source commit/dirty status, independent gate exit codes, durations and log hashes in `android/build/offlineRegression/report.json`. The combined ARM64 run passed19/19requested gates including Android compilation and Linux UI tests. This is not a hardware, audio-quality or playability certificate.

Use a temporary output directory; never replace a user's source or delete application data to make a test pass. The set of test classes may grow; the release record must enumerate the actual suite executed, not copy an older count.

## Android device checks

Prefer `scripts/runDeviceCheck.py` for registered non-performance runners. It checks foreground state before building, after the build and before instrumentation. A resumed PsRift streaming/pairing Activity blocks every runner because instrumentation may restart its process. A foreground reference App blocks Activity-launching runners; explicitly no-Activity runners remain eligible. Unknown/partially unrecognized foreground records fail closed.18offline policy tests pass (`python3 scripts/testDeviceCheckPolicy.py`), and a read-only check of the RP6 reference-pairing foreground correctly blocked a UI test. This is a best-effort race reduction, not atomic ownership of the phone; manual commands below require the same safety checks.

Build the app and test APK with a specific runner, install both on the explicitly authorized device, and run that registered runner:

```sh
gradle -p android \
  -PpsRiftTestRunner=io.github.brijoe.psrift.NativeBackendChecks \
  assembleDebug assembleDebugAndroidTest
adb -s YOUR_DEVICE install -r android/app/build/outputs/apk/debug/app-debug.apk
adb -s YOUR_DEVICE install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s YOUR_DEVICE shell am instrument -w \
  io.github.brijoe.psrift.test/io.github.brijoe.psrift.NativeBackendChecks
```

Use the [wrapper when present](Building.md#commands), or the compatible installed Gradle described there. Host-specific ARM64 AAPT2 overrides may be needed.

Available focused runners include:

- [NativeBackendChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/NativeBackendChecks.java): JNI load/profile and synthetic OAuth callback validation; no real sign-in or PS5 stream.
- [BrowserReturnChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/BrowserReturnChecks.java): explicit PendingIntent transport, invalid/expired callback handling and browser capability branches; not a successful Sony token exchange.
- [PairingUiChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/PairingUiChecks.java): form initialization and visibility; no fabricated pairing.
- [LanDiscoveryChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/LanDiscoveryChecks.kt): actual bounded discovery; no wake or pairing.
- [BackendSafetyChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/BackendSafetyChecks.java): isolated test storage and lifecycle/security boundaries; no real account reads or live session request.
- [NativeUiChecks](../android/app/src/androidTest/java/io/github/brijoe/psrift/NativeUiChecks.java): historical native-Views UI baseline. A rewritten launcher needs its own updated checks; do not reuse this result as a Compose pass.

**Read explicit PASS/FAIL output.** `am instrument` may exit with shell code 0 even when the runner reports failure or a crash. A test-only APK is not the user APK. Test credentials must be synthetic and isolated; never pass a live pairing PIN, OAuth code or token through CI logs or committed commands.

### Live handheld acceptance

For each candidate, record version/commit, package signing fingerprint, device model, Android version, PS5 firmware, network/router arrangement, screen refresh rate and selected stream profile. Keep personal addresses and credentials out of public results.

- Fresh setup and return from external-browser Sony sign-in; unsupported browser, early Finish click, expiration and process recreation.
- Pairing with a current PS5 8-digit code, cancel/timeout, re-pair and changed account identity. ADB's six-digit pairing is unrelated.
- Awake console connection; rest-mode wake with required console settings; cancellation while waking; no false “ready” result from a sent packet.
- Real first frame, aspect ratio, audio playback/routing and audio/video drift.
- All physical buttons, diagonal HAT, release-to-neutral, simultaneous HAT/key reporting, analog triggers, controller detach/reconnect and system Home.
- Local menu, PIN and rest-confirm overlays block game input and never claim to pause the remote game.
- Safe disconnect, explicit rest confirmation, app background/resume, rapid reconnect and at least repeated cancel/retry cycles.
- Chinese/English focus, text scaling and readable errors on the exact release build.

Do not drive the user's PS5, sleep it, read login pages or reinstall an app during their active session without authorization. Save only necessary sanitized outcomes, not full OAuth URLs, account identifiers, console keys, clipboard contents or raw logcat.

## SteamOS / Linux checks

Build policy-only and full Qt targets using [Building](Building.md#steamos--linux-native-frontend), then run `ctest --output-on-failure`. Check argument validation, registered-name parsing, no shell expansion, unavailable backend, process-launch failure and explicit confirmation. Test the headless/offscreen startup only as an initialization check.

A real SteamOS machine must separately confirm Qt/QML packaging, x86-64 ABI, Steam Input, focus/controller navigation, desktop versus Gaming Mode, Chiaki-ng CLI compatibility, pairing handoff and return behavior. The development host is ARM64 Ubuntu proot, **not a Steam Deck test environment**. Never mark the native launcher as a self-contained decoder/protocol backend.

## Performance measurement: meaning and limits

The current HUD reads native session statistics rather than synthetic animation counters. When a metric is unavailable, invalid or stale, show a placeholder; never substitute a made-up zero or retain old values as live measurements.

| Metric | Meaning | Not equivalent to |
|---|---|---|
| Rendered frame rate | Delta of frames released for presentation over the sampling interval | Game-engine FPS or actual display scan-out cadence |
| Connection RTT | RTT measured by the backend during connection | End-to-end button-to-photon latency or continuously measured network ping |
| Decode average / peak | Backend decoder timing within its defined interval | Total network + decode + display latency |
| Bitrate / packet loss | Backend stream transport samples | General Wi-Fi quality, ISP capacity or a certified stability score |
| Peak frame gap | Largest reported stream frame gap | Every-frame pacing proof |
| Audio buffer low water | Reported native audio-buffer statistic | Confirmed audible glitch count or sync quality |

Any “stable/watch/poor” indicator is a local heuristic, not certification. Use high-frame-rate video or equivalent controlled instrumentation for end-to-end input latency; never relabel RTT as latency. A meaningful run records warm-up, duration, thermal/battery state, profile, network conditions, dropouts and the raw metric definitions. Public results must state sample size and limitations. Actual passive samples are now recorded in [PerformanceReport](PerformanceReport.md). They are not a controlled game benchmark: no temperature/battery/physical input latency claim is made, and the low-motion scene does not validate sustained target bitrate.

## Release gate

Use the [release checklist](ReleaseProcess.md#verification-gates). Record failures and untested areas beside successes; do not suppress flaky or failing checks merely to publish a green badge. Local success, CI success, installation, user acceptance and performance sampling are separate evidence categories.
