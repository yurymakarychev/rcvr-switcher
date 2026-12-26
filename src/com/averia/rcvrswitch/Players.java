package com.averia.rcvrswitch;

import android.content.Context;
import android.net.nsd.*;
import android.os.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Finds BluOS players and Yamaha MusicCast receivers on the home network. All callbacks arrive on the main thread. */
final class Players {
    static final class Player {
        final String id, name, model, host; final int port;
        Player(String id, String name, String model, String host, int port) {
            this.id = id; this.name = name; this.model = model; this.host = host; this.port = port;
        }
    }
    interface Found { void on(Player p); }

    private final NsdManager nsd;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>();
    private final Found found;
    private volatile MulticastSocket socket;
    private NsdManager.DiscoveryListener listener;
    private boolean resolving;

    Players(Context c, Found f) { nsd = c.getApplicationContext().getSystemService(NsdManager.class); found = f; }

    void start() {
        stop();
        ask();
        listener = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo s) { ui.post(() -> { if (listener == this) { queue.add(s); next(); } }); }
            @Override public void onServiceLost(NsdServiceInfo s) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onStartDiscoveryFailed(String t, int e) { }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
        };
        nsd.discoverServices("_musc._tcp.", NsdManager.PROTOCOL_DNS_SD, listener);
    }
    void stop() {
        MulticastSocket s = socket; socket = null; if (s != null) s.close();
        if (listener == null) return;
        NsdManager.DiscoveryListener l = listener; listener = null; queue.clear();
        try { nsd.stopServiceDiscovery(l); } catch (IllegalArgumentException ignored) { }
    }
    /** BluOS' own search, and the standard one that Yamaha uses. Needed because some TVs' built-in search (used below) never gets an answer. */
    private void ask() {
        final MulticastSocket s;
        try { s = new MulticastSocket(); s.setBroadcast(true); s.setSoTimeout(1000); } catch (java.io.IOException e) { return; }
        socket = s;
        Thread t = new Thread(() -> {
            Set<String> seen = Collections.synchronizedSet(new HashSet<>());
            byte[] buf = new byte[2048]; long next = 0; int sent = 0;
            while (socket == s) try {
                long now = SystemClock.elapsedRealtime();
                if (now >= next) { next = now + (++sent < 6 ? 1000 : 10_000); broadcast(s); }
                DatagramPacket r = new DatagramPacket(buf, buf.length); s.receive(r);
                String host = r.getAddress().getHostAddress();
                URL about = Yamaha.description(buf, r.getLength(), host);
                if (about != null && seen.size() < 64 && seen.add(about.toString())) describe(s, about, seen);
                for (String[] x : Lsdp.parse(buf, r.getLength())) {
                    Player p = new Player(x[0], x[1], x[2], host, Integer.parseInt(x[3]));
                    ui.post(() -> { if (socket == s) found.on(p); });
                }
            } catch (SocketTimeoutException ignored) { } catch (java.io.IOException e) { SystemClock.sleep(500); }
        }, "search");
        t.setDaemon(true); t.start();
    }
    private void describe(MulticastSocket s, URL about, Set<String> seen) {
        new Thread(() -> {
            try {
                String[] x = Yamaha.describe(about); if (x == null) return;
                Player p = new Player(x[0], x[1], x[2], about.getHost(), Integer.parseInt(x[3]));
                ui.post(() -> { if (socket == s) found.on(p); });
            } catch (java.io.IOException e) { seen.remove(about.toString()); } // try again at its next answer
        }, "describe").start();
    }
    private static void broadcast(MulticastSocket s) throws java.io.IOException {
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback()) continue;
            try { s.setNetworkInterface(n); s.send(new DatagramPacket(Yamaha.QUERY, Yamaha.QUERY.length, InetAddress.getByName(Yamaha.GROUP), Yamaha.PORT)); } catch (java.io.IOException ignored) { }
            for (InterfaceAddress a : n.getInterfaceAddresses())
                if (a.getBroadcast() != null) try { s.send(new DatagramPacket(Lsdp.QUERY, Lsdp.QUERY.length, a.getBroadcast(), Lsdp.PORT)); } catch (java.io.IOException ignored) { }
        }
    }
    /** Android can resolve only one service at a time. */
    private void next() {
        if (resolving || queue.isEmpty()) return;
        resolving = true;
        nsd.resolveService(queue.poll(), new NsdManager.ResolveListener() {
            @Override public void onResolveFailed(NsdServiceInfo s, int e) { ui.post(() -> { resolving = false; next(); }); }
            @Override public void onServiceResolved(NsdServiceInfo s) {
                ui.post(() -> {
                    resolving = false;
                    if (listener != null && s.getHost() != null) {
                        String mac = attr(s, "mac");
                        found.on(new Player(mac.isEmpty() ? s.getServiceName() : mac, s.getServiceName(), attr(s, "model"),
                            s.getHost().getHostAddress(), s.getPort()));
                    }
                    next();
                });
            }
        });
    }
    private static String attr(NsdServiceInfo s, String k) {
        byte[] b = s.getAttributes().get(k); return b == null ? "" : new String(b, StandardCharsets.UTF_8);
    }
}
