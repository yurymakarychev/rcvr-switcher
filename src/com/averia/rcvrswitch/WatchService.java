package com.averia.rcvrswitch;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.*;

/** Runs while the TV is on: watches the player and switches the TV when a new AirPlay stream starts. */
public final class WatchService extends Service {
    static volatile int status = R.string.st_off;
    private volatile boolean run, armNow, screenChanged, poked;
    private volatile HttpURLConnection live;
    private volatile boolean streaming, screenFlipped;
    private volatile long holdStatus;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { screenChanged = screenFlipped = true; poke(); }
    };
    private Thread worker, leaver;
    private Players search;

    static void start(Context c) { c.startForegroundService(new Intent(c, WatchService.class)); }
    /** For when someone turns switching on themselves: also switches for music that is already playing. */
    static void startNow(Context c) { c.startForegroundService(new Intent(c, WatchService.class).putExtra("now", true)); }
    static void stop(Context c) { c.stopService(new Intent(c, WatchService.class)); }

    @Override public void onCreate() {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("w", getString(R.string.app), NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "w").setContentTitle(getString(R.string.n_run))
            .setSmallIcon(android.R.drawable.ic_media_play).build());
        // If the player's address changed, find it again by its identity.
        search = new Players(this, x -> { Prefs p = new Prefs(this); if (x.id.equals(p.playerId())) { p.player(x); search.stop(); } });
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_SCREEN_ON); registerReceiver(screen, f);
        run = true;
        worker = new Thread(this::loop, "watch"); worker.start();
        leaver = new Thread(this::watchLeaving, "leaving"); leaver.start();
    }
    @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && i.getBooleanExtra("now", false)) { armNow = true; poke(); } return START_STICKY; }
    @Override public void onDestroy() { run = false; unregisterReceiver(screen); poke(); worker.interrupt(); leaver.interrupt(); search.stop(); status = R.string.st_off; }
    @Override public IBinder onBind(Intent i) { return null; }

    /** Something changed on our side: stop waiting for the player and look again now. */
    private void poke() {
        poked = true; HttpURLConnection c = live;
        if (c != null) new Thread(c::disconnect, "poke").start(); // not allowed on the main thread
    }

    private void loop() {
        Trigger t = new Trigger();
        PowerManager pm = getSystemService(PowerManager.class);
        Handler ui = new Handler(Looper.getMainLooper());
        String watching = "", etag = ""; int failures = 0;
        while (run) {
            poked = false;
            Prefs p = new Prefs(this); long began = SystemClock.elapsedRealtime(), wait;
            if (!p.playerId().equals(watching)) { watching = p.playerId(); t.reset(); etag = ""; }
            if (screenChanged) { screenChanged = false; t.reset(); etag = ""; }
            if (armNow) { armNow = false; t.arm(); etag = ""; }
            if (!pm.isInteractive()) { t.reset(); etag = ""; wait = 5000; }
            else try {
                String xml = Net.status(p.host(), p.port(), etag, 15, c -> { live = c; if (poked) throw new IOException("poked"); });
                if (!run) return;
                if (poked) continue;
                boolean on = Net.isAirPlay(xml); long now = SystemClock.elapsedRealtime();
                failures = 0; etag = Net.etag(xml); streaming = on;
                if (t.update(on, Net.session(xml))) { status = act(this); holdStatus = now + 60_000; }
                else if (now > holdStatus) status = on ? R.string.st_play : R.string.st_wait;
                // The player answers as soon as something changes; still, never ask more than once a second.
                wait = etag.isEmpty() ? 2000 : Math.max(0, began + 1000 - now);
            } catch (Exception e) {
                if (poked) continue;
                // Unknown is not "stopped": leave the trigger alone so a network blip cannot steal the screen.
                etag = ""; wait = 2000;
                if (++failures % 15 == 3) { status = R.string.st_lost; ui.post(() -> { if (run) search.start(); }); }
            } finally { live = null; }
            if (poked) continue;
            try { Thread.sleep(wait); } catch (InterruptedException e) { if (!run) return; }
        }
    }

    /** Whether the user allowed "Usage access", which shows when an app's screen is left. */
    static boolean canSeeLeaving(Context c) {
        return c.getSystemService(AppOpsManager.class).checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(), c.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** Pauses the music when someone leaves the receiver's screen: the TV's own sound is about to replace it. */
    private void watchLeaving() {
        UsageStatsManager usage = getSystemService(UsageStatsManager.class);
        PowerManager pm = getSystemService(PowerManager.class);
        Prefs p = new Prefs(this); Leaving l = new Leaving(p.p.getString("tvApp", ""));
        long from = System.currentTimeMillis() - 3_600_000; boolean catchUp = true; // first pass only learns
        while (run) {
            if (screenFlipped) { screenFlipped = false; l.reset(); }
            long wait = 2000;
            if (p.pause() && pm.isInteractive() && canSeeLeaving(this)) {
                long now = System.currentTimeMillis(), switched = p.p.getLong("switchedAt", Long.MAX_VALUE - 10_000); boolean left = false;
                UsageEvents events = usage.queryEvents(Math.min(from, now), now + 1000); UsageEvents.Event e = new UsageEvents.Event();
                while (events != null && events.getNextEvent(e)) {
                    from = e.getTimeStamp() + 1; String app = e.getPackageName();
                    if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                        String known = l.tvApp; l.shown(app, e.getClassName(), e.getTimeStamp(), switched, getPackageName());
                        if (!known.equals(l.tvApp)) p.p.edit().putString("tvApp", l.tvApp).apply();
                        left = l.resumed(app, e.getClassName());
                    } else if (e.getEventType() == UsageEvents.Event.ACTIVITY_STOPPED) left |= l.stopped(app);
                }
                if (left && !catchUp && streaming && !screenFlipped) try {
                    Net.pause(p.host(), p.port()); status = R.string.st_paused; holdStatus = SystemClock.elapsedRealtime() + 60_000;
                } catch (IOException ignored) { }
                catchUp = false; wait = streaming ? 300 : 1000;
            } else { from = System.currentTimeMillis(); l.reset(); }
            try { Thread.sleep(wait); } catch (InterruptedException x) { if (!run) return; }
        }
    }

    /** Music started: switch, unless a protected device is on. */
    static int act(Context c) {
        Prefs p = new Prefs(c); Set<String> g = p.guarded();
        for (Inputs.Port x : Inputs.all(c)) if (g.contains(x.id) && x.on()) { Notice.busy(c, x.label, p.inputName()); return R.string.st_skip; }
        if (!Settings.canDrawOverlays(c)) return R.string.st_perm;
        return Inputs.show(c, p.input()) ? R.string.st_sw : R.string.st_fail;
    }
}
