# Reference-app comparison plan

## Installed reference

Official Momiji1.1.4 is installed side-by-side on RP6 under `io.github.yazanj082.momiji`; PsRift remains `io.github.brijoe.psrift`. Reference APK SHA256 `a33e354b68a2ff093fa845a8a1bd621f70d40d16d2ae0c9377764a33d869f5e7`, signing certificate SHA256 `d0e5ef0d6627e1177b7acb9ff1c1288695770bf2febd607115479b7bb7c9c5b8` were verified. Installation succeeded. Official project: https://github.com/yazanj082/momiji . No Sony official app or repackaged reference is used.

Reference first sign-in and console pairing are user-owned. Do not copy PsRift encrypted credentials, bypass application isolation or ask the user to publish passwords, callback URLs or pairing codes. The user subsequently confirmed that Momiji also stutters on the home network. This is subjective reference evidence, not an equal-settings controlled benchmark: its exact codec/profile/scene were not independently verified. Both clients share related native code, so a similar symptom does not prove the router is at fault or exclude a shared backend problem.

## Known-good commercial reference

The user additionally reports that PSPlay works very well on this same RP6/home network. This is stronger evidence against casually blaming gross bandwidth or hardware capability, while exact settings/path/scene still need to be recorded. The [PSPlay comparison plan](PSPlayComparison.md) preserves that working configuration and uses only public documentation/user-visible settings; no proprietary binary, code or credentials are copied. Current native library/settings remain unchanged.

## Single-variable comparisons

1. Pair/configure reference on the device with the user, without publishing credentials.
2. First use1080p60,H264,15000kbps target and RP6 built-in speakers in both clients. Keep PS5 scene and router conditions as comparable as possible. Do not run two sessions concurrently. The app's default H265/profile is not an equal-settings comparison.
3. Record video freeze/delay and audible crackle/gaps separately. Use the reference's own visible stats where available; PsRift native counters are not automatically available inside the reference app. Do not read private storage or collect raw logs.
4. If same-settings reference behaves differently, compare platform configuration and native backend differences before blaming Wi-Fi.
5. Then separately compare the reference's defaults, explicitly recording codec/bitrate changes. Default-versus-default only measures the whole configuration bundle.
6. Optional network control: only with user involvement, keep RP6 wireless and connect PS5 by Ethernet. This isolates one wireless leg; no router settings are changed automatically.

The user must confirm audible quality; numeric decode/loss counters do not mean the assistant heard it. Rendered fps is not game-engine fps, and connection RTT is not end-to-end input latency. Reject any supposed fix that merely suppresses underrun counts while increasing intentional silence.

## Metadata required for numerical comparisons

New PsRift capture records exact requested width/height/fps/bitrate/codec and hashes the native library entry from the installed APK before starting the session. It does not infer library identity from a version label. Scene and network control remain explicitly false for passive uncontrolled captures. `scripts/streamComparisonPolicy.py` has15deterministic checks and is invoked by the analyzer when given two sample paths: absent metadata, mismatched configurations, uncontrolled scene/network or missing native fingerprints prevent a controlled-comparison claim. Distinct native fingerprints are reported separately. No automatic numeric winner or playability certificate is produced. Existing historical samples are not retroactively assigned missing metadata.

## Explicit codec control

PsRift now exposes H264(default) and optional H265/HEVC in Settings, without changing resolution/bitrate. It checks the reported decoder size/rate capability before accepting HEVC and again before session start; Android29+ filters for hardware-accelerated candidates. A capability report is not proof that the native decoder selects that candidate, successfully decodes, or offers low latency. No HDR choice is enabled. Unsupported selection is not silently substituted; the user is told to return to H264.

The former NativeStreamEngine start signature still defaults to H264. An explicit-codec overload now passes the selected SDR codec into ConnectVideoProfile, and instrumentation reports `requestedCodec`.15backend checks passed on RP6, including HEVC preset preservation; no real HEVC session or audible improvement is claimed. New settings were updated in the background without launching an Activity.

Codec-query robustness is covered by13host API-double checks: invalid dimensions/rate, encoder/software filtering, unsupported types, missing capabilities, list failure and a broken candidate followed by a valid decoder. A single failing candidate no longer masks later valid decoders. These tests are not hardware capability or HEVC-playback evidence; Android build passes.

## Upstream configuration discrepancy identified

Momiji StreamActivity acquires `WIFI_MODE_FULL_LOW_LATENCY` from Android29 (older Android uses HIGH_PERF) during visible streaming. PsRift had omitted this platform hint. The pending correction adds only WAKE_LOCK permission and a session-scoped non-reference-counted WifiLock, releases on cancellation/result/pause/destroy, and avoids acquiring it in presentation-only checks. It does not force Wi-Fi on, change access points, hold a CPU wake lock, or modify global power settings.

12 host ownership checks passed for the actual StreamWifiLock class with Android API doubles. The updated PsRift APK was subsequently installed in the background while Momiji remained on its pairing page.8Android instrumentation checks then passed for real framework acquisition, idempotence, release and reacquisition, without launching an Activity or console session; reference foreground was rechecked afterward. A later read-only system check during the user's PsRift session showed `PsRift:foreground-stream type=4` among held locks, confirming the low-latency lease was active during a session the user still described as very stuttery. Therefore the omission is corrected but is not a demonstrated cure. Even isHeld=true is a framework lease, not proof that the driver honors every power/performance request.

Version publication is paused. This comparison does not authorize gameplay progress changes, automated sign-in, credential extraction, or repeated console rest.
