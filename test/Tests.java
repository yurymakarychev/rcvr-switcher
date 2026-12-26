package com.averia.rcvrswitch;

import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Tests {
    static int fails;
    static void eq(String n, Object got, Object want) {
        boolean ok = Objects.equals(got, want); if (!ok) fails++;
        System.out.println((ok ? "ok   " : "FAIL ") + n + (ok ? "" : ": got " + got + ", want " + want));
    }
    /** Feeds readings: a digit = streaming on that connection, "." = idle, R = reset, A = arm; returns indexes that fired. */
    static String fire(String s) {
        Trigger t = new Trigger(); List<Integer> r = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i);
            if (c == 'R') t.reset(); else if (c == 'A') t.arm(); else if (t.update(c != '.', c == '.' ? "" : "" + c)) r.add(i); }
        return r.toString();
    }
    /** "+app" = came to the front, "-app" = fully hidden; returns the steps at which the TV's input was left. */
    static String leave(String s) {
        Leaving l = new Leaving("tv"); List<Integer> r = new ArrayList<>(); String[] x = s.split(" ");
        for (int i = 0; i < x.length; i++) { String app = x[i].substring(1);
            if (x[i].equals("RESET")) l.reset(); else if (x[i].charAt(0) == '-' ? l.stopped(app) : l.resumed(app, app.equals("DREAM") ? "android.service.dreams.DreamActivity" : "Main")) r.add(i); }
        return r.toString();
    }
    static void txt(java.io.ByteArrayOutputStream o, String k, String v) { for (String s : new String[]{k, v}) { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.write(b.length); o.write(b, 0, b.length); } }
    static boolean failsToRead(int port) { try { Net.status("127.0.0.1", port); return false; } catch (Exception e) { return true; } }

    public static void main(String[] a) throws Exception {
        eq("new stream fires once", fire("..777"), "[2]");
        eq("music already playing at start is ignored", fire("777"), "[]");
        eq("pause and play switches again", fire(".77.77"), "[1, 4]");
        eq("another phone taking over without a pause switches", fire("7788"), "[2]");
        eq("another phone taking over with a short gap switches once", fire("77.888"), "[3]");
        eq("going back to the first phone switches", fire("778877"), "[2, 4]");
        eq("TV turned on during music is ignored", fire(".7R77"), "[1]");
        eq("turned on during music switches once", fire("A777"), "[1]");
        eq("turned on after the first reading still switches", fire("77A777"), "[3]");
        eq("turned on in silence switches for the next music", fire("A..77"), "[3]");
        eq("TV off after turning on forgets it", fire("AR777"), "[]");

        String air = "<status><service>AirPlay</service><state>stream</state></status>";
        eq("AirPlay detected", Net.isAirPlay(air), true);
        eq("stopped is not AirPlay", Net.isAirPlay("<status><state>stop</state></status>"), false);
        eq("paused is not playing", Net.isAirPlay(air.replace("stream", "pause")), false);
        eq("other service ignored", Net.isAirPlay(air.replace("AirPlay", "Capture")), false);
        HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String[] reply = {air}; int[] code = {200}; String[] asked = {null};
        h.createContext("/Status", x -> { asked[0] = x.getRequestURI().getQuery(); byte[] o = reply[0].getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code[0], o.length); x.getResponseBody().write(o); x.close(); });
        h.start(); int port = h.getAddress().getPort();
        eq("reads a player", Net.isAirPlay(Net.status("127.0.0.1", port)), true);
        reply[0] = "<html>router</html>"; eq("other device is an error, not silence", failsToRead(port), true);
        reply[0] = air; code[0] = 500; eq("server error is an error, not silence", failsToRead(port), true);
        code[0] = 200; reply[0] = "<status etag=\"ab12\"><service>AirPlay</service><state>stream</state><streamUrl>AirPlay:airplay_pcm01:pcm/44100/16/2/8</streamUrl></status>";
        eq("connection number", Net.session(reply[0]), "8"); eq("no connection number", Net.session(air), "");
        eq("etag", Net.etag(reply[0]), "ab12"); eq("no etag", Net.etag(air), "");
        Net.status("127.0.0.1", port, "ab12", 15, c -> { }); eq("asks to be told about changes", asked[0], "timeout=15&etag=ab12");
        Net.status("127.0.0.1", port); eq("plain question without etag", asked[0], null);
        h.stop(0); eq("unreachable is an error, not silence", failsToRead(port), true);
        eq("Home pressed: left", leave("+tv +home -tv"), "[2]"); eq("other order: left", leave("+tv -tv +home"), "[2]");
        eq("small panel on top: not left", leave("+tv +panel +tv -panel"), "[]"); eq("TV off and on again: not left", leave("+tv -tv RESET +home"), "[]");
        eq("screensaver: not left", leave("+tv +DREAM -tv +tv"), "[]"); eq("other apps don't matter", leave("+home +yt -home +home -yt"), "[]");
        eq("leaves twice", leave("+tv +home -tv +tv -home +yt -tv"), "[2, 6]");
        Leaving l2 = new Leaving(""); l2.shown("yt", "a", 500, 1000, "me"); l2.shown("me", "a", 1100, 1000, "me"); eq("learns nothing wrong", l2.tvApp, "");
        l2.shown("tv", "a", 1200, 1000, "me"); l2.shown("yt", "a", 9000, 1000, "me"); eq("learns the TV's input app", l2.tvApp, "tv");
        // A made-up reply in the players' format: one player, one server record that must be skipped.
        java.io.ByteArrayOutputStream m = new java.io.ByteArrayOutputStream();
        m.write(new byte[]{'A', 6, 0x02, 0, 0, 0, 0, (byte) 0xAB, 4, 10, 0, 0, 5, 2, 0, 1, 3}); txt(m, "name", "Кухня"); txt(m, "port", "11000"); txt(m, "model", "T1");
        m.write(new byte[]{0, 4, 1}); txt(m, "port", "11431");
        byte[] body = m.toByteArray(), msg = new byte[body.length + 7]; System.arraycopy(new byte[]{6, 'L', 'S', 'D', 'P', 1, (byte) (body.length + 1)}, 0, msg, 0, 7); System.arraycopy(body, 0, msg, 7, body.length);
        java.util.List<String[]> l = Lsdp.parse(msg, msg.length);
        eq("search reply: one player", l.size(), 1);
        eq("search reply: details", String.join("|", l.get(0)), "0200000000AB|Кухня|T1|11000");
        boolean safe = true; for (int k = 0; k < msg.length; k++) try { Lsdp.parse(msg, k); byte[] bad = msg.clone(); bad[k] = (byte) 255; Lsdp.parse(bad, bad.length); } catch (RuntimeException e) { safe = false; }
        eq("damaged replies never crash", safe, true);
        if (a.length > 0) try { String s = Net.status(a[0], 11000);
            System.out.println("live NAD: service=" + Net.tag(s, "service") + " state=" + Net.tag(s, "state") + " airplay=" + Net.isAirPlay(s));
        } catch (Exception e) { fails++; System.out.println("FAIL live NAD: " + e); }
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED"); System.exit(fails == 0 ? 0 : 1);
    }
}
