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
    /** "+app" = came to the front, "*app" = the same, caused by our switch, "-app" = fully hidden, "PS" = protected device turned on, OFF/ON = the TV. */
    static Screen screen(String s, List<Integer> left) {
        Screen l = new Screen("tv"); String[] x = s.split(" ");
        for (int i = 0; i < x.length; i++) { String app = x[i].substring(1); char c = x[i].charAt(0); long at = 100_000L * (i + 1);
            if (x[i].equals("OFF")) l.power(false); else if (x[i].equals("ON")) l.power(true); else if (x[i].equals("PS")) l.protectedTurnedOn();
            else if (c == '-' ? l.stopped(app) : l.resumed(app, app.equals("DREAM") ? "android.service.dreams.DreamActivity" : "Main", at, c == '*' ? at - 500 : at - 50_000, "me")) left.add(i); }
        return l;
    }
    static String leave(String s) { List<Integer> r = new ArrayList<>(); screen(s, r); return r.toString(); }
    static boolean blocks(String s) { return screen(s, new ArrayList<>()).mayShowProtected(); }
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
        eq("AirPlay is music", Net.isMusic(air), true);
        eq("stopped is not music", Net.isMusic("<status><state>stop</state></status>"), false);
        eq("paused is not playing", Net.isMusic(air.replace("stream", "pause")), false);
        String spot = "<status><service>Spotify</service><song>3</song><state>play</state><streamUrl>Spotify:track:1</streamUrl></status>";
        eq("Spotify is music", Net.isMusic(spot), true); eq("next song is the same source", Net.session(spot).equals(Net.session(spot.replace("track:1", "track:2").replace(">3<", ">4<"))), true);
        eq("another service is another source", Net.session(spot).equals(Net.session(spot.replace("<service>Spotify", "<service>Tidal"))), false);
        eq("play queue is music", Net.isMusic("<status><service>LocalMusic</service><state>play</state></status>"), true); eq("paused Spotify is not playing", Net.isMusic(spot.replace("play<", "pause<")), false);
        String in = "<status><service>Capture</service><state>stream</state><streamUrl>Capture:hw:imxspdif,0/1/25/2?id=input1</streamUrl></status>";
        eq("sound from an input is not music", Net.isMusic(in), false); eq("input without a service name is not music", Net.isMusic(in.replace("<service>Capture</service>", "")), false);
        eq("Bluetooth is music", Net.isMusic(in.replace("hw:imxspdif,0/1/25/2?id=input1", "bluez:bluetooth")), true);
        eq("connecting is neither", Net.isConnecting(spot.replace(">play<", ">connecting<")) && !Net.isMusic(spot.replace(">play<", ">connecting<")), true); eq("playing is not connecting", Net.isConnecting(spot), false);
        eq("on its own", Net.isGrouped("<SyncStatus name=\"Living room\"><externalSource id=\"6\"></externalSource></SyncStatus>"), false);
        eq("leads a group", Net.isGrouped("<SyncStatus><slave port=\"11000\" id=\"x\"/></SyncStatus>"), true); eq("follows a group", Net.isGrouped("<SyncStatus><master port=\"11000\">x</master></SyncStatus>"), true);
        HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String[] reply = {air}; int[] code = {200}; String[] asked = {null};
        h.createContext("/Status", x -> { asked[0] = x.getRequestURI().getQuery(); byte[] o = reply[0].getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code[0], o.length); x.getResponseBody().write(o); x.close(); });
        h.start(); int port = h.getAddress().getPort();
        eq("reads a player", Net.isMusic(Net.status("127.0.0.1", port)), true);
        reply[0] = "<html>router</html>"; eq("other device is an error, not silence", failsToRead(port), true);
        reply[0] = air; code[0] = 500; eq("server error is an error, not silence", failsToRead(port), true);
        code[0] = 200; reply[0] = "<status etag=\"ab12\"><service>AirPlay</service><state>stream</state><streamUrl>AirPlay:airplay_pcm01:pcm/44100/16/2/8</streamUrl></status>";
        eq("connection number", Net.session(reply[0]), "AirPlay8"); eq("no connection number", Net.session(air), "AirPlay");
        eq("etag", Net.etag(reply[0]), "ab12"); eq("no etag", Net.etag(air), "");
        Net.status("127.0.0.1", port, "ab12", 15, c -> { }); eq("asks to be told about changes", asked[0], "timeout=15&etag=ab12");
        Net.status("127.0.0.1", port); eq("plain question without etag", asked[0], null);
        h.stop(0); eq("unreachable is an error, not silence", failsToRead(port), true);
        eq("Home pressed: left", leave("+tv +home -tv"), "[2]"); eq("other order: left", leave("+tv -tv +home"), "[2]");
        eq("small panel on top: not left", leave("+tv +panel +tv -panel"), "[]"); eq("TV off and on to Home: not left", leave("+tv OFF -tv +home -home ON +home"), "[]");
        eq("TV off, home opens behind (as this Sony does): not left", leave("+tv OFF +home -tv -home"), "[]"); eq("TV off, seen late: not left", leave("+tv -tv OFF +dreamx -home +home ON"), "[]");
        eq("TV off and on, then Home: left", leave("+tv OFF -tv +tv ON +home -tv"), "[6]");
        eq("screensaver: not left", leave("+tv +DREAM -tv +tv"), "[]"); eq("other apps don't matter", leave("+home +yt -home +home -yt"), "[]");
        eq("leaves twice", leave("+tv +home -tv +tv -home +yt -tv"), "[2, 6]");
        Screen l2 = new Screen(""); l2.resumed("yt", "a", 500, 1000, "me"); l2.resumed("me", "a", 1100, 1000, "me"); eq("learns nothing wrong", l2.inputApp, "");
        eq("input app not learned yet: play safe", l2.mayShowProtected(), true);
        l2.resumed("tv", "a", 1200, 1000, "me"); l2.resumed("yt", "a", 9000, 1000, "me"); eq("learns the TV's input app", l2.inputApp, "tv");
        eq("console on screen: protected", blocks("+home +tv -home"), true);
        eq("console on, Home on screen: switches", blocks("+home +tv -home +home -tv"), false);
        eq("console on, YouTube on screen: switches", blocks("+home +tv -home +home -tv +yt -home"), false);
        eq("console again on screen: protected", blocks("+tv +home -tv +tv -home"), true);
        eq("panel over the console: protected", blocks("+home +tv -home +panel"), true);
        eq("receiver on screen: switches", blocks("+home *tv -home"), false);
        eq("console turned on while the receiver was on screen: protected", blocks("+home *tv -home PS"), true);
        eq("console turned on, then Home: switches", blocks("+home *tv -home PS +home -tv"), false);
        eq("nothing known after the TV was turned on: play safe", blocks("+home OFF -home ON"), true);
        eq("TV turned on to the console: protected", blocks("+home OFF +tv ON"), true);
        eq("TV turned on to Home: switches", blocks("+tv OFF -tv +home ON"), false);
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
            System.out.println("live NAD: service=" + Net.tag(s, "service") + " state=" + Net.tag(s, "state") + " airplay=" + Net.isMusic(s));
        } catch (Exception e) { fails++; System.out.println("FAIL live NAD: " + e); }
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED"); System.exit(fails == 0 ? 0 : 1);
    }
}
