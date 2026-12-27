package com.averia.rcvrswitch;

import java.util.Set;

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
    /** The receiver was showing, by our best guess, when that device came on. */
    private boolean overReceiver;
    private boolean covered, known, input, receiver, off;
    /** The TV reports its screensaver as if it was turned off. What was on the screen is kept, because it is still there underneath. */
    private boolean dreaming, waking;
    private Runnable awake;
    /** When we went to the home screen after the music, which app that is, and whether anything else was opened since. */
    private long homeAt = Long.MAX_VALUE;
    private String home = "";
    private boolean used;
    /** The port the receiver is on, and the one the TV says it is showing: "" if it doesn't say. Without that, "receiver" is our best guess. */
    private String receiverPort = "", port = "";

    Screen(String inputApp) { this.inputApp = inputApp; }

    /** The TV was turned off or on. TVs open and close screens on their own while off; that is not leaving. */
    void power(boolean on) {
        off = !on; covered = false; waking = on && dreaming; dreaming = false;
        if (off) {
            String f = front, u = under; boolean k = known, i = input, r = receiver, c = console, o = overReceiver;
            awake = () -> { front = f; under = u; known = k; input = i; receiver = r; console = c; overReceiver = o; };
            front = under = ""; known = input = receiver = console = overReceiver = false; }
    }

    /** The TV was restarted, which closes every screen without recording it. */
    void restarted() { power(false); awake = null; power(true); }

    /** We are going to the home screen because the music is over. */
    void goingHome(long at) { homeAt = at; home = ""; used = false; }
    /** Whether someone has opened something since then. */
    boolean usedSince() { return used; }

    /** An app's screen came to the front. Returns true if this completes leaving the input screen. */
    boolean resumed(String app, String screen, long at, long switchedAt, String self) {
        if (screen != null && screen.startsWith("android.service.dreams.")) { // screensaver
            if (off && awake != null) { awake.run(); off = false; dreaming = true; }
            return false;
        }
        boolean back = (dreaming || waking) && app.equals(front); dreaming = waking = false;
        if (back) return false; // the screensaver is gone, and the same screen is there again
        if (at >= homeAt) { // the first to appear is the home screen itself, unless it takes unusually long
            if (home.isEmpty() && at - homeAt <= 5000) home = app; else if (!app.equals(home) || at - homeAt > 5000) used = true;
        }
        boolean ours = at >= switchedAt && at - switchedAt <= SWITCH_MS;
        if (ours && !app.equals(self)) inputApp = app;
        String last = front; front = app; overReceiver = false;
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
        if (dreaming || inputApp.isEmpty() || !app.equals(inputApp)) return false;
        if (front.isEmpty() || front.equals(inputApp)) { covered = !off; return false; }
        known = true; input = console = false; return !off;
    }
    /** Another HDMI device was just turned on. TVs then show it, also when the receiver was on screen. */
    void deviceTurnedOn() { overReceiver |= input && receiver; receiver = false; console = true; }

    /** We switched to the receiver. If the input screen was already showing, the TV doesn't report anything. */
    void switched(boolean fromDeadInput) {
        if (!input) return;
        if (!onReceiver()) previous = console || fromDeadInput ? under : "";
        receiver = true; console = false;
        if (sure()) port = receiverPort;
    }

    /**
     * The TV said which port it shows; "" when it left its inputs, null for one it can't name. Not every TV does this.
     * Returns true if it went from the receiver straight to another input.
     */
    boolean announced(String now, String receiverPort) {
        this.receiverPort = receiverPort;
        // The TV may not have said anything yet, e.g. because this app has just started.
        boolean was = sure() ? port.equals(receiverPort) : input && (receiver || overReceiver);
        overReceiver = false;
        boolean moved = was && (now == null || !now.isEmpty() && !now.equals(receiverPort));
        if (now == null) receiver = false;
        port = now == null ? "" : now;
        return moved;
    }
    /** Forget what the TV said, e.g. because it was turned off. */
    void unsure() { port = ""; }
    /** Whether the TV itself told which port it shows. */
    boolean sure() { return !port.isEmpty(); }
    private boolean onReceiver() { return sure() ? port.equals(receiverPort) : receiver; }

    /** Whether the TV shows the given port, or may show it. */
    boolean mayShow(String device) { return known && input && !off && (sure() ? port.equals(device) : !receiver); }

    /** Whether the TV shows the receiver, as far as we know: someone may have chosen another input since. */
    boolean showsReceiver() { return known && input && onReceiver(); }
    /** Stands for the receiver in the answer below. */
    static final String RECEIVER = "receiver:";
    /**
     * An HDMI device turned off, so its input shows nothing. Returns what to show instead: the receiver, an app, or ""
     * for the home screen; null to leave the screen alone, e.g. because someone may be watching another device.
     */
    String afterDevice(String device, boolean protectedOn, boolean anotherOn, boolean music) {
        if (!known || !input || off) return null;
        if (sure()) return !port.equals(device) ? null : music ? RECEIVER : under;
        if (protectedOn || anotherOn && !receiver) return null;
        return music || receiver ? RECEIVER : console ? under : null;
    }

    /** The app to go back to when the music ends; null if the receiver isn't on the screen because of us, or it isn't known. */
    String back() { return showsReceiver() && !off && !covered && !previous.isEmpty() ? previous : null; }

    /** Whether a protected device that is on may be on the screen. If that can't be known, assume so. */
    boolean mayShowProtected(Set<String> protectedOn) {
        if (known && !input) return false;
        return sure() ? protectedOn.contains(port) : !known || !receiver;
    }
}
