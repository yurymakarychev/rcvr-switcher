package com.averia.rcvrswitch;

import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

/** Yamaha MusicCast receivers, following Yamaha's Extended Control specification. No Android code, so it can be tested on a computer. */
final class Yamaha {
    private static final String API = "/YamahaExtendedControl/v1/", ID = "yxc:";
    static final String GROUP = "239.255.255.250";
    static final int PORT = 1900;
    /** Asks every media player on the network to answer directly to the sender. */
    static final byte[] QUERY = ("M-SEARCH * HTTP/1.1\r\nHOST: " + GROUP + ":" + PORT + "\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n"
        + "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n").getBytes(StandardCharsets.US_ASCII);

    /** Whether a saved receiver is a Yamaha. */
    static boolean is(String playerId) { return playerId.startsWith(ID); }

    /** The address of the description in a search answer; null unless it is on the device that answered. */
    static URL description(byte[] d, int len, String sender) {
        Matcher m = Pattern.compile("(?im)^location:\\s*(http://\\S+)").matcher(new String(d, 0, len, StandardCharsets.ISO_8859_1));
        try { URL u = m.find() ? new URL(m.group(1)) : null; return u != null && u.getHost().equals(sender) ? u : null; } catch (MalformedURLException e) { return null; }
    }
    /** Reads a description and returns {id, name, model, port}, or null if the device isn't a Yamaha MusicCast one. */
    static String[] describe(URL u) throws IOException {
        String s = Net.get(u.getHost(), u.getPort() < 0 ? 80 : u.getPort(), u.getFile(), 4000, "<", c -> { });
        if (!Net.tag(s, "manufacturer").startsWith("Yamaha") || !Net.tag(s, "yamaha:X_yxcControlURL").startsWith("/YamahaExtendedControl")) return null;
        String id = Net.tag(s, "UDN"); int port = 80;
        try { port = new URL(Net.tag(s, "yamaha:X_URLBase")).getPort(); } catch (MalformedURLException ignored) { }
        return id.isEmpty() ? null : new String[]{ID + id, plain(Net.tag(s, "friendlyName")), plain(Net.tag(s, "modelName")), "" + (port < 0 ? 80 : port)};
    }
    private static String plain(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&");
    }

    static Net.Reading read(String host, int port) throws IOException {
        String info = ask(host, port, "netusb/getPlayInfo"), state = text(info, "playback"), source = text(info, "input");
        if (state.isEmpty()) throw new IOException("no playback state");
        boolean music = state.equals("play") || state.startsWith("fast_"), stopped = state.equals("stop");
        if (music || stopped) { // it can also "play" while the receiver is off or shows something else
            String main = ask(host, port, "main/getStatus");
            boolean shown = text(main, "power").equals("on") && text(main, "input").equals(source);
            music &= shown; stopped &= shown;
        }
        return new Net.Reading(music, false, stopped, source, source, "");
    }
    static void pause(String host, int port) throws IOException {
        Matcher m = Pattern.compile("\"attribute\"\\s*:\\s*(\\d+)").matcher(ask(host, port, "netusb/getPlayInfo"));
        boolean canPause = !m.find() || (Long.parseLong(m.group(1)) & 4) != 0; // radio, for example, can only be stopped
        ask(host, port, "netusb/setPlayback?playback=" + (canPause ? "pause" : "stop"));
    }
    static boolean grouped(String host, int port) throws IOException {
        String s = ask(host, port, "dist/getDistributionInfo"), role = text(s, "role");
        return role.equals("client") || role.equals("server") && s.contains("\"ip_address\"");
    }

    private static String ask(String host, int port, String what) throws IOException {
        String s = Net.get(host, port, API + what, 4000, "\"response_code\"", c -> { });
        if (!Pattern.compile("\"response_code\"\\s*:\\s*0\\b").matcher(s).find()) throw new IOException("refused: " + what);
        return s;
    }
    private static String text(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json); return m.find() ? m.group(1) : "";
    }
    private Yamaha() {}
}
