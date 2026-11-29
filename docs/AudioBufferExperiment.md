# Bounded PCM buffering experiment — not an accepted fix

## Why this experiment exists

The source-built diagnostic JNI has been observed in an actual RP6 session. Its90s passive sample recorded481underflow callbacks and81792missing audio sample frames (about1.70s at48kHz), plus6overflow events. Audio/video input-buffer failures were0. Therefore the audio-unlock patch is necessary cleanup, but that run does not show its failure branch causing the continuing broken sound.

The policy was integrated into a separate experimental JNI/APK and tested on RP6 after the user continued and returned to Home. It was **rejected and rolled back**:90s produced1505024 intentional silent frames (about31.35s assuming48kHz),751overflows,270rebuffer events and poor video/loss metrics.0short-read callbacks alone was misleading; total emitted silence was much worse than the earlier diagnostic baseline. Wireless/scene conditions were not controlled, so the regression cannot all be causally attributed to the policy, but there is no basis to adopt it.

**The default packaged library and installed RP6 library are restored to the reviewed70a diagnostic baseline.** The build script exposes the experiment only through explicit `--experimental-audio-buffer`; default builds do not adopt it. Experimental SHA256 was `80330ef1ef6a86ec283ded101afc1279bd79bbfa5c1b6dbfbf37d6704251749c`.

## Stable API

Header: [AudioBufferPolicy.hpp](../android/native/AudioBufferPolicy.hpp).

```cpp
psrift::AudioBufferPolicy policy;
bool silence = policy.needsBuffer(availableFrames, callbackFrames, sampleRate);
// silence=true: emit a full zeroed output callback and DO NOT pop PCM.
// silence=false: read exactly callbackFrames with the existing ring reader.
// On an unexpected short read, preserve native underrun/missing-frame counters:
policy.shortRead(missingFrames);
```

Use **one policy object per output stream/consumer**, only on its audio callback thread. It has no heap allocation, sleep, clock calls, mutexes or logging. A sample-rate change resets priming and target to20ms, but cumulative evidence is retained. A new stream should get a fresh object; never silently reuse old buffered PCM after format/route teardown.

`availableFrames` must mean audio **actually readable** by the consumer. The pinned chunked ring's producer-side `queued` byte count may include an incomplete unpublished1024-byte chunk. Integration must account for this or conservatively handle the resulting short read via `shortRead()`. This policy does not make a stale count authoritative or permit reading uninitialized PCM.

## Rules and bounds

- Startup is unprimed and accumulates a20ms reservoir before reading.
- Once primed, one complete callback is sufficient for the next read; it does not constantly require the target reservoir.
- If a primed callback lacks a full callback of PCM, enter rebuffering and raise target20→30→40ms.40ms is the hard target ceiling; target does not grow per empty callback and does not automatically decay in this minimal experiment.
- While buffering, consume no PCM and emit an explicitly counted silent callback.
- To avoid waiting indefinitely for a target that a sparse stream never reaches, wait at most40ms of emitted callback frames, then resume as soon as **one full callback** is available. This fallback is counted. Waiting duration is rounded up to callback boundaries; a callback larger than40ms inherently sets a coarser bound.
- With no data or less than one callback, continue counted silence; reading cannot repair absent data. `waitedFrames` saturates at the40ms bound, so a very long outage cannot overflow a counter or cause an unbounded target. After data returns, a full callback can resume immediately if that bound was already reached.
- `shortRead(missingFrames)` records an actual unexpected shortage and rearms30/40ms rebuffering when primed. The caller must retain its native short-read statistics as well; this is not permission to suppress them.
- Invalid rate/callback input never authorizes a PCM pop. Invalid callbacks are counted and no division by zero occurs.

The existing ring remains capped around171ms at48kHz stereo16bit. This policy does not increase ring capacity or introduce an unbounded queue. The target is no more than40ms, aligned with the existing catch-up threshold of low-water>40ms; integration must still verify interactions near that boundary and chunk/callback quantization.

## Latency and accounting trade-off

The policy deliberately adds a20–40ms audio reservoir. It may replace repeated short glitches with fewer contiguous rebuffer gaps, but may also add audio/video skew and more total silence. It cannot guarantee less total lost audio or repair300ms stalls, receive-thread backpressure, decoder errors or packet loss. It is not suitable to present as a free latency improvement.

Always report:

- actual native short-read callbacks and missing frames;
- **intentionalSilenceFrames**, including startup and every full callback suppressed during rebuffer;
- rebufferEvents, bufferingCallbacks and deadlineFallbacks;
- unavailableCallbacks/unavailableFrames as shortage evidence during buffer waits;
- actual unexpected short reads reported through `shortRead()`;
- overflow, catch-up skips, elapsed time and an appropriate audio-rate conversion.

Do not add `unavailableFrames` to `intentionalSilenceFrames`: unavailable frames overlap deliberate silent callbacks. Total emitted silence is intentionalSilenceFrames **plus** actual missing PCM frames from successful-read attempts. Comparing only a reduction in native underflow callbacks would hide the policy's intentional silence and is invalid.

## Deterministic tests

[Test source](../android/native/AudioBufferPolicyTest.cpp) covers startup,20/30/40ms targets, exact callbacks, long outage saturation, full-callback deadline fallback, rate changes, invalid inputs, oversized callbacks and unexpected short reads. Its5s simulations use10ms480-frame packets,5ms240-frame callbacks, bounded8192-frame ring capacity, and predetermined regular/jitter/300ms-outage arrival schedules. Both baseline and policy simulations account for all emitted silence. They do not generate or listen to sound, model Android scheduling or claim that the timeline represents the user's exact network.

Run on a host with g++:

```sh
g++ -std=c++14 -Wall -Wextra -Werror -pedantic -Iandroid/native \
  android/native/AudioBufferPolicyTest.cpp -o /tmp/PsRiftAudioBufferPolicyTest
/tmp/PsRiftAudioBufferPolicyTest
```

**Host validation result:**142 deterministic checks passed using the command above. In the synthetic5s jitter case, baseline emitted480 missing frames, while the policy emitted720 intentional silent frames with0actual short reads. Thus fewer short-read callbacks did not mean less total silence; this experiment is **not adopted into the JNI or installed app**. The300ms outage case still emitted14400silent frames. No Android or audible-quality improvement is established.

## Actual device experiment and rollback

The [earlier diagnostic baseline](evidence/RP6NativeBaseline90.json), [failed buffer experiment](evidence/RP6AudioBufferExperiment90.json) and [immediate baseline rollback sample](evidence/RP6BaselineAfterExperiment90.json) are metric-only records. The experiment actually returned20long schema2 values; its earlier instrumentation header was still hardcoded1, so array length/marker are authoritative and the report generator has since been corrected.

- Earlier baseline:481underflows /81792missing sample frames in89.1s of native observations.
- Experiment:0unexpected short reads, but1505024 intentional silent frames and270rebuffers in80.1s;751overflows. This is not an audio improvement.
- Immediate rollback: schema1 confirmed,18305underflows /3299840missing frames, only69video input calls in80.1s. The serious media starvation persisted without the buffer policy. These runs do not isolate a causal Wi-Fi versus client regression.
- After rollback,12idle ICMP probes to the known gateway showed4.75–9.39ms RTT;12to the authorized PS5 showed5.37–77.27ms. Both had0% loss. This is limited path evidence, not proof of a stream-layer cause.

Host integration checks also passed actual patched-ring partial-publication accounting and2MiB concurrent SPSC data integrity (`python3 scripts/testAudioBufferNative.py`). This does not validate Android scheduling or audible quality. The default build and installed device were restored to the reviewed70a baseline. No buffer-policy binary is adopted.

## Real-device A/B gate before adoption

1. Preserve current diagnostic JNI as control and keep the same profile, RP6 speaker route, console scene and test duration.
2. Build experimental JNI in a separate tree, with these policy counters exposed additively and all existing underrun counters retained.
3. Inspect source/ABI/ELF and run safety checks before installing. Do not interrupt a user's active session.
4. Compare intentional+actual silence, gap distribution, overflow, catch-up, frame pacing and decode waits. Do not compare raw glitch counts alone.
5. Confirm audible result and added A/V skew. Reject/rollback if it only hides glitches, increases lag, or harms stability.

Version publication remains paused. This design does not authorize game-progress input or repeated console rest requests.
