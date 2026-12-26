package com.averia.rcvrswitch;

/** Decides when music has just started. No Android code, so it can be tested on a computer. */
final class Trigger {
    private boolean known, was;
    private String last = "";

    /** Forget everything, e.g. after the TV was off: music already playing must not steal the screen. */
    void reset() { known = false; was = false; last = ""; }

    /** Someone just turned switching on: music that is already playing counts as new. */
    void arm() { known = true; was = false; }

    /**
     * Feed one reading; returns true exactly once each time music starts. The session changes with the source, and
     * with each AirPlay connection, so one phone taking over from another is noticed even without a pause between them.
     */
    boolean update(boolean streaming, String session) {
        boolean fire = known && streaming && (!was || !session.equals(last));
        known = true; was = streaming;
        if (streaming) last = session;
        return fire;
    }
}
