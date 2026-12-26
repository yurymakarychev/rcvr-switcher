package com.averia.rcvrswitch;

import java.io.*;
import java.net.*;
import java.util.regex.*;

/** Reads the player's status (never changes it). No Android code, so it can be tested on a computer. */
final class Net {
    static boolean isAirPlay(String xml) {
        String state = tag(xml, "state");
        return "AirPlay".equals(tag(xml, "service")) && ("stream".equals(state) || "play".equals(state));
    }
    static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        return m.find() ? m.group(1) : "";
    }
    /** The number the player gives each AirPlay connection: the end of e.g. "AirPlay:airplay_pcm01:pcm/44100/16/2/7". */
    static String session(String xml) { String u = tag(xml, "streamUrl"); return u.substring(u.lastIndexOf('/') + 1); }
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
        HttpURLConnection c = (HttpURLConnection) new URL("http", host, port, path).openConnection(Proxy.NO_PROXY);
        try {
            c.setConnectTimeout(3000); c.setReadTimeout(5000 + (etag.isEmpty() ? 0 : seconds * 1000)); c.setUseCaches(false); c.setInstanceFollowRedirects(false);
            opened.on(c);
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
            try (InputStream in = c.getInputStream()) { while (b.size() < 200_000 && (n = in.read(buf)) > 0) b.write(buf, 0, n); }
            String s = b.toString("UTF-8");
            if (!s.contains("<status")) throw new IOException("not a BluOS player");
            return s;
        } finally { c.disconnect(); }
    }
    private Net() {}
}
