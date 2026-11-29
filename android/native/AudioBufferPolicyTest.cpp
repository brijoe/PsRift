// SPDX-License-Identifier: AGPL-3.0-only
#include "AudioBufferPolicy.hpp"
#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <iostream>
#include <vector>

static unsigned checks = 0;
static void check(bool condition, const char *message) {
    ++checks;
    if (!condition) { std::cerr << "FAIL: " << message << '\n'; std::exit(1); }
}

struct Result {
    std::uint64_t shortReads = 0, actualMissing = 0, deliberateSilence = 0;
    std::uint64_t overflow = 0, rebuffer = 0, remaining = 0;
    std::uint64_t totalSilence() const { return actualMissing + deliberateSilence; }
};
// 48kHz, 5ms callbacks, 10ms packets. The simulator counts ALL emitted silence,
// including startup/rebuffer, so a smaller underrun event count cannot hide gaps.
static Result simulate(const std::vector<unsigned> &arrivalMs, bool policyEnabled,
                       unsigned durationMs) {
    constexpr std::uint32_t rate = 48000, callback = 240;
    constexpr std::uint64_t packet = 480, capacity = 8192;
    psrift::AudioBufferPolicy policy;
    Result result;
    std::uint64_t queued = 0;
    std::size_t next = 0;
    for (unsigned now = 0; now < durationMs; now += 5) {
        while (next < arrivalMs.size() && arrivalMs[next] <= now) {
            const auto pushed = std::min(packet, capacity - queued);
            queued += pushed; result.overflow += packet - pushed; ++next;
        }
        if (policyEnabled && policy.needsBuffer(queued, callback, rate)) {
            // No ring read when buffering. Silence is measured by policy.
            continue;
        }
        const auto popped = std::min<std::uint64_t>(queued, callback);
        queued -= popped;
        if (popped < callback) {
            ++result.shortReads; result.actualMissing += callback - popped;
            if (policyEnabled) policy.shortRead(static_cast<std::uint32_t>(callback - popped));
        }
    }
    result.deliberateSilence = policy.intentionalSilenceFrames();
    result.rebuffer = policy.rebufferEvents(); result.remaining = queued;
    check(queued <= capacity, "ring remains bounded");
    if (policyEnabled) check(policy.targetMs() <= 40, "simulation target bounded");
    return result;
}

int main() {
    using psrift::AudioBufferPolicy;
    AudioBufferPolicy p;
    check(!p.primed() && p.targetMs() == 20, "starts unprimed at 20ms");
    check(p.needsBuffer(0, 240, 48000), "empty startup is silent");
    check(p.intentionalSilenceFrames() == 240 && p.unavailableFrames() == 240,
          "intentional and actual shortage evidence retained");
    check(p.needsBuffer(720, 240, 48000), "15ms is below startup target");
    check(!p.needsBuffer(960, 240, 48000) && p.primed(), "20ms primes startup");
    check(!p.needsBuffer(240, 240, 48000), "primed exact callback playable");
    check(p.needsBuffer(0, 240, 48000) && p.targetMs() == 30 && p.rebufferEvents() == 1,
          "first starvation adapts to 30ms");
    check(!p.needsBuffer(1440, 240, 48000), "30ms reservoir resumes");
    check(p.needsBuffer(0, 240, 48000) && p.targetMs() == 40, "second starvation reaches 40ms");
    check(!p.needsBuffer(1920, 240, 48000), "40ms primes");
    for (int n = 0; n < 100; ++n) {
        check(p.needsBuffer(0, 240, 48000), "repeated empty callbacks stay silent");
    }
    check(p.targetMs() == 40 && p.rebufferEvents() == 3, "continuous outage is one event, not callback events");
    check(p.waitedFrames() == 1920, "waiting counter saturates at 40ms");
    check(!p.needsBuffer(240, 240, 48000) && p.deadlineFallbacks() == 1,
          "one full callback resumes after bounded wait");
    p.shortRead(48);
    check(!p.primed() && p.targetMs() == 40 && p.unexpectedMissingFrames() == 48,
          "unexpected ring short-read is retained and rearms bounded policy");
    const auto before = p.rebufferEvents(); p.shortRead(0);
    check(p.rebufferEvents() == before, "zero short-read is no-op");
    check(!p.needsBuffer(882, 220, 44100) && p.targetFrames() == 882 && p.targetMs() == 20,
          "sample rate reset uses new 20ms frame count");
    check(p.formatResets() == 1, "format reset is observable");
    AudioBufferPolicy invalid;
    check(invalid.needsBuffer(9999, 240, 0) && invalid.invalidCallbacks() == 1,
          "zero rate fails safely with silence");
    check(invalid.intentionalSilenceFrames() == 240, "invalid-config silence included");
    check(invalid.needsBuffer(0, 0, 48000), "zero callback never reads");
    AudioBufferPolicy oversize;
    check(!oversize.needsBuffer(2400, 2400, 48000), "large callback requires at least its own frame count");
    AudioBufferPolicy tiny;
    for (int i = 0; i < 8; ++i) check(tiny.needsBuffer(240, 240, 48000), "finite startup wait");
    check(!tiny.needsBuffer(240, 240, 48000) && tiny.deadlineFallbacks() == 1,
          "sparse stream is not blocked forever below reservoir target");

    std::vector<unsigned> regular, jitter, outage;
    for (unsigned time = 0; time < 5000; time += 10) {
        regular.push_back(time);
        jitter.push_back(time + ((time / 10) % 7 == 0 ? 15 : 0));
        if (time < 1500 || time >= 1800) outage.push_back(time);
    }
    std::sort(jitter.begin(), jitter.end());
    auto steady = simulate(regular, true, 5000);
    check(steady.shortReads == 0 && steady.rebuffer == 0, "regular stream has only bounded startup silence");
    check(steady.deliberateSilence <= 960, "startup silence stays within 20ms on regular arrivals");
    auto raw = simulate(jitter, false, 5000), buffered = simulate(jitter, true, 5000);
    check(buffered.shortReads <= raw.shortReads, "modest jitter does not increase actual short reads");
    check(buffered.totalSilence() > 0, "startup/rebuffer silence not hidden");
    auto gap = simulate(outage, true, 5000);
    check(gap.rebuffer > 0 && gap.totalSilence() >= 48 * 250,
          "300ms outage remains materially audible, not hidden by reservoir");
    std::cout << "Synthetic 5s jitter: baseline shortReads=" << raw.shortReads
              << " silenceFrames=" << raw.totalSilence()
              << "; policy shortReads=" << buffered.shortReads
              << " intentionalSilenceFrames=" << buffered.deliberateSilence
              << " actualMissingFrames=" << buffered.actualMissing
              << " totalSilenceFrames=" << buffered.totalSilence()
              << " remainingQueuedFrames=" << buffered.remaining << '\n';
    std::cout << "Synthetic 300ms outage: rebufferEvents=" << gap.rebuffer
              << " totalSilenceFrames=" << gap.totalSilence() << '\n';
    std::cout << "AudioBufferPolicyTest: " << checks << " deterministic checks passed. Not Android/audio acceptance.\n";
}
