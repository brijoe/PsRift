# Chiaki-ng → Android strategy review (read-only)

## Scope and fixed sources

- Active PsRift native baseline: official unmodified Momiji1.1.5, source `126bb0da0851a6260237cc8fc0b39ebb40a66a62`, JNI SHA256 `932bf0dca10e0d9f5443b0f622c3e7aa7f8a7ec45fc9cf283712a6ae1bc9bcdc`.
- Reviewed desktop/shared-core baseline: [Chiaki-ng v1.10.1](https://github.com/chiaki-ng/chiaki-ng/tree/v1.10.1), commit `f30da0aaeb96fc0026cc03683153f682352e7d7c`.
- This is a source-difference review. No strategy was ported, no new JNI was built/substituted, and no device session was started for the review. Source differences do not prove a particular cause of the user's stutter.

The1.1.5 upgrade's complete non-device regression was rerun:19/19requested gates passed including Android build, historical native fault tests and Linux UI checks. This is not playback/audio acceptance.

## Findings

### 1. Video packet reordering is a real shared-core difference

[Chiaki-ng takion.c](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/lib/src/takion.c) defines a64-entry video AV reorder queue and a16000µs missing-head wait budget. `takion_av_queue_flush_with_timeout` pulls ordered packets, skips a missing burst after its bounded budget, and `takion_av_queues_next_timeout_ms` constrains the receive wait so a gap can expire even without another packet arriving. Buffer ownership transfers to queued entries and is released on delivery/drop/teardown.

Momiji1.1.5 [takion.c](../vendor/momiji/lib/src/takion.c) dispatches parsed AV directly; it does not contain that video queue/time-budget machinery. This logic is in the shared C receiver, not tied to Vulkan or FFmpeg. It is a plausible Android-port candidate, but needs the corresponding `ChiakiTakion` fields, reorder-queue API changes, timer/ownership cleanup and malformed-packet tests. Copying only the queue size or delaying every packet would not reproduce the upstream policy.

### 2. Keyframe recovery is more than a render setting

[Chiaki-ng videoreceiver.c](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/lib/src/videoreceiver.c) maintains waiting-for-IDR state under its mutex. When enabled by `enable_idr_on_fec_failure`, FEC failure sends a keyframe request, dependent P-frames are skipped while waiting, and the request is retried about every1000ms when the recovery paths execute. Arrival of the parsed I-frame clears waiting state. This can prevent a permanently unrecoverable reference chain, not guarantee the next frame arrives within1s.

Momiji1.1.5 does not have that full waiting/retry path. Porting requires connect-info/session flags, video-receiver state/lifecycle and stream-connection IDR request support together. It is shared-core logic and is not inherently desktop-only. It must not be presented as a Java toggle before the native route exists. The current Android JNI zero-initializes connect info and has no field assignment for this new flag, so importing the C path without explicit enablement would leave it inactive. The video callback signatures themselves match; the adaptation is flag/event/error plumbing, not a need to pretend the callback ABI differs. Retry checks execute on further FEC/P-frame processing, not on an independent timer: complete video silence does not guarantee a request every second. Momiji already has missing-reference substitution and corrupt-frame reports; those are not new candidates.

### 3. Frame-unit validation has a concrete boundary difference

In [Momiji frameprocessor.c](../vendor/momiji/lib/src/frameprocessor.c), `chiaki_frame_processor_put_unit` checks `unit_index > unit_slots_size` before indexing `unit_slots + unit_index`. Equality is not rejected there. [Chiaki-ng frameprocessor.c](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/lib/src/frameprocessor.c) rejects both `unit_index >= packet.units_in_frame_total` and `unit_index >= unit_slots_size` before access.

This is a focused bounds-hardening candidate, independent of desktop rendering. Source review identifies an unsafe boundary, not evidence that malformed input triggered the user's playback issue. It is not silently patched into the current official library.

`python3 scripts/testFrameUnitBounds.py` now compiles the exact current function with small host API doubles. A physically allocated sentinel beyond the declared logical slot count demonstrates that equality is wrongly accepted without performing an actual out-of-allocation access. The candidate guards reject equal logical bounds, a packet-count inconsistency, and duplicate/empty/oversize/outside units while retaining a valid unit. This host regression passes and is included in non-device gates. It does not apply a patch to vendor or the packaged so, and does not prove this condition occurred during the user's stuttering session.

### 4. Audio jitter handling requires decoder cooperation

[Chiaki-ng audioreceiver.c](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/lib/src/audioreceiver.c) adds an8-slot compressed-audio jitter buffer with a3-frame prefill, sequence-aware delivery/deduplication and explicit missing-frame delivery via `frame_cb(NULL,0,...)`. It removes delivered owned buffers and invokes the frame callback outside the receiver mutex. This differs from the current Momiji receiver's immediate older/newer-frame handling.

The important adaptation boundary is [Chiaki-ng opusdecoder.c](https://github.com/chiaki-ng/chiaki-ng/blob/v1.10.1/lib/src/opusdecoder.c): it passes the null input to `opus_decode` so packet-loss concealment can produce PCM. Momiji's Android [audio-decoder.c](../vendor/momiji/android/app/src/main/cpp/audio-decoder.c) processes input only inside `while(buf_size > 0)`; aNULL/zero-length concealment signal would produce no decoded audio there. Therefore copying audioreceiver alone would not deliver the upstream recovery behavior. A tested decoder bridge or a properly integrated libopus path would be necessary, with output sample-count and header/route lifetime correctness checked.

Its delivery loop is arrival/sequence driven, not a separate real-time audio scheduler;8slots and3frames cannot be translated into a fixed millisecond latency without the negotiated audio frame duration. Copying the prefill constant is not a complete audio pacing implementation.

This is compressed-packet jitter/concealment logic, **not** the rejected consumer-side PCM buffering experiment. The previous experiment does not validate or disprove it. No reservoir can recreate arbitrary lost audio or provide a free latency improvement.

### 5. Retransmit-buffer lifecycle and capacity changed

Chiaki-ng moves the send-buffer capacity to `CHIAKI_TAKION_SEND_BUFFER_SIZE`1024 and keeps the acknowledgment array consistent. It wraps send-buffer use with an active-state mutex to avoid use after receive-thread teardown. Momiji retains a16-entry local constant. Capacity alone should not be copied without matching acknowledgment handling, allocation limits and lifecycle guards. These reliable-message semantics are not equivalent to retransmitting every video UDP packet, and a larger buffer is not automatically lower latency.

## Candidate order, not permission to replace the library

1. Minimal frame-unit boundary validation with malformed/exact-limit tests.
2. Shared-core video IDR recovery and bounded packet reordering as separate, complete dependency sets, with no unbounded queues.
3. Audio jitter/concealment only after deciding how Android decoder semantics preserve missing-frame recovery and actual output counters.
4. Reliable send-buffer lifecycle/capacity as an independently tested change.

Any eventual trial needs an explicit experimental build separate from official1.1.5, matching profile/codec and a known rollback, and genuine frame-gap/audio-silence/latency validation. The user's current request was to align official1.1.5, **not to apply this review's candidates automatically**. GitHub Release publication remains paused.
