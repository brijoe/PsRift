// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Decoder-frame readiness only. A protocol handshake is never proof of visible video. */
public final class VideoReadiness {
    public static final long FIRST_FRAME_TIMEOUT_MS = 20000;
    public static final long FRAME_STALL_NOTICE_MS = 5000;
    private long connectedAt = -1;
    private long lastFrameAt = -1;
    private long frames;
    private boolean firstFrame;
    private boolean stopped;

    public void connected(long now) {
        if (!stopped && connectedAt < 0) connectedAt = now;
    }
    /** @return true exactly once, for the first positive decoder-rendered counter. */
    public boolean rendered(long count, long now) {
        if (stopped || count <= 0) return false;
        boolean first = !firstFrame;
        if (first || count > frames) lastFrameAt = now;
        if (count > frames) frames = count;
        firstFrame = true;
        return first;
    }
    public boolean firstFrameTimedOut(long now) {
        return !stopped && !firstFrame && connectedAt >= 0
                && now >= connectedAt && now - connectedAt >= FIRST_FRAME_TIMEOUT_MS;
    }
    public boolean frameCounterStalled(long now) {
        return !stopped && firstFrame && lastFrameAt >= 0
                && now >= lastFrameAt && now - lastFrameAt >= FRAME_STALL_NOTICE_MS;
    }
    public boolean hasFirstFrame() { return firstFrame; }
    public void stop() { stopped = true; }
}
