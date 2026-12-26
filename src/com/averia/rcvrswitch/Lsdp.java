package com.averia.rcvrswitch;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** BluOS players' own "who's there?" protocol (UDP port 11430). No Android code, so it can be tested on a computer. */
final class Lsdp {
    static final int PORT = 11430;
    /** Asks every player to answer directly to the sender. */
    static final byte[] QUERY = {6, 'L', 'S', 'D', 'P', 1, 5, 'R', 1, (byte) 0xFF, (byte) 0xFF};

    /** Returns {id, name, model, port} for each player in a reply; an unreadable reply gives an empty list. */
    static List<String[]> parse(byte[] d, int len) {
        List<String[]> out = new ArrayList<>();
        try {
            if (len < 6 || d[1] != 'L' || d[2] != 'S' || d[3] != 'D' || d[4] != 'P') return out;
            for (int at = d[0] & 255; at < len; ) {
                int size = d[at] & 255, end = at + size;
                if (size < 2 || end > len) return out;
                if (d[at + 1] == 'A') announce(d, at + 2, end, out);
                at = end;
            }
        } catch (IndexOutOfBoundsException ignored) { }
        return out;
    }
    private static void announce(byte[] d, int i, int end, List<String[]> out) {
        int n = d[i++] & 255; StringBuilder id = new StringBuilder();
        for (int k = 0; k < n; k++) id.append(String.format("%02X", d[i++]));
        i += 1 + (d[i] & 255); // address: the sender's own address is used instead
        for (int records = d[i++] & 255; records > 0 && i < end; records--) {
            int type = (d[i] & 255) << 8 | d[i + 1] & 255; i += 2;
            Map<String, String> t = new HashMap<>();
            for (int c = d[i++] & 255; c > 0; c--) {
                int a = d[i] & 255; String k = new String(d, i + 1, a, StandardCharsets.UTF_8); i += 1 + a;
                int b = d[i] & 255; t.put(k, new String(d, i + 1, b, StandardCharsets.UTF_8)); i += 1 + b;
            }
            if (i > end) return;
            if (type != 1 && type != 3) continue; // 1 = player, 3 = extra zone of a multi-zone player
            String port = t.getOrDefault("port", "");
            if (!port.matches("[1-9]\\d{0,4}") || Integer.parseInt(port) > 65535) continue;
            out.add(new String[]{type == 1 ? id.toString() : id + ":" + port, t.getOrDefault("name", "BluOS"), t.getOrDefault("model", ""), port});
        }
    }
    private Lsdp() {}
}
