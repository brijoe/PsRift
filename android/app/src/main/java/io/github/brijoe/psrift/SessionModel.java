package io.github.brijoe.psrift;

/**
 * Thread-safe, offline session policy. No network, credentials or PS5 commands.
 * A backend must acknowledge a StopRequest using its generation before ENDED.
 * All callbacks must carry the generation obtained from the accepted start.
 */
public final class SessionModel {
    public enum State { IDLE, CONNECTING, STREAMING, STOPPING, ENDED, ERROR }
    public enum Panel { NONE, QUICK, TOUCHPAD, PICTURE, END, REST_CONFIRM }
    public enum Picture { SMOOTH, BALANCED, SHARP }
    /** Safe UI codes only; never put server text or credentials in the model. */
    public enum ErrorCode { NONE, TIMEOUT, UNAVAILABLE, CONNECTION_FAILED, DECODE_FAILED, UNKNOWN }

    /** Simulation request only, not proof that a real console has stopped or slept. */
    public static final class StopRequest {
        public final boolean rest;
        public final long generation;

        private StopRequest(boolean rest, long generation) {
            this.rest = rest;
            this.generation = generation;
        }
    }

    private State state = State.IDLE;
    private Panel panel = Panel.NONE;
    private Picture picture = Picture.BALANCED;
    private ErrorCode errorCode = ErrorCode.NONE;
    private long generation;
    private int stage;
    private boolean disposed;

    public synchronized State getState() { return state; }
    public synchronized Panel getPanel() { return panel; }
    public synchronized Picture getPicture() { return picture; }
    public synchronized ErrorCode getErrorCode() { return errorCode; }
    public synchronized long getGeneration() { return generation; }
    public synchronized int getStage() { return stage; }
    public synchronized boolean isDisposed() { return disposed; }

    /** Game input is allowed only in unobstructed streaming, never in a panel. */
    public synchronized boolean isInputLocked() {
        return disposed || state != State.STREAMING || panel != Panel.NONE;
    }

    /** Reject duplicate starts, including a start while stopping. */
    public synchronized boolean start() {
        if (disposed || (state != State.IDLE && state != State.ENDED && state != State.ERROR)) return false;
        generation++;
        stage = 0;
        panel = Panel.NONE;
        errorCode = ErrorCode.NONE;
        state = State.CONNECTING;
        return true;
    }

    /** Stages 0..3 are monotonic; repeated stages are accepted idempotently. */
    public synchronized boolean simulateStage(long eventGeneration, int nextStage) {
        if (!isCurrentConnecting(eventGeneration) || nextStage < stage || nextStage > 3) return false;
        stage = nextStage;
        return true;
    }

    /** Complete only after stage 3; stale callbacks cannot resurrect a session. */
    public synchronized boolean simulateConnected(long eventGeneration) {
        if (!isCurrentConnecting(eventGeneration) || stage != 3) return false;
        state = State.STREAMING;
        return true;
    }

    public synchronized boolean simulateError(long eventGeneration, ErrorCode code) {
        if (disposed || eventGeneration != generation || code == null || code == ErrorCode.NONE
                || (state != State.CONNECTING && state != State.STREAMING)) return false;
        errorCode = code;
        panel = Panel.NONE;
        state = State.ERROR;
        return true;
    }

    public synchronized StopRequest cancel() {
        if (disposed || state != State.CONNECTING) return null;
        return beginStop(false);
    }

    /** Pause invalidates callbacks, clears panels and never requests console rest. */
    public synchronized StopRequest pause() {
        if (disposed || (state != State.CONNECTING && state != State.STREAMING && state != State.STOPPING)) return null;
        return beginStop(false);
    }

    public synchronized boolean simulateStopped(long eventGeneration) {
        if (disposed || state != State.STOPPING || eventGeneration != generation) return false;
        state = State.ENDED;
        return true;
    }

    public synchronized boolean openQuickPanel() {
        if (!canOpenPanel() || panel != Panel.NONE) return false;
        panel = Panel.QUICK;
        return true;
    }

    public synchronized boolean openQuick() { return openQuickPanel(); }

    public synchronized boolean openTouchpad() { return openChild(Panel.TOUCHPAD); }
    public synchronized boolean openPicture() { return openChild(Panel.PICTURE); }
    public synchronized boolean openEnd() { return openChild(Panel.END); }

    /** Requesting rest only opens confirmation; it sends no stop request. */
    public synchronized boolean requestRest() {
        if (!canOpenPanel() || panel != Panel.END) return false;
        panel = Panel.REST_CONFIRM;
        return true;
    }

    public synchronized StopRequest confirmRest() {
        if (!canOpenPanel() || panel != Panel.REST_CONFIRM) return null;
        return beginStop(true);
    }

    public synchronized StopRequest disconnect() {
        if (!canOpenPanel() || panel != Panel.END) return null;
        return beginStop(false);
    }

    /** Back navigates panels only. Caller uses cancel() on the connection page. */
    public synchronized boolean back() {
        if (!canOpenPanel()) return false;
        switch (panel) {
            case REST_CONFIRM: panel = Panel.END; return true;
            case END:
            case TOUCHPAD:
            case PICTURE: panel = Panel.QUICK; return true;
            case QUICK: panel = Panel.NONE; return true;
            default: return false;
        }
    }

    /** Explicit resume bypasses panel hierarchy without ending the stream. */
    public synchronized boolean resumeStream() {
        if (!canOpenPanel() || panel == Panel.NONE) return false;
        panel = Panel.NONE;
        return true;
    }

    /** Preference only: does not reconnect or claim to change a real decoder. */
    public synchronized boolean setPicture(Picture value) {
        if (disposed || value == null) return false;
        picture = value;
        return true;
    }

    /** Permanent terminal lifecycle boundary, invalidating all pending callbacks. */
    public synchronized boolean dispose() {
        if (disposed) return false;
        generation++;
        disposed = true;
        panel = Panel.NONE;
        state = State.ENDED;
        return true;
    }

    private boolean isCurrentConnecting(long eventGeneration) {
        return !disposed && state == State.CONNECTING && generation == eventGeneration;
    }

    private boolean canOpenPanel() {
        return !disposed && state == State.STREAMING;
    }

    private boolean openChild(Panel value) {
        if (!canOpenPanel() || panel != Panel.QUICK) return false;
        panel = value;
        return true;
    }

    private StopRequest beginStop(boolean rest) {
        generation++;
        panel = Panel.NONE;
        state = State.STOPPING;
        errorCode = ErrorCode.NONE;
        return new StopRequest(rest, generation);
    }
}
