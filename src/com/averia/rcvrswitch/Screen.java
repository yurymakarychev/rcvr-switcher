package com.averia.rcvrswitch;

/** Follows what is on the TV's screen. No Android code, so it can be tested on a computer. */
final class Screen {
    /** How soon after our switch the TV's input screen must appear to count as caused by it. */
    private static final long SWITCH_MS = 3000;
    /** The app that shows HDMI inputs; it differs between TV brands, so it is learned from our own switches. */
    String inputApp;
    private String front = "";
    /** The app that was on the screen before we switched to the receiver. */
    private String previous = "";
    /** The app that was on the screen before the TV's input screen, whatever opened it. */
    private String under = "";
    /** Another HDMI device was turned on, and the input screen has been showing since. */
    private boolean console;
    private boolean covered, known, input, receiver, off;

    Screen(String inputApp) { this.inputApp = inputApp; }

    /** The TV was turned off or on. TVs open and close screens on their own while off; that is not leaving. */
    void power(boolean on) {
        off = !on; covered = false;
        if (off) { front = under = ""; known = input = receiver = console = false; }
    }

    /** The TV was restarted, which closes every screen without recording it. */
    void restarted() { power(false); power(true); }

    /** An app's screen came to the front. Returns true if this completes leaving the input screen. */
    boolean resumed(String app, String screen, long at, long switchedAt, String self) {
        if (screen != null && screen.startsWith("android.service.dreams.")) return false; // screensaver
        boolean ours = at >= switchedAt && at - switchedAt <= SWITCH_MS;
        if (ours && !app.equals(self)) inputApp = app;
        String last = front; front = app;
        boolean isInput = app.equals(inputApp), left = covered && !isInput;
        covered = false;
        if (isInput) {
            if (!ours || input && !receiver) previous = ""; // which input was showing can't be known
            else if (!input) previous = last;
            if (!input) under = last;
            if (ours) console = false;
            known = input = true; receiver = ours;
        }
        else if (left || !input) { known = !inputApp.isEmpty(); input = console = false; } // else it may be a small panel on top
        return left && !off;
    }
    /** An app's screen is fully hidden; a small panel on top of it doesn't count. Returns true if the input was left. */
    boolean stopped(String app) {
        if (inputApp.isEmpty() || !app.equals(inputApp)) return false;
        if (front.isEmpty() || front.equals(inputApp)) { covered = !off; return false; }
        known = true; input = console = false; return !off;
    }
    /** Another HDMI device was just turned on. TVs then show it, also when the receiver was on screen. */
    void deviceTurnedOn() { receiver = false; console = true; }

    /** We switched to the receiver. If the input screen was already showing, the TV doesn't report anything. */
    void switched() {
        if (!input) return;
        if (!receiver) previous = console ? under : "";
        receiver = true; console = false;
    }
    /** Whether the TV shows the receiver, as far as we know: someone may have chosen another input since. */
    boolean showsReceiver() { return known && input && receiver; }
    /** Stands for the receiver in the answer below. */
    static final String RECEIVER = "receiver:";
    /**
     * An HDMI device turned off, so its input shows nothing. Returns what to show instead: the receiver, an app, or ""
     * for the home screen; null to leave the screen alone, e.g. because someone may be watching another device.
     */
    String afterDevice(boolean protectedOn, boolean anotherOn, boolean music) {
        if (!known || !input || off || protectedOn || anotherOn && !receiver) return null;
        return music || receiver ? RECEIVER : console ? under : null;
    }

    /** The app to go back to when the music ends; null if the receiver isn't on the screen because of us, or it isn't known. */
    String back() { return known && input && receiver && !off && !covered && !previous.isEmpty() ? previous : null; }

    /** Whether a protected device that is on may be on the screen. If that can't be known, assume so. */
    boolean mayShowProtected() { return !known || input && !receiver; }
}
