package com.averia.rcvrswitch;

/** Decides when someone has left the TV's input screen. No Android code, so it can be tested on a computer. */
final class Leaving {
    /** How soon after our switch the TV's input screen must appear to be recognised as such. */
    private static final long LEARN_MS = 3000;
    /** The app that shows HDMI inputs; it differs between TV brands, so it is learned from our own switches. */
    String tvApp;
    private String front = "";
    private boolean covered;

    Leaving(String tvApp) { this.tvApp = tvApp; }

    /** After the TV was turned off or on: that is not leaving. */
    void reset() { front = ""; covered = false; }

    void shown(String app, String screen, long at, long switchedAt, String self) { // for learning only
        if (at >= switchedAt && at <= switchedAt + LEARN_MS && !app.equals(self) && !dream(screen)) tvApp = app;
    }
    /** An app's screen came to the front. Returns true if this completes leaving the input. */
    boolean resumed(String app, String screen) {
        if (dream(screen)) return false;
        front = app;
        boolean left = covered && !app.equals(tvApp); covered = false;
        return left;
    }
    /** An app's screen is fully hidden; a small panel on top of it doesn't count. Returns true if the input was left. */
    boolean stopped(String app) {
        if (tvApp.isEmpty() || !app.equals(tvApp)) return false;
        if (!front.isEmpty() && !front.equals(tvApp)) return true;
        covered = true; return false;
    }
    private static boolean dream(String screen) { return screen != null && screen.startsWith("android.service.dreams."); }
}
