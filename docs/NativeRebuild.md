# Android native rebuild (development history)

**Current alignment:** the user requested official Momiji v1.1.5. The packaged ARM64 JNI is the unmodified official artifact (`932bf0dca10e0d9f5443b0f622c3e7aa7f8a7ec45fc9cf283712a6ae1bc9bcdc`), with corresponding source pin `126bb0da0851a6260237cc8fc0b39ebb40a66a62`. The [backend manifest](../android/native/BackendManifest.json) is authoritative. This is not a local v1.1.5 rebuild or patch application. The package built and installed on RP6, the actual installed `base.apk` native-entry hash matched the official artifact, and14backend checks passed. No automatic reconnect, console rest or data clearing was performed; no live playback-improvement claim follows. Upstream v1.1.5 fixes exit freezing/non-response, not proven playback-stutter improvement.

The earlier official v1.1.4 rollback (`19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084`), source-built70a library and buffering experiments below are historical. Their local patches and extra diagnostics are not applied to the current library. Retained rebuild scripts target the previous v1.1.4 pin and must not be automatically applied to v1.1.5 or substituted into the package. Release publication remains paused.

## Toolchain used

The Android backend was rebuilt from pinned Momiji commit `4ffeb8722368002343178c00913c447f33d3f5e7` on ARM64 Ubuntu24.04/proot. It uses **Ubuntu ARM64 Clang18.1.3/LLD18**, with the official NDK r26b (`26.1.10909125`) Android sysroot, compiler-rt and static libc++. This is an adapted cross toolchain, not an invocation of the NDK's x86-64 host compiler and not a bit-identical reproduction of the upstream APK.

Official archive: https://dl.google.com/android/repository/android-ndk-r26b-linux.zip

Repository metadata: https://dl.google.com/android/repository/repository2-1.xml

Expected archive size669320864 bytes; repository SHA1 `fdf33d9f6c1b3f16e5459d53a82c7d2201edbcc4` was verified before extraction. Linux GCC/glibc libraries are not used for the Android target. Dynamic dependencies were checked as Android system libraries only (`liblog`, `libmediandk`, `libandroid`, `libOpenSLES`, `libm`, `libdl`, `libc`); no `libc.so.6` or separately packaged shared libc++ dependency. Android API26, ARM64-v8a, max page size16KiB.

## Build inputs and command

Install host Clang18/LLD18, CMake, Ninja, GNU AArch64 binutils, protoc3.21.12, and Python protobuf4.25.8. Extract verified official NDKr26b. Initialize all pinned submodules.

```sh
python3 scripts/buildNativeArm64.py \
  --ndk /absolute/path/to/android-ndk-r26b \
  --output /new/build/directory
```

The [script](../scripts/buildNativeArm64.py) copies the pinned sources into a new tree, applies the [audio-unlock fix](../patches/momiji-audio-decoder-timeout-unlock.patch) and [additive diagnostics](../patches/momiji-native-diagnostics.patch), builds the complete chiaki-jni target and fixed dependencies, checks its exports/dependencies, then records a manifest. It never changes the vendor submodule or installs/overwrites the packaged library automatically. The script was exercised in a fresh source tree: both patches applied, configuration and most compilation ran, then an interrupted invocation was resumed with `cmake --build` and linked successfully. The fresh-tree stripped hash was `2e8071fe59ed8da96836f3153afae337dca460a9f62a4a9a5ec61e2db9f2d9c2`; it is not substituted for the installed first-build70a artifact, and bit-identical reproduction is not claimed. CMake marks the target through a custom Linux cross-toolchain with explicit ANDROID settings to avoid executing the NDK x86-64 host tools.

The original packaged upstream JNI SHA256 `19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084` was backed up before substitution. The first rebuilt diagnostic JNI (stripped) SHA256 is `70a308ef1e9096f310a05a7341e74637d492b4d908d7d25268532e5971b300f8`.

No keys, credentials or account data are inputs to the native build. Preserve all corresponding source/submodules and patches when distributing it. The version remains development-only; GitHub Release publication is paused.

## Additive diagnostics ABI

The original8-float stats ABI is unchanged. New optional `sessionGetDiagnostics(J[J)I` writes16longs and returns schema1; null/short array/null session returns0. Old JNI libraries without the symbol are treated as unavailable by the Java binding. Counters are cumulative, not reset by reads, and are sampled on the existing native-owner executor. Underruns are actual PCM ring shortfalls, not inferred from the low-water statistic.

| Index | Meaning |
|---:|---|
| 0 | monotonic timestamp, microseconds |
| 1 | audio underflow callbacks |
| 2 | missing audio sample frames (not bytes, not video frames) |
| 3 | audio overflow events |
| 4 | audio overflow bytes |
| 5 | cumulative audio catch-up skipped milliseconds |
| 6 / 7 | audio input-buffer calls / negative failures |
| 8 / 9 | audio input-buffer total / maximum wait microseconds |
| 10 / 11 | video input-buffer calls / negative failures |
| 12 / 13 | video input-buffer total / maximum wait microseconds |
| 14 / 15 | audio / video input-buffer waits over1ms |

No timer, mutex, allocation or log was added to the audio callback for sampling; relaxed cumulative atomic increments/snapshots are used. Reads are not an atomic transaction over every field. Negative dequeue failures are not all necessarily timeouts.

The optional/rejected PCM buffer experiment uses schema2 only when given an array of20longs: indices0–15 remain identical,16=intentional silence sample frames,17=rebuffer events,18=current target ms,19=schema marker2. A16long caller still receives schema1. The Java reader requests20 and truncates to16 when a baseline schema1 library answers, preserving fallback. [Experiment results](AudioBufferExperiment.md) explain why the experimental binary was rolled back.

## First real-device run

RP6 installed the rebuilt JNI with unchanged debug signing/application ID; an actual90s passive connection produced video at about3s, remained non-terminal and disconnected without requesting console rest. Diagnostic schema1 samples prove the new JNI export was executed. Scene was uncontrolled; not a controlled gaming benchmark.

- Whole native-poll summary:89.6s /180samples, mean released-frame fps55.2, actual bitrate6.86Mbps, interval loss mean1.322% / maximum14.286%, decode mean7.79ms / maximum45.24ms, maximum frame gap343.5ms.
- Audio:481underflow callbacks,81792missing sample frames,6overflow events/6016bytes,0catch-up skips.
- Audio input8679calls,0failures, maximum wait3.584ms; video4864calls,0failures, maximum wait15.668ms.

**The audio/video stutter is not resolved by this lock fix.** No audio-input failure occurred in this sample, so the corrected failure branch did not explain its continuing underruns. Built-in speaker quality remains unaccepted; underrun counters give concrete evidence to guide the next buffered-playback/backpressure investigation.
