package com.averia.rcvrswitch;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * A PlayStation can keep its HDMI signal on for a minute after it was turned off, but on the network it says so at once.
 * This follows the one behind a given HDMI port. No Android code, so it can be tested on a computer.
 */
final class PlayStation {
    /** Where to ask, and the question, for a PlayStation 5 and a PlayStation 4. It doesn't wake them. */
    static final int[] PORTS = {9302, 987};
    static final byte[][] QUERIES = {query("00030010"), query("00020020")};
    private static byte[] query(String version) {
        return ("SRCH * HTTP/1.1\ndevice-discovery-protocol-version:" + version + "\n").getBytes(StandardCharsets.US_ASCII);
    }
    /** How long after its HDMI port came on a PlayStation may take to say that it is on. */
    private static final long LEARN_MS = 40_000;

    /** Which PlayStation is behind the port; "" if not known yet. It is learned when the port comes on. */
    String id;
    private long portOnAt = -1;
    private final Set<String> onBefore = new HashSet<>();
    private boolean wasOn;
    private int offs;

    PlayStation(String id) { this.id = id; }

    /** Whether the TV's name for a port says that a PlayStation is connected to it. */
    static boolean is(String label) { return Pattern.compile("(?i)play\\s?station|\\bPS[45]\\b").matcher(label).find(); }

    /** Reads an answer: {identifier, "on" or "off"}, or null if it is anything else. */
    static String[] parse(byte[] d, int len) {
        String s = new String(d, 0, len, StandardCharsets.UTF_8);
        String state = s.startsWith("HTTP/1.1 200 ") ? "on" : s.startsWith("HTTP/1.1 620 ") ? "off" : null;
        Matcher m = Pattern.compile("(?im)^host-id:\\s*(\\w+)").matcher(s);
        return state != null && m.find() ? new String[]{m.group(1), state} : null;
    }

    /** The HDMI port came on: the PlayStation that comes on now is the one behind it, not one that was on already. */
    void portOn(long now) { portOnAt = now; onBefore.clear(); }
    boolean learning(long now) { return portOnAt >= 0 && now - portOnAt <= LEARN_MS; }

    /** One answer from any PlayStation in the home. Returns true once when the one behind the port has turned off. */
    boolean heard(String from, boolean on, long now) {
        if (on && learning(now)) {
            if (now - portOnAt < 2000 && !from.equals(id)) onBefore.add(from);
            else if (!onBefore.contains(from)) { id = from; portOnAt = -1; }
        }
        if (id.isEmpty() || !from.equals(id)) return false;
        if (on) { wasOn = true; offs = 0; return false; }
        if (!wasOn || ++offs < 2) return false;
        wasOn = false; offs = 0; return true;
    }
}
