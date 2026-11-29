# PSPlay comparison: observed working reference

## What is actually established

The user reports that PSPlay works very well on the same Retroid Pocket6 and home network where PsRift and Momiji stutter. RP6 uses its built-in speakers and both console and handheld were described as wireless. This materially changes the investigation: device capability or gross LAN bandwidth cannot simply be assumed insufficient. It does not yet identify the exact differing configuration, internal buffering/decoder implementation, or whether all tests used the same scene/time.

Current PsRift backend remains the unmodified official Momiji1.1.5 ARM64 library, pinned in [BackendManifest](../android/native/BackendManifest.json). No new native substitution or parameter experiment is authorized by this comparison plan.

## Public documentation, not proprietary implementation knowledge

Official help: [PSPlay Instruction Manual](https://streamingdv.github.io/psplay/), read during this investigation.

The manual distinguishes Local Connect from Remote Connect, describes configurable resolution/fps and controller/audio-route troubleshooting, and recommends console Ethernet plus client5GHz Wi-Fi. Those general recommendations do not negate the user's good wireless PSPlay result, and do not prove PsRift's issue is the router. The public page does not establish PSPlay's current internal jitter-buffer, decoder-queue, frame-pacing or loss-concealment algorithms. Do not infer undocumented implementation from settings labels.

PSPlay is a closed-source commercial reference: do not decompile it, copy its native binaries/code/artwork, extract private settings/credentials, or transfer pairing keys. Observable behavior, user-provided non-sensitive settings screenshots and public documentation can guide an independent implementation. No reference-app report is externally submitted.

## First comparison: preserve the working reference

Do not change PSPlay's successful settings first. Record them from non-sensitive user-visible screens:

| Parameter | PSPlay working setup | PsRift control |
|---|---|---|
| App version | Not recorded | Development build; official Momiji1.1.5 JNI |
| Connection path | Confirm Local versus Remote | LAN direct connection |
| Resolution / fps | Not recorded | Record selected resolved request |
| Codec | Not recorded | Record H264/H265, not inferred from a preset |
| Requested bitrate | Not recorded | Exact kbps, recommended versus manual |
| Decoder/render options | Record only options actually present | MediaCodec→Surface; seamless source-rate hint |
| Audio route | User reports built-in speakers | Same built-in speakers; system-default route |
| Audio/buffer options | Record only if present | No configurable native audio buffer exposed |
| Scene / motion / time | Not controlled | Same scene, sequential sessions |

Do not label an option as supported because another client offers it. In particular, no-op buffer sliders or undocumented decoder switches are not acceptable substitutes for backend integration.

After recording the known-good setup, align only settings PsRift actually supports. Start with equal resolution/fps/codec/requested bitrate; no simultaneous sessions, controller/game-progress input, console rest commands or router changes. Preserve PSPlay's configuration as the working control. Numeric comparisons remain exploratory unless network/scene conditions are genuinely controlled.

## Outcomes that distinguish next work

- If equal settings still produce good PSPlay but poor PsRift, prioritize the open-source receiver/decoder/audio-output chain and platform integration. Do not dismiss this as inadequate Wi-Fi bandwidth.
- If only lower bitrate or a different codec differs, change one PsRift parameter and retest; do not claim the clients had equal settings before that observation.
- If connection modes differ, first establish whether paths differ; do not assume PSPlay always uses a relay or automatically infer WAN use.
- Observe sustained input delay, frame stalls and broken audio separately. The assistant cannot claim to have heard the speakers from counter telemetry. User listening and, only with consent, controlled optical latency measurement are separate evidence.

The immediate missing input is the working PSPlay video/stream settings screenshot or a typed list, excluding account, PIN, tokens, console identifiers and keys. Until available, keep the installed official1.1.5 backend and current preferences unchanged. Audio/video stutter remains unresolved.
