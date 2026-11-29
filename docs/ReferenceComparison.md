# Reference-app comparison plan

## Installed reference

Official Momiji1.1.4 is installed side-by-side on RP6 under `io.github.yazanj082.momiji`; PsRift remains `io.github.brijoe.psrift`. Reference APK SHA256 `a33e354b68a2ff093fa845a8a1bd621f70d40d16d2ae0c9377764a33d869f5e7`, signing certificate SHA256 `d0e5ef0d6627e1177b7acb9ff1c1288695770bf2febd607115479b7bb7c9c5b8` were verified. Installation succeeded. Official project: https://github.com/yazanj082/momiji . No Sony official app or repackaged reference is used.

Reference first sign-in and console pairing are user-owned. Do not copy PsRift encrypted credentials, bypass application isolation or ask the user to publish passwords, callback URLs or pairing codes. No reference streaming outcome has been observed yet; installation does not establish better performance.

## Single-variable comparisons

1. Pair/configure reference on the device with the user, without publishing credentials.
2. First use1080p60,H264,15000kbps target and RP6 built-in speakers in both clients. Keep PS5 scene and router conditions as comparable as possible. Do not run two sessions concurrently. The app's default H265/profile is not an equal-settings comparison.
3. Record video freeze/delay and audible crackle/gaps separately. Use the reference's own visible stats where available; PsRift native counters are not automatically available inside the reference app. Do not read private storage or collect raw logs.
4. If same-settings reference behaves differently, compare platform configuration and native backend differences before blaming Wi-Fi.
5. Then separately compare the reference's defaults, explicitly recording codec/bitrate changes. Default-versus-default only measures the whole configuration bundle.
6. Optional network control: only with user involvement, keep RP6 wireless and connect PS5 by Ethernet. This isolates one wireless leg; no router settings are changed automatically.

The user must confirm audible quality; numeric decode/loss counters do not mean the assistant heard it. Rendered fps is not game-engine fps, and connection RTT is not end-to-end input latency. Reject any supposed fix that merely suppresses underrun counts while increasing intentional silence.

## Upstream configuration discrepancy identified

Momiji StreamActivity acquires `WIFI_MODE_FULL_LOW_LATENCY` from Android29 (older Android uses HIGH_PERF) during visible streaming. PsRift had omitted this platform hint. The pending correction adds only WAKE_LOCK permission and a session-scoped non-reference-counted WifiLock, releases on cancellation/result/pause/destroy, and avoids acquiring it in presentation-only checks. It does not force Wi-Fi on, change access points, hold a CPU wake lock, or modify global power settings.

12 host ownership checks passed for the actual StreamWifiLock class with Android API doubles. The updated PsRift APK was subsequently installed in the background while Momiji remained on its pairing page.8Android instrumentation checks then passed for real framework acquisition, idempotence, release and reacquisition, without launching an Activity or console session; reference foreground was rechecked afterward. Actual streaming quality with this correction is still unverified. Even isHeld=true is a framework lease, not proof that the driver honors every power/performance request.

Version publication is paused. This comparison does not authorize gameplay progress changes, automated sign-in, credential extraction, or repeated console rest.
