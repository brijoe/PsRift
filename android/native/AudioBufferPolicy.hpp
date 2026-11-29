// SPDX-License-Identifier: AGPL-3.0-only
#pragma once

#include <cstdint>
#include <limits>

namespace psrift {

/** Consumer-thread-only PCM startup/rebuffer policy. No allocation, locks or clock.
 *
 * needsBuffer() returns true iff the caller must emit an entire silent callback
 * and MUST NOT pop PCM. Every such callback is included in intentionalSilenceFrames.
 * availableFrames must describe PCM actually readable by the single consumer.
 * The caller remains responsible for recording/zero-filling any unexpected short
 * read after a false return, and notifying shortRead() about that underrun.
 *
 * This exchanges an intentional 20--40 ms reservoir for potentially fewer broken
 * callbacks. It cannot repair lost packets, decoder failures, or long stalls.
 */
class AudioBufferPolicy final {
public:
    static constexpr std::uint32_t InitialTargetMs = 20;
    static constexpr std::uint32_t TargetStepMs = 10;
    static constexpr std::uint32_t MaximumTargetMs = 40;
    static constexpr std::uint32_t MaximumWaitMs = 40;

    bool needsBuffer(std::uint64_t availableFrames,
                     std::uint32_t callbackFrames,
                     std::uint32_t sampleRate) noexcept {
        if (sampleRate == 0 || callbackFrames == 0) {
            // Invalid configuration is never permission to read. Count silence,
            // but do not divide, adapt target, or interpret invalid rate as time.
            invalidCallbacks_ = add(invalidCallbacks_, 1);
            intentionalSilenceFrames_ = add(intentionalSilenceFrames_, callbackFrames);
            return true;
        }
        if (sampleRate_ != sampleRate) resetRate(sampleRate);

        if (primed_) {
            if (availableFrames >= callbackFrames) return false;
            enterRebuffer();
        }

        const auto required = max(targetFrames(), callbackFrames);
        const bool fullReservoir = availableFrames >= required;
        // A finite wait cannot require unavailable data forever. After at most
        // MaximumWaitMs (rounded to whole callbacks), accept one whole callback.
        // With no/partial callback data we MUST continue silence: reading it would
        // only manufacture a short read. Saturated waitedFrames avoids overflow.
        const bool boundedFallback = waitedFrames_ >= framesForMs(MaximumWaitMs)
            && availableFrames >= callbackFrames;
        if (fullReservoir || boundedFallback) {
            primed_ = true;
            if (!fullReservoir) deadlineFallbacks_ = add(deadlineFallbacks_, 1);
            waitedFrames_ = 0;
            return false;
        }

        intentionalSilenceFrames_ = add(intentionalSilenceFrames_, callbackFrames);
        bufferingCallbacks_ = add(bufferingCallbacks_, 1);
        if (availableFrames < callbackFrames) {
            unavailableCallbacks_ = add(unavailableCallbacks_, 1);
            unavailableFrames_ = add(unavailableFrames_, callbackFrames - availableFrames);
        }
        const auto limit = framesForMs(MaximumWaitMs);
        waitedFrames_ = min(limit, add(waitedFrames_, callbackFrames));
        return true;
    }

    /** Call only for an actual short read after needsBuffer returned false.
     * Actual missing frames are separate from deliberate whole silent callbacks.
     * Caller must keep its existing PCM underrun counters too.
     */
    void shortRead(std::uint32_t missingFrames) noexcept {
        if (missingFrames == 0) return;
        unexpectedShortReads_ = add(unexpectedShortReads_, 1);
        unexpectedMissingFrames_ = add(unexpectedMissingFrames_, missingFrames);
        if (primed_) enterRebuffer();
    }

    bool primed() const noexcept { return primed_; }
    std::uint32_t targetMs() const noexcept { return targetMs_; }
    std::uint64_t targetFrames() const noexcept { return framesForMs(targetMs_); }
    std::uint64_t waitedFrames() const noexcept { return waitedFrames_; }
    std::uint64_t intentionalSilenceFrames() const noexcept { return intentionalSilenceFrames_; }
    std::uint64_t bufferingCallbacks() const noexcept { return bufferingCallbacks_; }
    std::uint64_t rebufferEvents() const noexcept { return rebufferEvents_; }
    std::uint64_t unavailableCallbacks() const noexcept { return unavailableCallbacks_; }
    std::uint64_t unavailableFrames() const noexcept { return unavailableFrames_; }
    std::uint64_t deadlineFallbacks() const noexcept { return deadlineFallbacks_; }
    std::uint64_t unexpectedShortReads() const noexcept { return unexpectedShortReads_; }
    std::uint64_t unexpectedMissingFrames() const noexcept { return unexpectedMissingFrames_; }
    std::uint64_t invalidCallbacks() const noexcept { return invalidCallbacks_; }
    std::uint64_t formatResets() const noexcept { return formatResets_; }

private:
    bool primed_ = false;
    std::uint32_t sampleRate_ = 0;
    std::uint32_t targetMs_ = InitialTargetMs;
    std::uint64_t waitedFrames_ = 0;
    std::uint64_t intentionalSilenceFrames_ = 0;
    std::uint64_t bufferingCallbacks_ = 0;
    std::uint64_t rebufferEvents_ = 0;
    std::uint64_t unavailableCallbacks_ = 0;
    std::uint64_t unavailableFrames_ = 0;
    std::uint64_t deadlineFallbacks_ = 0;
    std::uint64_t unexpectedShortReads_ = 0;
    std::uint64_t unexpectedMissingFrames_ = 0;
    std::uint64_t invalidCallbacks_ = 0;
    std::uint64_t formatResets_ = 0;

    static std::uint64_t add(std::uint64_t a, std::uint64_t b) noexcept {
        return b > std::numeric_limits<std::uint64_t>::max() - a
            ? std::numeric_limits<std::uint64_t>::max() : a + b;
    }
    static std::uint64_t min(std::uint64_t a, std::uint64_t b) noexcept { return a < b ? a : b; }
    static std::uint64_t max(std::uint64_t a, std::uint64_t b) noexcept { return a > b ? a : b; }
    std::uint64_t framesForMs(std::uint32_t ms) const noexcept {
        return (static_cast<std::uint64_t>(sampleRate_) * ms + 999) / 1000;
    }
    void resetRate(std::uint32_t sampleRate) noexcept {
        if (sampleRate_ != 0) formatResets_ = add(formatResets_, 1);
        sampleRate_ = sampleRate;
        primed_ = false;
        targetMs_ = InitialTargetMs;
        waitedFrames_ = 0;
    }
    void enterRebuffer() noexcept {
        primed_ = false;
        waitedFrames_ = 0;
        targetMs_ = static_cast<std::uint32_t>(min(MaximumTargetMs, targetMs_ + TargetStepMs));
        rebufferEvents_ = add(rebufferEvents_, 1);
    }
};

} // namespace psrift
