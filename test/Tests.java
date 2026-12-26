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
    /** Feeds "x" (streaming) / "." (idle) readings 2 s apart; returns indexes that fired. */
    static List<Integer> fire(String s) {
        Trigger t = new Trigger(); List<Integer> r = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == 'R') t.reset(); else if (s.charAt(i) == 'A') t.arm(); else if (t.update(s.charAt(i) == 'x', i * 2000L)) r.add(i);
        return r;
    }
    static void txt(java.io.ByteArrayOutputStream o, String k, String v) { for (String s : new String[]{k, v}) { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.write(b.length); o.write(b, 0, b.length); } }
    static boolean failsToRead(int port) { try { Net.status("127.0.0.1", port); return false; } catch (Exception e) { return true; } }

    public static void main(String[] a) throws Exception {
        eq("new stream fires once", fire("......xxxx"), List.of(6));
        eq("music already playing at start is ignored", fire("xxxx"), List.of());
        eq("short gap between songs is ignored", fire("......xx..xx"), List.of(6));
        eq("new stream after a real stop fires again", fire("......xx......xx"), List.of(6, 14));
        eq("TV turned on during music is ignored", fire("......xRxx"), List.of(6));
        eq("turned on during music switches once", fire("Axxxx").toString(), "[1]");
        eq("turned on after the first reading still switches", fire("xxAxxx").toString(), "[3]");
        eq("turned on in silence switches for the next music", fire("A..xx").toString(), "[3]");
        eq("TV off after turning on forgets it", fire("ARxxx").toString(), "[]");

        String air = "<status><service>AirPlay</service><state>stream</state></status>";
        eq("AirPlay detected", Net.isAirPlay(air), true);
        eq("stopped is not AirPlay", Net.isAirPlay("<status><state>stop</state></status>"), false);
        eq("paused is not playing", Net.isAirPlay(air.replace("stream", "pause")), false);
        eq("other service ignored", Net.isAirPlay(air.replace("AirPlay", "Capture")), false);
        HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String[] reply = {air}; int[] code = {200};
        h.createContext("/Status", x -> { byte[] o = reply[0].getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code[0], o.length); x.getResponseBody().write(o); x.close(); });
        h.start(); int port = h.getAddress().getPort();
        eq("reads a player", Net.isAirPlay(Net.status("127.0.0.1", port)), true);
        reply[0] = "<html>router</html>"; eq("other device is an error, not silence", failsToRead(port), true);
        reply[0] = air; code[0] = 500; eq("server error is an error, not silence", failsToRead(port), true);
        h.stop(0); eq("unreachable is an error, not silence", failsToRead(port), true);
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
