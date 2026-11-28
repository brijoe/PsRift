// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Pure connection policy; wake requests never count as ready acknowledgements. */
public final class ConsoleReadyGate {
    public enum Action { WAIT, WAKE, READY, DIRECT, TIMEOUT, CANCELLED }
    private final long startedAt;
    private boolean standby;
    private boolean ready;
    private boolean cancelled;
    private boolean terminal;
    private long lastWakeAt;
    private int wakeCount;

    public ConsoleReadyGate(long now) { startedAt = now; }
    public void observed(boolean isReady, boolean isStandby) {
        if (terminal || cancelled) return;
        ready |= isReady;
        standby |= isStandby;
    }
    public Action tick(long now) {
        if (cancelled) return Action.CANCELLED;
        if (terminal) return Action.WAIT;
        if (ready) { terminal = true; return Action.READY; }
        long elapsed = Math.max(0, now - startedAt);
        if (elapsed >= 45000) { terminal = true; return Action.TIMEOUT; }
        // If discovery is blocked, leave the actual session to report its connection result.
        if (!standby && elapsed >= 3500) { terminal = true; return Action.DIRECT; }
        if (standby && wakeCount < 3 && (wakeCount == 0 || now - lastWakeAt >= 6000)) {
            lastWakeAt = now; wakeCount++; return Action.WAKE;
        }
        return Action.WAIT;
    }
    public void cancel() { cancelled = true; }
    public int wakeCount() { return wakeCount; }
}
