package com.averia.rcvrswitch;

import java.io.*;
import java.net.*;
import java.util.regex.*;

/** Reads a BluOS player's status and can pause it. No Android code, so it can be tested on a computer. */
final class Net {
    /** What a receiver reports, whatever its brand. */
    static final class Reading {
        /** Unsure: neither playing nor stopped, e.g. between songs. */
        final boolean music, unsure;
        /** Playback was stopped, not just paused, e.g. because the phone disconnected. */
        final boolean stopped;
        /** Where the music comes from, e.g. AirPlay. */
        final String source;
        final String session, etag;
        Reading(boolean music, boolean unsure, boolean stopped, String source, String session, String etag) {
            this.music = music; this.unsure = unsure; this.stopped = stopped; this.source = source; this.session = session; this.etag = etag;
        }
        /** Whether the music with the given session is over. A player may fall back to an older, paused source. A pause is not the end. */
        boolean ended(String last) { return !music && !unsure && !"Capture".equals(source) && (stopped || !last.startsWith(source)); }
    }
    static Reading read(String xml) { return new Reading(isMusic(xml), isConnecting(xml), "stop".equals(tag(xml, "state")), tag(xml, "service"), session(xml), etag(xml)); }

    /** Whether music is playing. Sound from the receiver's own inputs, such as the TV or a console, is not music; Bluetooth is. */
    static boolean isMusic(String xml) {
        String state = tag(xml, "state"), url = tag(xml, "streamUrl");
        boolean input = "Capture".equals(tag(xml, "service")) || url.startsWith("Capture");
        return ("stream".equals(state) || "play".equals(state)) && (!input || url.contains("bluez"));
    }
    /** A short state between songs or sources: neither playing nor stopped. */
    static boolean isConnecting(String xml) { return "connecting".equals(tag(xml, "state")); }
    /** Whether the player is grouped with other rooms, so pausing it would pause them all. */
    static boolean isGrouped(String sync) { return sync.contains("<master") || sync.contains("<slave"); }
    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        return m.find() ? m.group(1) : "";
    }
    /**
     * Tells one source from another, but not one song from the next. For AirPlay that includes the number the player
     * gives each connection: the end of e.g. "AirPlay:airplay_pcm01:pcm/44100/16/2/7".
     */
    static String session(String xml) {
        String s = tag(xml, "service"), u = tag(xml, "streamUrl");
        return "AirPlay".equals(s) ? s + u.substring(u.lastIndexOf('/') + 1) : s;
    }
    /** Identifies a reply, so the player can be asked to answer only once something has changed; "" if not supported. */
    static String etag(String xml) {
        Matcher m = Pattern.compile("<status[^>]*\\betag=\"([\\w-]+)\"").matcher(xml);
        return m.find() ? m.group(1) : "";
    }

    interface Opened { void on(HttpURLConnection c) throws IOException; }

    static String status(String host, int port) throws IOException { return status(host, port, "", 0, c -> { }); }

    /** With an etag, the player holds its answer until something changes, or for at most the given seconds. */
    static String status(String host, int port, String etag, int seconds, Opened opened) throws IOException {
        String path = etag.isEmpty() ? "/Status" : "/Status?timeout=" + seconds + "&etag=" + etag;
        return get(host, port, path, 5000 + (etag.isEmpty() ? 0 : seconds * 1000), "<status", opened);
    }
    static boolean grouped(String host, int port) throws IOException { return isGrouped(get(host, port, "/SyncStatus", 3000, "<SyncStatus", c -> { })); }
    static void pause(String host, int port) throws IOException { get(host, port, "/Pause", 5000, "<state", c -> { }); }

    static String get(String host, int port, String path, int waitMs, String expected, Opened opened) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http", host, port, path).openConnection(Proxy.NO_PROXY);
        try {
            c.setConnectTimeout(3000); c.setReadTimeout(waitMs); c.setUseCaches(false); c.setInstanceFollowRedirects(false);
            opened.on(c);
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
            try (InputStream in = c.getInputStream()) { while (b.size() < 200_000 && (n = in.read(buf)) > 0) b.write(buf, 0, n); }
            String s = b.toString("UTF-8");
            if (!s.contains(expected)) throw new IOException("not a known receiver");
            return s;
        } finally { c.disconnect(); }
    }
    private Net() {}
}
