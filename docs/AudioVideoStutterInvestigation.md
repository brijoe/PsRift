# Audio/video stutter investigation

## Report and observations

User reported delayed/stuttering video and broken audio on the home LAN, with both PS5 and RP6 on Wi-Fi and RP6 built-in speakers. This is a real acceptance failure, not resolved by an average fps score.

A read-only snapshot (not simultaneous with streaming) showed RP6 connected on5GHz Wi-Fi6 with a strong RSSI and gigabit-class negotiated rates. Six ICMP probes to the specified PS5 had0% loss but RTT ranged8.972–58.693ms (mean27.076ms). This small idle sample does **not** establish stream packet jitter, client isolation, or cause. WAN speed is not the local Remote Play path. Earlier passive stream samples showed burst loss and frame gaps; those alone cannot locate the fault in Wi-Fi versus native receive/decode processing.

## Source findings

Pinned source: Momiji commit `4ffeb8722368002343178c00913c447f33d3f5e7`. The packaged JNI is an upstream APK artifact, not locally rebuilt; source review is not proof of a particular branch executing in the user's installed binary.

### Applied Java-side correction

Upstream `android/app/src/main/java/com/metallic/chiaki/stream/StreamActivity.kt` requests a fixed-source video rate on its Surface. PsRift omitted it. RealStreamActivity now requests the selected60fps rate on Surface creation/change; Android31+ uses **seamless-only** switching. No global refresh-rate setting is changed. Unsupported hints are tolerated. This may improve display cadence; it does not fix packet loss or audio buffering. A120Hz display is an integer multiple of60fps, not inherently a mismatch.

### Confirmed source defect, NOT applied to packaged binary

In `android/app/src/main/cpp/audio-decoder.c`, the frame callback locks a recursive codec mutex. If `AMediaCodec_dequeueInputBuffer` times out (10ms), it returns without unlocking. The same receiver thread may continue recursively; this is not necessarily an immediate permanent audio deadlock. Cross-thread header/teardown can nevertheless block on leaked ownership.

The [one-line patch](../patches/momiji-audio-decoder-timeout-unlock.patch) changes that exit to the existing cleanup label. [Host fault injection](../scripts/testAudioDecoderUnlock.py) compiles the **exact pinned frame function** with small mocked codec/mutex interfaces: the original timeout path fails the lock-depth assertion, the patched path passes timeout/split-frame/uninitialized cases. It also applies the committed patch to a temporary source tree and checks that it matches the tested fix. This is not an Android codec, race, sound or performance test.

Run:

```sh
python3 scripts/testAudioDecoderUnlock.py
git -C vendor/momiji apply --check "$PWD/patches/momiji-audio-decoder-timeout-unlock.patch"
```

The vendor submodule and bundled JNI remain unchanged. To use the fix, apply it in a separate native source-build tree, build/review/test the resulting JNI on Android, then deliberately update the bundled hash/provenance. Do not claim that an APK containing the old JNI fixes this defect. Current ARM64 proot host has no Android NDK or compatible Clang toolchain installed. Ubuntu GCC cannot build an Android JNI library against glibc as a substitute. A native rebuild has **not** been achieved.

### Shared receiver/decode backpressure

In pinned `lib/src/takion.c`, packet callbacks run synchronously on the receive thread; `lib/src/streamconnection.c` forwards AV into the receivers. Native video/audio input callbacks can wait up to10ms for codec input buffers. Backpressure here may starve both media paths or accumulate network packets. Video frame-gap stats measure callback arrival spacing, including local receive-thread stalls; they are **not a pure network-jitter measurement**. A bounded, ordered AV input-queue design needs native implementation and verification; do not add an unbounded buffer that hides stalls by increasing latency.

### Audio buffer semantics

Pinned `audio-output.cpp` uses an approximately171ms maximum ring at48kHz stereo16bit. Output shortfall is filled with zeros, which can sound broken. Full input drops new data. Catch-up checks a4s low-water window and skips backlog above a threshold. The exported `audioBufferMs` is the previous window's low-water value, not an underrun count, instantaneous total latency or proof of good sound. Current Java APIs can select an audio device, not configure this ring, prebuffer, Oboe backend or jitter policy. Device0 means system default and is appropriate for RP6 speakers; haptics device0 disables that output.

### Findings that do not support a diagnosis

- Native getStats reads atomic counters and does not acquire audio/video codec mutexes. There is no evidence the single500ms stats reader causes these stalls.
- Low-latency MediaCodec keys already exist in pinned video code, including Qualcomm keys and fallback. We cannot assert this device actually used or rejected them without evidence.
- H264 is currently selected explicitly. Upstream defaults differ (H265 and a lower720p bitrate), which permits controlled codec/profile comparisons, not a guaranteed fix.

## Required next evidence

1. Same RP6, speaker route, scene and profile; compare PS5 Wi-Fi vs Ethernet if user can arrange it. Do not change several variables at once.
2. Capture controlled motion rather than a static menu. Do not operate gameplay/progress without consent.
3. Native build with input-buffer wait timing, receive-loop delay, audio underrun/overflow/skipped counters and codec identity. These are missing in the current JNI API.
4. Repeat audio acceptance and frame pacing after an actual rebuilt-library installation. Keep connection RTT separate from end-to-end input latency.

No Release is created/edited/published by this investigation. No raw logcat, account/PIN/keys or game frames are required for the current report.
