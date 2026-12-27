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
    private boolean covered, known, input, receiver, off;

    Screen(String inputApp) { this.inputApp = inputApp; }

    /** The TV was turned off or on. TVs open and close screens on their own while off; that is not leaving. */
    void power(boolean on) {
        off = !on; covered = false;
        if (off) { front = ""; known = input = receiver = false; }
    }

    /** The TV was restarted, which closes every screen without recording it. */
    void restarted() { power(false); power(true); }

    /** An app's screen came to the front. Returns true if this completes leaving the input screen. */
    boolean resumed(String app, String screen, long at, long switchedAt, String self) {
        if (screen != null && screen.startsWith("android.service.dreams.")) return false; // screensaver
        boolean ours = at >= switchedAt && at - switchedAt <= SWITCH_MS;
        if (ours && !app.equals(self)) inputApp = app;
        String under = front; front = app;
        boolean isInput = app.equals(inputApp), left = covered && !isInput;
        covered = false;
        if (isInput) {
            if (!ours || input && !receiver) previous = ""; // which input was showing can't be known
            else if (!input) previous = under;
            known = input = true; receiver = ours;
        }
        else if (left || !input) { known = !inputApp.isEmpty(); input = false; } // else it may be a small panel on top
        return left && !off;
    }
    /** An app's screen is fully hidden; a small panel on top of it doesn't count. Returns true if the input was left. */
    boolean stopped(String app) {
        if (inputApp.isEmpty() || !app.equals(inputApp)) return false;
        if (front.isEmpty() || front.equals(inputApp)) { covered = !off; return false; }
        known = true; input = false; return !off;
    }
    /** A protected device was just turned on. TVs then show it, also when the receiver was on screen. */
    void protectedTurnedOn() { receiver = false; }

    /** The app to go back to when the music ends; null if the receiver isn't on the screen because of us, or it isn't known. */
    String back() { return known && input && receiver && !off && !covered && !previous.isEmpty() ? previous : null; }

    /** Whether a protected device that is on may be on the screen. If that can't be known, assume so. */
    boolean mayShowProtected() { return !known || input && !receiver; }
}
