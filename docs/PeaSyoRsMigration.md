# PeaSyo-rs core migration — source/SDK prerequisite

## User decision and current boundary

The user selected [Geocld/PeaSyo-rs](https://github.com/Geocld/PeaSyo-rs) as the new PsRift core. This supersedes further feature development around Chiaki/Momiji as the new architecture. Existing PsRift remains a rollback baseline; **no PeaSyo-rs backend is integrated or running**, and its installed Android backend has not been replaced during this investigation. Release publication remains paused.

## Verified repository inputs

Reviewed main commit: `4f82c616037462a1bf81fd54b423020bc24a7968`.

The complete tracked tree contains five files: English/Chinese README and three images. The GitHub tree query reported `truncated:false`. No `.rs`, `Cargo.toml`, native headers, bridge implementation, build scripts or license file are present. GitHub repository metadata reports `license:null`; that alone is not a legal determination, but it supplies no affirmative reuse grant.

Tags inspected: `v2.0.0` (four files), `v2.0.2`, `v2.0.4`, and `v2.2.1` (five files each), likewise without Rust source/build manifests/licenses. Latest release metadata exposed `PeaSyo-2.2.1.apk`, 68745691 bytes, not a source/SDK asset. This APK was not downloaded or mined for a replacement native library.

Public crates.io searches for `peasyo` and `peasyo-rs` returned zero packages. This does not rule out a privately distributed SDK, differently named package or an author-provided source archive.

The project's README describes a Rust session/network/FEC/audio/input core with a thin Android MediaCodec/USB/system layer and a React Native interface. Those are architectural claims, not a verified usable interface or evidence of performance on the user's hardware. PsRift's existing Kotlin/Compose UI need not be replaced merely because the reference UI uses React Native; that depends on the actual core API.

## Related repositories are not substitutes without approval

- [Geocld/PeaSyo](https://github.com/Geocld/PeaSyo) exposes an AGPL-licensed source tree, including Android and C/C++ library directories. That is not evidence that it contains the selected newer Rust core.
- [Geocld/PeaSyo4Desk](https://github.com/Geocld/PeaSyo4Desk) is a separate desktop project with an AGPL license reported by GitHub. Its platform/decoder API and relationship to the Rust core have not been audited.

Do not silently change the migration target to either project, infer their license covers an unpublished Rust core, copy branded assets, or extract a proprietary library and assume redistribution permission.

## Required author/user inputs

Before implementation, obtain one of:

1. A source repository/archive containing the intended Rust core, a fixed revision and applicable reuse/license terms; or
2. An authorized SDK with redistribution/integration terms, supported ABI/API versions, headers/JNI/C interface documentation and a supported Android build or artifact.

Useful technical details to request:

- Android ARM64/API requirements, Rust toolchain/targets and dependency lockfiles;
- core construction, session start/stop/join/free/cancellation ownership and callback-thread guarantees;
- video Surface/MediaCodec handoff and whether the core owns decoder/output queues;
- PCM/Opus/audio device interfaces and shutdown behavior;
- registration/discovery/wake and credential input formats, without requesting real secrets;
- controller state/touchpad/trigger/motion interfaces and input release semantics;
- statistics definitions and monotonic counters, including unavailable/stale handling;
- host unit tests and a minimal example; Linux/SteamOS support if offered.

No passwords, tokens, pairing keys or live account data are needed to answer these integration questions.

## Migration gates once inputs exist

1. Preserve current source/installed rollback baseline; isolate a pinned new core with its notices.
2. Compile the authentic core and exercise ABI/lifecycle tests before exposing production UI controls.
3. Add an adapter only against actual APIs; retain Compose UI and supported settings, explicitly disable unsupported items.
4. Validate Surface/audio/input ownership and bounded stop/cancel without real console actions.
5. Only then install a separately identifiable candidate with user approval and perform safe real-video/audio checks. Compile/mocks are not live-stream success; performance claims require comparable measurements.

No Rust toolchain was installed solely on the basis of the README, no fake backend/stub migration was created, and no code from PSPlay analysis was used. The concrete unresolved prerequisite is access to an authorized, implementable PeaSyo-rs core—not difficulty writing an adapter.
