package com.averia.rcvrswitch;

/** Decides when a new stream has started. No Android code, so it can be tested on a computer. */
final class Trigger {
    /** Silence needed before a stream counts as new; ignores short gaps between songs. */
    static final long REARM_MS = 10_000;
    private boolean known, armed;
    private long idleSince = -1;

    /** Forget everything, e.g. after the TV was off: music already playing must not steal the screen. */
    void reset() { known = false; armed = false; idleSince = -1; }

    /** Someone just turned switching on: music that is already playing counts as new. */
    void arm() { known = true; armed = true; idleSince = -1; }

    /** Feed one reading; returns true exactly once for each new stream. */
    boolean update(boolean streaming, long nowMs) {
        if (!known) { known = true; armed = !streaming; idleSince = streaming ? -1 : nowMs; return false; }
        if (streaming) {
            boolean fire = armed;
            armed = false; idleSince = -1;
            return fire;
        }
        if (idleSince < 0) idleSince = nowMs;
        if (nowMs - idleSince >= REARM_MS) armed = true;
        return false;
    }
}
