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
    static String status(String host, int port) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http", host, port, "/Status").openConnection(Proxy.NO_PROXY);
        try {
            c.setConnectTimeout(3000); c.setReadTimeout(5000); c.setUseCaches(false); c.setInstanceFollowRedirects(false);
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
