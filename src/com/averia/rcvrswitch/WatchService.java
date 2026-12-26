package com.averia.rcvrswitch;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import java.util.*;

/** Runs while the TV is on: polls the player and switches the TV when a new AirPlay stream starts. */
public final class WatchService extends Service {
    static volatile int status = R.string.st_off;
    private volatile boolean run, armNow;
    private Thread worker;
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
        run = true;
        worker = new Thread(this::loop, "watch"); worker.start();
    }
    @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && i.getBooleanExtra("now", false)) armNow = true; return START_STICKY; }
    @Override public void onDestroy() { run = false; worker.interrupt(); search.stop(); status = R.string.st_off; }
    @Override public IBinder onBind(Intent i) { return null; }

    private void loop() {
        Trigger t = new Trigger();
        PowerManager pm = getSystemService(PowerManager.class);
        Handler ui = new Handler(Looper.getMainLooper());
        String watching = ""; int failures = 0; long holdStatus = 0;
        while (run) {
            Prefs p = new Prefs(this); long wait = 2000, now = SystemClock.elapsedRealtime();
            if (!p.playerId().equals(watching)) { watching = p.playerId(); t.reset(); }
            if (armNow) { armNow = false; t.arm(); }
            if (!pm.isInteractive()) { t.reset(); wait = 5000; }
            else try {
                boolean on = Net.isAirPlay(Net.status(p.host(), p.port()));
                failures = 0;
                if (t.update(on, now)) { status = act(this); holdStatus = now + 60_000; }
                else if (now > holdStatus) status = on ? R.string.st_play : R.string.st_wait;
            } catch (Exception e) {
                // Unknown is not "stopped": leave the trigger alone so a network blip cannot steal the screen.
                if (++failures % 15 == 3) { status = R.string.st_lost; ui.post(() -> { if (run) search.start(); }); }
            }
            try { Thread.sleep(wait); } catch (InterruptedException e) { return; }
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
