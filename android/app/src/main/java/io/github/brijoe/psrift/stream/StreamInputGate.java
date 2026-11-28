// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

/** Local routing policy only; this class never sends controller input. */
public final class StreamInputGate {
    private boolean focused;
    private boolean connected;
    private boolean stopped;
    private boolean modal;

    public void setFocused(boolean value) { focused = value; }
    public void setConnected(boolean value) { connected = value; }
    public void setModal(boolean value) { modal = value; }
    public void stop() { stopped = true; connected = false; }
    public boolean allowsGameplay() { return focused && connected && !modal && !stopped; }
}
