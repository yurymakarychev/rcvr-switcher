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
    /** Feeds readings: a digit = streaming on that connection, "." = idle, R = reset, A = arm, B = TV restarted after connection 7; returns indexes that fired. */
    static String fire(String s) {
        Trigger t = new Trigger(); List<Integer> r = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i);
            if (c == 'R') t.reset(); else if (c == 'B') t.resume("7"); else if (c == 'A') t.arm(); else if (t.update(c != '.', c == '.' ? "" : "" + c)) r.add(i); }
        return r.toString();
    }
    /** The music ends and we go home at 0 s; then "2:app" = that app comes to the front at 2 s. Tells whether that cancels turning the TV off. */
    static boolean used(String s) {
        Screen l = screen("+home *tv", new ArrayList<>()); l.goingHome(1_000_000);
        for (String x : s.split(" ")) { String[] a = x.split(":"); l.resumed(a[1], a[1].equals("DREAM") ? "android.service.dreams.DreamActivity" : "Main", 1_000_000 + 1000 * Long.parseLong(a[0]), 0, "me"); }
        return l.usedSince();
    }
    /** The TV is turned off after connection 7, then one reading a minute: a digit = streaming on that connection, "." = stopped, "p" = paused. Returns indexes that turn the TV on. */
    static String wakes(String s) {
        Trigger t = new Trigger(); t.update(true, "7"); t.off("7"); List<Integer> r = new ArrayList<>();
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); boolean on = c != '.' && c != 'p'; if (t.wakes(on, c == '.', on ? "" + c : "", 60_000L * (i + 1))) r.add(i); }
        return r.toString();
    }
    /** "+app" = came to the front, "*app" = the same, caused by our switch, "-app" = fully hidden, "PS" = another HDMI device turned on, "SW" = we switched to the receiver, "IN:x" = the TV says it shows port x, OFF/ON/RESTART = the TV. */
    static Screen screen(String s, List<Integer> left) {
        Screen l = new Screen("tv"); String[] x = s.split(" ");
        for (int i = 0; i < x.length; i++) { String app = x[i].substring(1); char c = x[i].charAt(0); long at = 100_000L * (i + 1);
            if (x[i].equals("OFF")) l.power(false); else if (x[i].equals("RESTART")) l.restarted(); else if (x[i].equals("ON")) l.power(true); else if (x[i].equals("PS")) l.deviceTurnedOn(); else if (x[i].equals("SW")) l.switched(false); else if (x[i].startsWith("IN:")) { if (l.announced(x[i].equals("IN:?") ? null : x[i].substring(3), "nad")) left.add(-i); }
            else if (c == '-' ? l.stopped(app) : l.resumed(app, app.equals("DREAM") ? "android.service.dreams.DreamActivity" : "Main", at, c == '*' ? at - 500 : at - 50_000, "me")) left.add(i); }
        return l;
    }
    static String leave(String s) { List<Integer> r = new ArrayList<>(); screen(s, r); return r.toString(); }
    static boolean blocks(String s) { return screen(s, new ArrayList<>()).mayShowProtected(Collections.singleton("ps")); }
    static String back(String s) { return screen(s, new ArrayList<>()).back(); }
    static String off(String s) { return off(s, false, false, false); }
    static String off(String s, boolean guarded, boolean other, boolean music) { return screen(s, new ArrayList<>()).afterDevice("ps", guarded, other, music); }
    /** "t:id+" = at that second the PlayStation says it is on, "-" = off, "t:PORT" = the HDMI port came on. Returns when "turned off" was reported, and who is linked. */
    static String ps(String linked, String s) {
        PlayStation p = new PlayStation(linked); List<String> r = new ArrayList<>();
        for (String x : s.split(" ")) { String t = x.substring(0, x.indexOf(':')), w = x.substring(t.length() + 1); long at = Long.parseLong(t) * 1000;
            if (w.equals("PORT")) p.portOn(at); else if (p.heard(w.substring(0, w.length() - 1), w.endsWith("+"), at)) r.add(t); }
        return r + p.id;
    }
    static String psAnswer(String s) { byte[] b = s.getBytes(StandardCharsets.UTF_8); return Arrays.toString(PlayStation.parse(b, b.length)); }
    static boolean ended(String service, String state, String last) { return Net.read("<status><service>" + service + "</service><state>" + state + "</state></status>").ended(last); }
    static void txt(java.io.ByteArrayOutputStream o, String k, String v) { for (String s : new String[]{k, v}) { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.write(b.length); o.write(b, 0, b.length); } }
    static boolean failsToRead(int port) { try { Net.status("127.0.0.1", port); return false; } catch (Exception e) { return true; } }

    static String ya(int port) { try { Net.Reading r = Yamaha.read("127.0.0.1", port); return (r.music ? "music " : r.ended(r.session) ? "ended " : "quiet ") + r.session; } catch (Exception e) { return "error"; } }
    /** A pretend receiver that answers with the examples from Yamaha's specification. */
    static void yamaha() throws Exception {
        Map<String, String> say = new HashMap<>(); List<String> told = new ArrayList<>(); String ok = "{\"response_code\":0";
        HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        h.createContext("/", x -> { String u = x.getRequestURI().toString().replace("/YamahaExtendedControl/v1/", ""); if (u.contains("setPlayback")) told.add(u.substring(u.indexOf('=') + 1));
            byte[] o = say.getOrDefault(u, ok + "}").getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(200, o.length); x.getResponseBody().write(o); x.close(); });
        h.start(); int port = h.getAddress().getPort(); String i = "netusb/getPlayInfo", m = "main/getStatus", d = "dist/getDistributionInfo";
        String play = ok + ",\"input\":\"airplay\",\"playback\":\"play\",\"track\":\"a \\\"playback\\\":\\\"stop\\\"\",\"attribute\":511}", main = ok + ",\"power\":\"on\",\"volume\":30,\"input\":\"airplay\"}";
        say.put(i, play); say.put(m, main); eq("Yamaha: AirPlay is music", ya(port), "music airplay");
        say.put(m, main.replace("airplay", "hdmi1")); eq("Yamaha: a console is showing, not music", ya(port), "quiet airplay");
        say.put(m, main.replace("\"on\"", "\"standby\"")); eq("Yamaha: standby is not music", ya(port), "quiet airplay"); say.put(m, main);
        for (String s : new String[]{"stop", "pause"}) { say.put(i, play.replace("\"play\"", "\"" + s + "\"")); eq("Yamaha: " + s + " is not music", ya(port), s.equals("stop") ? "ended airplay" : "quiet airplay"); }
        say.put(i, play.replace("\"play\"", "\"stop\"")); say.put(m, main.replace("airplay", "hdmi1")); eq("Yamaha: stopped, but a console is showing: not the end", ya(port), "quiet airplay"); say.put(m, main);
        say.put(i, play.replace("airplay", "spotify")); say.put(m, main.replace("airplay", "spotify")); eq("Yamaha: Spotify is another source", ya(port), "music spotify");
        say.put(i, "{ \"response_code\" : 5 }"); eq("Yamaha: refusal is an error, not silence", ya(port), "error"); say.put(i, "<html>router</html>"); eq("Yamaha: other device is an error", ya(port), "error");
        say.put(i, play); Yamaha.pause("127.0.0.1", port); say.put(i, play.replace("511", "3")); Yamaha.pause("127.0.0.1", port); eq("Yamaha: pauses, or stops what can't pause", told, Arrays.asList("pause", "stop"));
        say.put(d, ok + ",\"group_id\":\"0\",\"role\":\"server\",\"client_list\":[]}"); eq("Yamaha: on its own", Yamaha.grouped("127.0.0.1", port), false);
        say.put(d, ok + ",\"role\":\"server\",\"client_list\":[{\"ip_address\":\"x\"}]}"); eq("Yamaha: leads a group", Yamaha.grouped("127.0.0.1", port), true);
        say.put(d, ok + ",\"role\":\"client\"}"); eq("Yamaha: follows a group", Yamaha.grouped("127.0.0.1", port), true);
        String about = "<root><device><friendlyName>Mom &amp; Dad</friendlyName><manufacturer>Yamaha Corporation</manufacturer><modelName>RX-V679</modelName><UDN>uuid:1</UDN></device><yamaha:X_device>"
            + "<yamaha:X_URLBase>http://127.0.0.1:80/</yamaha:X_URLBase><yamaha:X_yxcControlURL>/YamahaExtendedControl/v1/</yamaha:X_yxcControlURL></yamaha:X_device></root>";
        say.put("/d.xml", about); byte[] ans = ("HTTP/1.1 200 OK\r\nLOCATION: http://127.0.0.1:" + port + "/d.xml\r\n\r\n").getBytes(StandardCharsets.US_ASCII); URL u = Yamaha.description(ans, ans.length, "127.0.0.1");
        eq("Yamaha: found", Arrays.toString(Yamaha.describe(u)), "[yxc:uuid:1, Mom & Dad, RX-V679, 80]"); eq("answers pointing elsewhere are ignored", Yamaha.description(ans, ans.length, "10.0.0.9"), null);
        say.put("/d.xml", about.replace("Yamaha Corporation", "Sony")); eq("other brands are not listed", Yamaha.describe(u), null); eq("tells the brands apart", Yamaha.is("yxc:uuid:1") && !Yamaha.is("9056824F4BEE"), true);
        h.stop(0);
    }

    public static void main(String[] a) throws Exception {
        eq("turning off: only the home screen", used("0:home"), false);
        eq("turning off: the home screen again right away", used("0:home 1:home"), false);
        eq("turning off: an app opened within two seconds", used("0:home 2:netflix"), true);
        eq("turning off: an app opened later", used("0:home 30:netflix"), true);
        eq("turning off: opened quickly, then home again", used("0:home 2:netflix 4:home"), true);
        eq("turning off: another input chosen", used("0:home 20:tv"), true);
        eq("turning off: another page of the home screen", used("0:home 20:home"), true);
        eq("turning off: what was open before doesn't count", used("-9:netflix 0:home"), false);
        eq("turning off: the screensaver isn't a person", used("0:home 20:DREAM"), false);
        eq("off: music starts, the TV turns on once", wakes("..11"), "[2]");
        eq("off: the music that was playing doesn't turn it on", wakes("777"), "[]");
        eq("off: nor after a short pause", wakes("7pp7"), "[]");
        eq("off: paused just before the TV was turned off, then resumed", wakes("pp7"), "[]");
        eq("off: resumed after a long pause", wakes("7pppppppppppp7"), "[13]");
        eq("off: it ended, then the same source starts again", wakes("7..7"), "[3]");
        eq("off: another phone takes over", wakes("7788"), "[2]");
        eq("off: new music already playing at the first look", wakes("88p8"), "[]");
        eq("off: every new start counts", wakes(".1.1p2"), "[1, 3, 5]");
        eq("new stream fires once", fire("..777"), "[2]");
        eq("music already playing at start is ignored", fire("777"), "[]");
        eq("pause and play switches again", fire(".77.77"), "[1, 4]");
        eq("another phone taking over without a pause switches", fire("7788"), "[2]");
        eq("another phone taking over with a short gap switches once", fire("77.888"), "[3]");
        eq("going back to the first phone switches", fire("778877"), "[2, 4]");
        eq("TV turned on during music is ignored", fire(".7R77"), "[1]");
        eq("restart: music started before the app was running switches once", fire("B888"), "[1]"); eq("restart: same music playing on is ignored", fire("B777"), "[]");
        eq("restart: same music, then a new start switches", fire("B77.7"), "[4]"); eq("restart in silence, then music switches", fire("B..8"), "[3]");
        eq("restart noticed after the first reading still switches", fire("88B888"), "[3]"); eq("restart with the screen off is ignored", fire("BR888"), "[]");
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
        yamaha();
        eq("Home pressed: left", leave("+tv +home -tv"), "[2]"); eq("other order: left", leave("+tv -tv +home"), "[2]");
        eq("small panel on top: not left", leave("+tv +panel +tv -panel"), "[]"); eq("TV off and on to Home: not left", leave("+tv OFF -tv +home -home ON +home"), "[]");
        eq("TV off, home opens behind (as this Sony does): not left", leave("+tv OFF +home -tv -home"), "[]"); eq("TV off, seen late: not left", leave("+tv -tv OFF +dreamx -home +home ON"), "[]");
        eq("TV off and on, then Home: left", leave("+tv OFF -tv +tv ON +home -tv"), "[6]");
        eq("screensaver: not left", leave("+tv +DREAM -tv +tv"), "[]"); eq("other apps don't matter", leave("+home +yt -home +home -yt"), "[]");
        eq("leaves twice", leave("+tv +home -tv +tv -home +yt -tv"), "[2, 6]");
        Screen l2 = new Screen(""); l2.resumed("yt", "a", 500, 1000, "me"); l2.resumed("me", "a", 1100, 1000, "me"); eq("learns nothing wrong", l2.inputApp, "");
        eq("input app not learned yet: play safe", l2.mayShowProtected(Collections.singleton("ps")), true);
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
        eq("without the restart it would block, as it did on the real TV", blocks("+home *tv -home +fallback PS ON +home -fallback"), true);
        eq("TV restarted from the receiver to Home: switches", blocks("+home *tv -home RESTART +fallback PS ON +home -fallback"), false);
        eq("TV restarted from the console to Home: switches", blocks("+home +tv -home RESTART +fallback PS ON +home -fallback"), false);
        eq("TV restarted to the console: protected", blocks("+home RESTART +fallback PS ON +home -fallback +tv -home"), true);
        eq("restart is not leaving", leave("+home *tv -home RESTART +fallback ON +home -fallback"), "[]"); eq("Home after a restart: left", leave("RESTART +home ON *tv -home +home -tv"), "[6]");
        eq("TV turned on to Home: switches", blocks("+tv OFF -tv +home ON"), false);
        eq("music ended: back to YouTube", back("+home +yt -home *tv -yt"), "yt"); eq("back to Home", back("+home *tv -home"), "home");
        eq("a second phone took over: still back to what was before", back("+yt *tv -yt *tv"), "yt");
        eq("left the receiver: nothing to go back to", back("+yt *tv -yt +home -tv"), null); eq("chose an input since: stays", back("+yt *tv -yt +home -tv +tv -home"), null);
        eq("another input was showing: stays", back("+home +tv -home *tv"), null); eq("console turned on since: stays", back("+yt *tv -yt PS"), null);
        eq("TV off and on since: stays", back("+yt *tv -yt OFF +tv ON"), null); eq("TV restarted since: stays", back("+yt *tv -yt RESTART +home"), null);
        eq("panel over the receiver: still back", back("+yt *tv -yt +panel"), "yt"); eq("second visit goes back to the newer app", back("+yt *tv -yt +home -tv *tv -home"), "home");
        eq("console off, no music: back to YouTube", off("+yt PS +tv -yt"), "yt"); eq("the TV reports the console later: same", off("+yt +tv -yt PS"), "yt");
        eq("console turned the TV on, then off: home screen", off("OFF ON PS +tv"), ""); eq("music, console, console off, no music: back to what was first", off("+yt *tv -yt PS"), "yt");
        eq("left the console before it turned off: stays", off("+yt PS +tv -yt +home -tv"), null); eq("TV off and on since: stays", off("+yt PS +tv -yt OFF ON +tv"), null);
        eq("console turned on, but another app stays on: stays", off("+yt PS"), null); eq("another input, console off in the background: stays", off("+home +tv -home"), null);
        String R = Screen.RECEIVER;
        eq("on the receiver, console off in the background: still the receiver", off("+home *tv -home"), R);
        eq("console off while music plays: the receiver", off("+home *tv -home PS", false, false, true), R); eq("console off, a protected device is on: stays", off("+home *tv -home PS", true, true, true), null);
        eq("console off, another device is on: stays", off("+home *tv -home PS", false, true, true), null); eq("the same, but the receiver is showing: the receiver", off("+home *tv -home", false, true, true), R);
        eq("console off while YouTube is showing: stays, music or not", off("+home +tv -home +yt -tv", false, false, true), null); eq("TV turned off with the console: stays", off("+yt PS +tv -yt OFF", false, false, true), null);
        eq("music, console, back to the music: protects nothing", blocks("+yt *tv -yt PS SW"), false); eq("and the end of the music goes back to YouTube", back("+yt *tv -yt PS SW"), "yt");
        eq("console, then music: the end goes back to YouTube", back("+yt PS +tv -yt SW"), "yt"); eq("console again after that: protected", blocks("+yt *tv -yt PS SW PS"), true);
        eq("another input, then music: stays", back("+home +tv -home SW"), null); eq("second phone, nothing new reported: same way back", back("+yt *tv -yt SW"), "yt");
        eq("switch from Home isn't confused with an input", back("+home SW"), null);
        String nad = "+home *tv -home IN:nad";
        eq("TV says: console on, but the receiver is showing: switches", blocks(nad + " PS IN:ps IN:nad"), false); eq("the same after choosing the receiver from Home", blocks("+home PS +tv IN:nad -home"), false);
        eq("TV says: the console, although it was on before: protected", blocks(nad + " IN:ps"), true); eq("TV says: another input: not protected", blocks(nad + " IN:box"), false);
        eq("TV shows an input it can't name: play safe", blocks(nad + " IN:?"), true); eq("TV says: left for Home", blocks(nad + " IN:ps IN: +home -tv"), false);
        eq("TV says Home first, Android later: play safe", blocks(nad + " IN:ps PS IN:"), true);
        eq("from the receiver to the console: noticed once", leave(nad + " IN:ps IN:ps"), "[-4]"); eq("between other inputs, or to Home: not that", leave("+home +tv -home IN:ps IN:box IN:nad IN:"), "[]");
        eq("app just started, console comes on: noticed", leave("+home *tv -home PS IN:ps"), "[-4]"); eq("the same, chosen by hand", leave("+home *tv -home IN:ps"), "[-3]");
        eq("app just started, TV already on the receiver, then music: noticed", leave("+home +tv -home SW PS IN:ps"), "[-5]");
        eq("console came on, but Home was chosen first: not that", leave("+home *tv -home PS +home -tv +tv IN:ps"), "[5]"); eq("first thing said is the receiver: not left", leave("+home *tv -home IN:nad"), "[]");
        String sleep = " OFF +DREAM -home";
        eq("music during the screensaver: back to home afterwards", back("+home *tv -home +home -tv" + sleep + " ON *tv"), "home");
        eq("music during the screensaver, woken a moment later", back("+home *tv -home +home -tv" + sleep + " *tv ON"), "home");
        eq("screensaver over an app: back to that app", back("+home *tv +yt -tv OFF +DREAM -yt ON *tv"), "yt");
        eq("screensaver over the receiver: not left", leave("+home *tv -home OFF +DREAM -tv ON +tv"), "[]"); eq("and still known to be showing", screen("+home *tv -home OFF +DREAM -tv ON +tv", new ArrayList<>()).showsReceiver(), true);
        eq("leaving after the screensaver: noticed", leave("+home *tv -home OFF +DREAM -tv ON +tv +home -tv"), "[9]");
        eq("screensaver, then the TV was turned off: nothing is known", blocks("+home *tv -home +home -tv" + sleep + " OFF ON"), true); eq("screensaver over home: no console is showing", blocks("+home *tv -home +home -tv" + sleep), false);
        eq("receiver announced twice: not left", leave(nad + " IN:nad"), "[]");
        eq("console off, TV says it was showing: back to the music", off(nad + " IN:ps", false, true, true), R); eq("no music: back to Home", off(nad + " IN:ps", true, true, false), "home");
        eq("console off, TV says the receiver is showing: stays", off(nad + " PS IN:ps IN:nad", false, false, true), null); eq("TV says another input is showing: stays", off(nad + " IN:box", false, false, true), null);
        eq("chose the receiver again after the console: the end still goes back", back(nad + " IN:ps IN:nad"), "home"); eq("on the console when the music ends: stays", back(nad + " IN:ps"), null);
        Screen d = screen(nad + " IN:ps", new ArrayList<>()); d.switched(true); eq("back from the console, then the music ends: home", d.back(), "home"); eq("and the receiver is showing", d.showsReceiver(), true);
        Screen q = new Screen("tv"); q.resumed("home", "a", 1000, 0, "me"); q.resumed("tv", "a", 5000, 4900, "me"); q.stopped("home"); q.resumed("home", "a", 6600, 0, "me"); q.stopped("tv");
        eq("going back soon after a switch: the input app stays known", q.inputApp, "tv"); eq("and the receiver isn't thought to be showing", q.showsReceiver(), false);
        eq("knows the receiver is showing", screen("+home *tv -home", new ArrayList<>()).showsReceiver(), true); eq("not after the console took over", screen("+home *tv -home PS", new ArrayList<>()).showsReceiver(), false);
        eq("PlayStation: on", psAnswer("HTTP/1.1 200 Ok\nhost-id:AB12\nhost-type:PS5\n"), "[AB12, on]"); eq("PlayStation: rest mode", psAnswer("HTTP/1.1 620 Server Standby\r\nhost-id:AB12\r\n"), "[AB12, off]");
        eq("other answers mean nothing", psAnswer("pX\u0001\u0002") + psAnswer("") + psAnswer("HTTP/1.1 500 Error\nhost-id:AB12\n") + psAnswer("HTTP/1.1 200 Ok\n"), "nullnullnullnull");
        eq("PlayStation ports", PlayStation.is("HDMI 4 · PlayStation 5") && PlayStation.is("HDMI 1 · PS4"), true); eq("other ports", PlayStation.is("HDMI 2 · Xbox") || PlayStation.is("HDMI 3 (eARC/ARC)"), false);
        eq("as recorded: learned when it came on, off after two answers", ps("", "0:PORT 0:a- 1:a- 8:a+ 9:a+ 24:a- 25:a- 26:a-"), "[25]a");
        eq("one stray answer isn't off", ps("a", "0:a+ 1:a- 2:a+ 3:a- 4:a+"), "[]a"); eq("off before it was seen on: nothing", ps("a", "0:a- 1:a- 2:a-"), "[]a");
        eq("on again, off again", ps("a", "0:a+ 1:a- 2:a- 9:a+ 10:a- 11:a-"), "[2, 11]a"); eq("not linked: nothing", ps("", "0:a+ 1:a- 2:a-"), "[]");
        eq("one in another room was already on: not that one", ps("", "0:PORT 0:b+ 1:b+ 5:b+ 8:a+ 9:b- 10:b- 11:a- 12:a-"), "[12]a"); eq("another room turns off: nothing", ps("a", "0:a+ 0:b+ 1:b- 2:b- 3:b-"), "[]a");
        eq("another room comes on later: nothing", ps("a", "0:PORT 8:a+ 12:b+ 13:b- 14:b-"), "[]a"); eq("too long after the port: not learned", ps("", "0:PORT 60:a+ 61:a- 62:a-"), "[]");
        eq("a new console on the port: learned", ps("a", "0:PORT 8:c+ 20:c- 21:c-"), "[21]c");
        eq("may show the console: the TV says so", screen(nad + " IN:ps", new ArrayList<>()).mayShow("ps"), true); eq("not while the receiver shows", screen(nad, new ArrayList<>()).mayShow("ps"), false);
        eq("not on Home", screen("+home PS", new ArrayList<>()).mayShow("ps"), false); eq("TV says nothing, console came on: maybe", screen("+home *tv -home PS", new ArrayList<>()).mayShow("ps"), true);
        eq("disconnected: ended", ended("", "stop", "AirPlay20"), true); eq("disconnected, older music listed: ended", ended("AppleMusic", "stop", "AirPlay20"), true);
        eq("disconnected, older music paused: ended", ended("Spotify", "pause", "AirPlay20"), true); eq("paused: not ended", ended("AirPlay", "pause", "AirPlay20"), false);
        eq("playing: not ended", ended("AirPlay", "stream", "AirPlay20"), false); eq("between devices: not ended", ended("AirPlay", "connecting", "AirPlay20"), false);
        eq("receiver shows its own input: not ended", ended("Capture", "stream", "AirPlay20"), false);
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
