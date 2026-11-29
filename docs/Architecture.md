# Architecture

PsRift is a handheld-first product with **platform-native clients**, not one universal streaming runtime. The current target is `0.3.0-preview.1`; implementation and validation remain distinct. See [Testing](Testing.md) for evidence and [Building](Building.md) for toolchain/provenance.

## System boundaries

```text
Android
  ComposeHomeActivity
    ├─ locale / preferences / controller-oriented focus
    ├─ PairingActivity → BrowserSignIn → Sony in external browser
    │                  → PsnAuth → Account ID → native registration
    └─ RealStreamActivity
         ├─ SurfaceView video layer
         ├─ local menu / PIN / touchpad / telemetry overlays
         ├─ StreamInputGate + chord / HAT / key handling
         └─ NativeStreamEngine (serial owner executor)
              → com.metallic.chiaki.lib JNI bindings
              → pinned Chiaki/Momiji ARM64 native backend
                   ├─ session / registration / discovery protocol
                   ├─ MediaCodec video output
                   └─ native audio output

SteamOS / Linux
  Qt 6 / QML + SDL2 controller navigation
    → launch policy validation
    → QProcess argument vector (no shell command interpolation)
    → separately installed Chiaki-ng
         → owns pairing, stream, decoder, input and safe disconnect

Design tools
  HTML template / JavaScript controller → simulated session port only
```

The Android launcher does not transport decoded frames through Compose recomposition or JavaScript. The SteamOS frontend does not implement PS5 networking or embed the Chiaki-ng decoder. An external process being launched is not proof that a console has connected.

## Android modules and ownership

| Area | Responsibility | Boundary |
|---|---|---|
| [Compose launcher](../android/app/src/main/java/io/github/brijoe/psrift/ComposeHomeActivity.kt) | Home, preferences, controls inspection and navigation | Native application shell; not the decoder or protocol owner |
| [Pairing](../android/app/src/main/java/io/github/brijoe/psrift/stream/PairingActivity.kt) | Local discovery, account setup, current PS5 pairing code and cancellation | No password fields or silent reuse of another application's login |
| [Browser return](../android/app/src/main/java/io/github/brijoe/psrift/stream/BrowserSignIn.kt) / [OAuth helper](../android/app/src/main/java/io/github/brijoe/psrift/stream/PsnAuth.kt) | Browser capability selection, explicit return action, strict callback validation and Account ID lookup | External browser owns password, passkeys and cookies; actual provider compatibility needs testing |
| [Encrypted store](../android/app/src/main/java/io/github/brijoe/psrift/stream/ConsoleStore.java) | One paired console's metadata and credential storage | Keystore-backed encryption; no plaintext credential fallback or public backup |
| [Readiness connector](../android/app/src/main/java/io/github/brijoe/psrift/stream/LanConsoleConnector.kt) | Probe paired host, wake in rest mode, wait for READY, bounded timeout | A sent wake packet does not mean the console is awake |
| [Native session bridge](../android/app/src/main/java/io/github/brijoe/psrift/stream/NativeStreamEngine.kt) | Native creation, callbacks, Surface changes, input snapshots, stats, stop / join / free | Serial owner executor; callbacks must not synchronously join their own native thread |
| [Session presentation](../android/app/src/main/java/io/github/brijoe/psrift/stream/RealStreamActivity.java) | Video Surface, menus, status, touchpad and local telemetry HUD | Opening a local menu does not pause the remote game |
| [Input gate](../android/app/src/main/java/io/github/brijoe/psrift/stream/StreamInputGate.java), [D-pad state](../android/app/src/main/java/io/github/brijoe/psrift/stream/DpadState.java), [chord arbitration](../android/app/src/main/java/io/github/brijoe/psrift/stream/StreamChordArbiter.java) | Prevent input leaking through overlays; merge key/HAT sources and release pending state | Only relevant shortcut keys may be delayed; do not globally buffer gameplay input |
| [Telemetry](../android/app/src/main/java/io/github/brijoe/psrift/stream/StreamTelemetry.java) | Convert native counters and statistics to a bounded, stale-aware UI model | Not a certified benchmark or end-to-end input latency measurement |

The source-rebuilt native backend preserves the original8-float stats ABI and adds optional `sessionGetDiagnostics(J[J)I`: schema1 writes16 cumulative long counters/timestamps, including actual audio underflow/missing-frame counts and audio/video input-buffer wait/failure measurements. The existing native-owner executor samples it; old libraries without the optional symbol report diagnostics unavailable rather than inventing zeros. See the [diagnostics schema](NativeRebuild.md#additive-diagnostics-abi). An underflow callback is a real PCM-ring shortfall; the older audio-buffer low-water metric is not an underflow counter. Counter snapshots are not a transaction over all fields.

### Connection and lifecycle semantics

A connection follows **paired host → discovery/readiness → optional wake → session handshake → decoder frames → active stream**. These are separate milestones. A successful handshake is not proof of video; frame rendering does not confirm audio or physical input. The first real decoder frame should drive the transition from “waiting for picture” to “streaming”.

Cancellation, backgrounding, terminal errors and destruction must invalidate pending work. Registration and session callbacks carry attempt/generation ownership so old results cannot revive a cancelled session. Stop requests and requests to put the console in rest mode are separate actions. The default disconnect must not sleep the console; rest requires explicit confirmation and must distinguish **request sent** from **console sleep confirmed**.

Native callback threads only enqueue results. Stop, Surface teardown, join and free must run in the owning execution context, not on the UI thread or inside a callback being joined. The current audit focuses on late callbacks, executor rejection, cancellation of pending network work, and cross-instance storage updates; a passing focused test does not establish all lifecycle behavior.

The Compose home owns a bounded passive discovery job only while foregrounded. `onPause` immediately closes that owner, cancels its queued callbacks and clears actual UI focus and action targets; `onResume` re-reads metadata and starts a fresh observation. A displayed discovery result ages to unknown after30 seconds instead of indefinitely implying that a previously seen console is still ready. None of these passive observations wake or start a stream.

### Input model

- Android keycodes map to PS button positions; printed A/B labels may vary by device/firmware.
- Sticks and triggers retain analog ranges; digital trigger fallback must not overwrite real analog travel.
- HAT and D-pad key sources are independent until the final snapshot. Releasing one source must not clear another still-held source.
- Open menus, PIN dialogs, confirmation layers and window focus loss neutralize game input. Resume must not replay stale presses or contacts.
- Touch contact and touchpad click are different controls. A single-contact implementation is not full dual-finger or precision-drawing compatibility.
- System Home / power keys remain system-owned. No Root, accessibility capture service or global remapping is required.

## Authentication and secrets

Sony's configured third-party HTTPS redirect does not itself wake a third-party application. PsRift uses the standard Custom Tabs current-page return action as used by the pinned open-source reference. Users sign in in their chosen browser, then tap **Finish sign-in**. A browser without that capability is an explicitly labelled manual-return fallback, not an automatic-login promise.

Callback validation covers the expected HTTPS host/path, query shape, pending random state and expiration. A valid code is consumed once. Authentication URLs, codes, tokens and pairing codes must not be logged, included in screenshots, exported through intents beyond the required handoff, or committed. A restored anti-CSRF nonce is not a saved access token. Native upstream logging remains a documented development limitation.

## SteamOS: launcher integration, not another protocol core

The [native frontend](../steamos/src/main.cpp) builds a validated argument vector through the [launch policy](../steamos/src/launchPolicy.cpp). The currently verified command form is:

```text
[backend options] --fullscreen --exit-app-on-stream-exit stream <registered-name> <host>
```

It can target a locally installed executable or the Chiaki-ng Flatpak. Pairing and configuration remain in Chiaki-ng. Registered-name enumeration is an external CLI interaction, not credential import. Backend arguments must be validated and passed separately; do not construct a shell command from names or addresses.

The backend process owns its stream and graceful exit. The launcher must not equate process launch with connection success, pretend to render its video, or kill a live backend merely because the frontend closes. Steam Input, trackpad, gyro and native Deck behavior require an actual SteamOS test device.

## Reuse, licensing and historical tools

The Android backend is pinned to Momiji v1.1.4 at `4ffeb8722368002343178c00913c447f33d3f5e7`, with Chiaki-derived bindings and source available through the [vendor submodule](../vendor/momiji). The current ARM64 JNI is source-rebuilt on ARM64 Ubuntu using Clang18/LLD18 and official NDK r26b target sysroot/runtime inputs, with the audio timeout-unlock patch and additive diagnostics. The earlier APK-extracted upstream library remains recorded as backed-up provenance/fallback history, not the current implementation. [Native rebuild](NativeRebuild.md) and [Building](Building.md#native-backend-provenance) record hashes and toolchain adaptations. A separate fresh-tree build completed after resuming an interrupted scripted invocation; unattended one-shot completion and bit-identical reproduction are not claimed. Preserve [COPYING](../COPYING), notices, corresponding source/submodules and patches in every binary distribution.

The first90-second run with this rebuilt JNI produced real video and schema1 diagnostic samples, but still recorded481 audio underflows/81792 missing sample frames with0 audio/video input-buffer failures. The mutex fix is a valid source correction, **not a confirmed root cause or audible-stutter resolution**. The active investigation continues at the native playback/buffering boundary; architecture and build success do not establish playability.

The [JavaScript core](../core/src/index.js), [adapter contracts](../adapters/android/index.js) and [HTML study](../ui/PsRift-交互稿-v1.html) remain design/test assets. They are not the Android runtime and do not prove a shared native SDK exists. Earlier plans that describe broader unimplemented features are retained as historical records, not current architectural claims.
