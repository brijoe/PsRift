# PsRift Android / 原生掌机客户端

## Current development build

The launcher is Kotlin/Compose with a frameless console stage, vector control hints, safe dialog defaults and native Surface streaming. The current Android ARM64 JNI is the **unmodified official Momiji v1.1.5 artifact**, with source pinned to `126bb0da0851a6260237cc8fc0b39ebb40a66a62`; no local native patches are applied. The [backend manifest](native/BackendManifest.json) records exact identity. [Building](../docs/Building.md) and the [current test matrix](../docs/Testing.md) are authoritative; [Native rebuild](../docs/NativeRebuild.md) preserves withdrawn experiment history. v1.1.5 addresses upstream exit freezing/non-response, not proven playback-stutter improvement. The v1.1.5 package built and installed on RP6, its actual installed native-entry hash matched the official artifact, and14backend checks passed. No automatic reconnect, console rest or data clearing was performed; historical video/LAN wake evidence and these backend checks do not certify current playback quality. User-reported audio/video stutter remains unresolved. Release publication is paused.

Use `ANDROID_HOME=/path/to/sdk ./android/gradlew -p android assembleDebug`. A Gradle wrapper is committed. Host-specific AAPT2 setup is described in the building guide.

## Historical milestone: 0.2.1-login-dev

The remaining sections preserve older milestones, build commands and UI-only studies. Their old “not rebuilt”, missing wrapper, simulated controls and pending-video claims do not describe the current build.

Sign-in uses a user-selected external browser with Custom Tabs support. The browser toolbar ✓ and overflow “Finish sign-in” action return the current page through an explicit PendingIntent; PsRift validates the Sony redirect/state and retrieves the Account ID. This is one final user click, not a promise of Sony automatically opening third-party apps. No browser brand is hardcoded. Enabled HTTPS handlers exposing the standard Custom Tabs service are offered; the system default is preferred in the list, and the user's choice is saved. A removed/disabled browser requires re-selection. A standard-browser mode is available only after an explicit warning that manual URL return is required.

The advertised service is a capability signal, not proof of each browser's action-button implementation. Only the target handheld's installed provider has been exercised; other vendors remain unverified. Passwords and browser cookies stay in the browser. No clipboard polling or official-app credential access is used. Details: [browser compatibility](../docs/浏览器登录兼容性.md).

## Backend baseline: 0.2.0-lan-dev

Real LAN pairing and Chiaki/Momiji streaming backend are now integrated. See [the integration and validation notes](../docs/真实串流接入.md). `INTERNET` permission is now present. Sony sign-in uses the external browser; paired credentials are encrypted with Android Keystore. The native ARM64 library is verified from the upstream release, not rebuilt on this ARM64 host. Root `COPYING` applies.

The current build compiles and installs on Retroid Pocket 6; 12 JNI and OAuth callback checks passed, and the pairing Activity launch/form checks completed. **No successful live PS5 pairing/video/audio/controller result has been recorded yet.** Earlier UI-only checks below describe the previous 0.1.x baseline, not validation of the new network backend.

Backend tests (default runner): `gradle -p android assembleDebugAndroidTest`, install the test APK, then `adb -s YOUR_DEVICE shell am instrument -w io.github.brijoe.psrift.test/io.github.brijoe.psrift.NativeBackendChecks`. For the pairing form runner, add `-PpsRiftTestRunner=io.github.brijoe.psrift.PairingUiChecks` at build time. Test output must explicitly say PASS; a shell code of 0 alone does not prove success.

## Historical UI-only baseline: 0.1.x

**This is an offline interface test, not a working Remote Play client.** No PSN sign-in, pairing, discovery, video decoder or remote input is implemented. Every connection step and console action is visibly marked as simulated.

这是原生 Android `Activity` + 系统 `Views`，不是 WebView。它没有 `INTERNET` 权限、AndroidX、第三方运行时依赖、账号采集、统计或输入日志。仅保存语言偏好；真实按键与轴值只暂存在检测页内存。

## Build

- Application ID / namespace: `io.github.brijoe.psrift`
- Min SDK 26, target SDK 33, compile SDK 37.1
- AGP 9.4.1, Java 17, Gradle 9.6.1
- Needs installed Android SDK platform 37.1 and suitable build tools. AGP plugin must be available from the configured repositories or Gradle cache.

Using an installed Gradle (no wrapper JAR is committed yet):

```sh
ANDROID_HOME=/path/to/android-sdk gradle -p android assembleDebug
```

On this ARM64 Ubuntu host, supply the preinstalled native `aapt2` binary:

```sh
ANDROID_HOME=/root/android-sdk \
/root/.gradle/wrapper/dists/gradle-9.6.1-bin/4ticwg1pgcbps2hj28r8so764/gradle-9.6.1/bin/gradle \
-p android \
-Pandroid.aapt2FromMavenOverride=/root/android-sdk/native-arm64/aapt2 \
assembleDebug --offline --console=plain
```

Expected debug output: `android/app/build/outputs/apk/debug/app-debug.apk`. Build output is ignored by Git. The ARM64 override is host-specific and deliberately not hardcoded into project configuration. This module does not copy source/configuration from other applications.

## Interaction

- Horizontal handheld layout, layered blue/violet lighting, translucent gradient cards, fine highlights and high-contrast focus borders.
- Home: one primary **Connect · Demo** action; controls detector and preferences are separate.
- D-pad / left stick: native focus navigation. South / A: activate. East / B: back. The detector does not use analog sticks to move focus while measuring them.
- Android Home and power keys are not intercepted; no Root, accessibility service or system-wide remapping.
- Four simulated connection steps (about 4.4s); cancelling or leaving foreground invalidates pending callbacks.
- Placeholder landscape is custom Canvas artwork, not game footage or real streaming.
- Start / Menu opens the quick panel, which supports D-pad and left-stick focus. PS button and touchpad entries only explain / demonstrate their role. B returns from touchpad to quick panel, and from the rest confirmation to the end dialog. B on the main quick/end dialog returns to the placeholder.
- Home has explicit focus links between the primary action and the two secondary actions, so controller navigation does not depend on incidental text heights. Touch-down gives focus before the normal Android click handler, avoiding the first tap being consumed only to focus.
- Disconnect and rest mode have separate labels; rest mode gets another confirmation, with Back selected by default. Neither affects a PS5.
- Input screen shows `InputDevice` names, device/vendor/product IDs, source flags, reported ranges, actual keyCode/down/up/repeat, and analog axis values including LTRIGGER / RTRIGGER / BRAKE / GAS. Readouts are not written to files or logs.
- Language: follow system, Simplified Chinese or English. Saved in app-private preferences and applied on Activity recreation.
- `onPause`: cancels simulation timers, clears held-button/readout state, dismisses dialogs and returns simulated streaming to home. The test never keeps a hidden session running.

## Native session policy (0.1.1-ui)

[SessionModel.java](app/src/main/java/io/github/brijoe/psrift/SessionModel.java) is a pure-Java, Android-independent state machine used by the Activity. It rejects repeated starts, checks callback generation and monotonic stages, locks gameplay input while panels are open, distinguishes cancel/disconnect/rest, and requires explicit rest confirmation. Stop requests need a simulated backend acknowledgement before ending. Leaving the foreground invalidates callbacks; dispose permanently rejects new actions.

Picture preferences (Smooth/Balanced/Sharp) are persisted locally and reflected in the selection. They do not change a real video stream. The connection screen includes an explicit simulated-failure test and retry path. B on the home screen asks before closing the app.

The model has 83 plain-Java checks, without JUnit or Android runtime:

```sh
testBuildDir=$(mktemp -d)
javac -d "$testBuildDir" android/app/src/main/java/io/github/brijoe/psrift/SessionModel.java android/test/SessionModelTest.java
java -ea -cp "$testBuildDir" SessionModelTest
```

## Device verification

This module was built successfully and installed on a Retroid Pocket 6 running Android 13 (SDK 33), with a 1920×1080 landscape UI. ADB launch reported `Status: ok`; the initial primary button focus and visible UI were checked via the native view hierarchy. Chinese-to-English switching and injected key handling were exercised during smoke testing.

[smoke.py](scripts/smoke.py) is a reusable ADB check for an explicitly selected device. It never pairs or scans the network and stops if PsRift is no longer visible. It injects key events; it does not prove that physical gamepad buttons or stick/trigger axes work. The full run was interrupted when the device returned to the launcher, so it is **not recorded as a full pass**. Physical input mapping, trigger ranges, gamepad feel, font scaling and complete modal/resume regression still need manual verification.

```sh
python3 android/scripts/smoke.py --serial YOUR_ADB_SERIAL
```

No device IP address or pairing code is stored in the project. Language preferences are retained between installs; no application data is cleared. A/B means Android `KEYCODE_BUTTON_A` / `KEYCODE_BUTTON_B`, which may differ from the printed letters.

This build is an interaction experiment. It is not yet wired to the JavaScript core or a shared protocol layer; Android handles its local demo state natively. No claim of PS5 streaming compatibility or latency is made.

## Visual revision (0.1.2-ui)

Glass-inspired native rendering uses Canvas radial lighting and translucent gradient surfaces. It does not implement optical refraction or sample/blur the background, and is not Apple Liquid Glass. Text is rendered unblurred. The home screen keeps the console, one primary action and two short secondary entries; detailed offline limitations remain in About.

Original PsRift mark and adaptive launcher icons are included, with an Android 13 monochrome layer. No Sony logo or third-party icon artwork is included. Build/install/launch succeeded on the target handheld. UIAutomator still returns a null root, so that external smoke script is not marked passed. A separate native instrumentation test now validates the actual Activity directly (see below). Physical input and visual approval remain manual.

## Native instrumentation regression

[NativeUiChecks.java](app/src/androidTest/java/io/github/brijoe/psrift/NativeUiChecks.java) is a dependency-free Android instrumentation runner. It passed 94 checks on Retroid Pocket 6 / Android 13, including app-only Chinese and English View renders at 1920×1080. Coverage includes both languages, real Activity layout and focus, explicit D-pad/A/B dispatch, cancel and stale timers, error/retry, modal hierarchy, picture persistence, rest confirmation, input readout and guarded app exit. These are programmatically delivered events, not physical controller verification. The runner restores language/picture preferences and can save app-only View renders in the debug app's private files.

```sh
gradle -p android assembleDebug assembleDebugAndroidTest
adb -s YOUR_DEVICE install -r android/app/build/outputs/apk/debug/app-debug.apk
adb -s YOUR_DEVICE install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s YOUR_DEVICE shell am instrument -w io.github.brijoe.psrift.test/io.github.brijoe.psrift.NativeUiChecks
```

Check the `PASS` / `FAIL` text: `am instrument` may return shell exit code 0 even when the runner reports a failure. The test-only APK is separate from the app and should not be distributed as the user build.
