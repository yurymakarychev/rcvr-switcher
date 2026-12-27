package com.averia.rcvrswitch;

/** Decides when music has just started. No Android code, so it can be tested on a computer. */
final class Trigger {
    private boolean known, was;
    private String last = "";

    /** Forget everything, e.g. after the TV was off: music already playing must not steal the screen. */
    void reset() { known = false; was = false; last = ""; }

    /**
     * The TV has just restarted, and Android starts this app up to a minute later. Music that is already playing was
     * started in that minute if its session isn't the last one seen before the restart.
     */
    void resume(String before) { known = true; was = true; last = before; }

    /** How long the music may be paused and still count as the same music for a TV that is off. */
    static final long PAUSE_MS = 10 * 60_000;
    private String quiet = "";
    private long silentAt; // 0: playing, or not read yet
    /** The TV was just turned off. The music of that moment must not turn it on again. */
    void off(String now) { reset(); quiet = now; silentAt = 0; }

    /** Like update, while the TV is off: returns true when music starts that should turn it on. */
    boolean wakes(boolean streaming, boolean ended, String session, long now) {
        if (ended || silentAt != 0 && now - silentAt >= PAUSE_MS) quiet = "";
        if (!known && streaming) quiet = session;
        if (streaming) silentAt = 0; else if (silentAt == 0) silentAt = now;
        return update(streaming, session) && !session.equals(quiet);
    }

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
