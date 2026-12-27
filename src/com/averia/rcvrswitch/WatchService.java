package com.averia.rcvrswitch;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.media.tv.TvInputManager;
import android.os.*;
import android.provider.Settings;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.*;

/** Runs while the TV is on: watches the player and switches the TV when music starts. */
public final class WatchService extends Service {
    static volatile int status = R.string.st_off;
    private volatile boolean run, armNow, restarted, screenChanged, poked;
    private volatile HttpURLConnection live;
    private volatile boolean streaming;
    private volatile long holdStatus;
    /** How long the music must be over before the TV goes back. One phone taking over from another takes less than a second. */
    private static final long END_MS = 4000;
    private volatile long endedAt; // 0: not ended, or already handled
    /** How long a protected device must stay off, so a short loss of signal doesn't count. */
    private static final long OFF_MS = 3000;
    private volatile long offAt; // when a protected device turned off; 0: not, or already handled
    private final Set<String> portsOn = new HashSet<>(); // used on the main thread only
    private boolean played; // music has played since the TV was turned on; used by the loop only
    private String before; // the last music seen before this service started
    private Screen tv; // guarded by itself
    /** How far the screen's history has been read. Nothing from before the TV started counts: a restart doesn't record what it closed. */
    private long seen = System.currentTimeMillis() - Math.min(SystemClock.elapsedRealtime(), 12 * 3_600_000L);
    private final TvInputManager.TvInputCallback ports = new TvInputManager.TvInputCallback() {
        @Override public void onInputStateChanged(String id, int state) {
            if (!new Prefs(WatchService.this).guarded().contains(id)) return;
            if (state == TvInputManager.INPUT_STATE_CONNECTED) {
                offAt = 0; if (portsOn.add(id)) synchronized (tv) { tv.protectedTurnedOn(); }
            } else if (portsOn.remove(id)) offAt = SystemClock.elapsedRealtime();
        }
    };
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { screenChanged = true; poke(); }
    };
    private Thread worker, leaver;
    private Players search;

    static void start(Context c) { start(c, false); }
    static void start(Context c, boolean restarted) { c.startForegroundService(new Intent(c, WatchService.class).putExtra("restarted", restarted)); }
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
        before = new Prefs(this).p.getString("lastSession", "");
        tv = new Screen(new Prefs(this).p.getString("tvApp", ""));
        TvInputManager m = getSystemService(TvInputManager.class);
        for (Inputs.Port x : Inputs.all(this)) if (x.on()) portsOn.add(x.id);
        if (m != null) m.registerCallback(ports, new Handler(Looper.getMainLooper()));
        run = true;
        worker = new Thread(this::loop, "watch"); worker.start();
        leaver = new Thread(this::watchLeaving, "leaving"); leaver.start();
    }
    @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && i.getBooleanExtra("now", false)) { armNow = true; poke(); }
        if (i != null && i.getBooleanExtra("restarted", false) && !before.isEmpty()) { restarted = true; poke(); } return START_STICKY; }
    @Override public void onDestroy() { run = false; unregisterReceiver(screen);
        TvInputManager m = getSystemService(TvInputManager.class); if (m != null) m.unregisterCallback(ports);
        poke(); worker.interrupt(); leaver.interrupt(); search.stop(); status = R.string.st_off; }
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
            if (restarted) { restarted = false; t.resume(before); etag = ""; }
            if (armNow) { armNow = false; t.arm(); etag = ""; }
            if (!pm.isInteractive()) { t.reset(); played = streaming = false; endedAt = offAt = 0; etag = ""; wait = 5000; }
            else try {
                boolean yamaha = Yamaha.is(p.playerId());
                Net.Reading r = yamaha ? Yamaha.read(p.host(), p.port())
                    : Net.read(Net.status(p.host(), p.port(), etag, 15, c -> { live = c; if (poked) throw new IOException("poked"); }));
                if (!run) return;
                if (poked) continue;
                boolean on = r.music, unsure = r.unsure; long now = SystemClock.elapsedRealtime();
                failures = 0; etag = r.etag; if (!unsure) streaming = on;
                if (on) { played = true; endedAt = 0; }
                else if (!r.ended(p.p.getString("lastSession", ""))) endedAt = 0;
                else if (played) { played = false; endedAt = now; }
                if (on && !r.session.equals(p.p.getString("lastSession", ""))) p.p.edit().putString("lastSession", r.session).apply();
                if (!unsure && t.update(on, r.session)) { status = act(); holdStatus = now + 60_000; }
                else if (!unsure && now > holdStatus) status = on ? R.string.st_play : R.string.st_wait;
                // A BluOS player answers as soon as something changes; still, never ask more than once a second.
                wait = etag.isEmpty() && !yamaha ? 2000 : Math.max(0, began + 1000 - now);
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

    /** Reads what has appeared on the screen since the last look. Returns true if the TV's input screen was left. */
    private boolean look() {
        synchronized (tv) {
            SharedPreferences saved = new Prefs(this).p;
            long now = System.currentTimeMillis(), switched = saved.getLong("switchedAt", Long.MAX_VALUE); boolean left = false;
            UsageEvents events = getSystemService(UsageStatsManager.class).queryEvents(Math.min(seen, now), now + 1000);
            UsageEvents.Event e = new UsageEvents.Event(); String before = tv.inputApp;
            while (events != null && events.getNextEvent(e)) {
                seen = e.getTimeStamp() + 1;
                if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED)
                    left = tv.resumed(e.getPackageName(), e.getClassName(), e.getTimeStamp(), switched, getPackageName());
                else if (e.getEventType() == UsageEvents.Event.ACTIVITY_STOPPED) left |= tv.stopped(e.getPackageName());
                else if (e.getEventType() == UsageEvents.Event.DEVICE_SHUTDOWN) { tv.restarted(); left = false; } // in case the clock was wrong at startup
                else if (e.getEventType() == UsageEvents.Event.SCREEN_INTERACTIVE) tv.power(true);
                else if (e.getEventType() == UsageEvents.Event.SCREEN_NON_INTERACTIVE) { tv.power(false); left = false; }
            }
            if (!before.equals(tv.inputApp)) saved.edit().putString("tvApp", tv.inputApp).apply();
            return left;
        }
    }

    /** Pauses the music when someone leaves the receiver's screen: the TV's own sound is about to replace it. */
    private void watchLeaving() {
        PowerManager pm = getSystemService(PowerManager.class);
        Prefs p = new Prefs(this); boolean catchUp = true; // the first look only learns what is on screen now
        while (run) {
            long wait = 2000;
            if (pm.isInteractive() && canSeeLeaving(this)) {
                if (look() && !catchUp && p.pause() && streaming) pauseMusic(R.string.st_paused);
                if (endedAt != 0 && SystemClock.elapsedRealtime() - endedAt >= END_MS) { endedAt = 0; if (p.goBack()) goBack(); }
                if (offAt != 0 && SystemClock.elapsedRealtime() - offAt >= OFF_MS) { offAt = 0; if (!catchUp && p.goBack()) protectedOff(); }
                catchUp = false; wait = streaming ? 300 : 1000;
            }
            try { Thread.sleep(wait); } catch (InterruptedException x) { if (!run) return; }
        }
    }
    /** The music is over: show what was on the screen before it, unless someone may be using a protected device. */
    private void goBack() {
        String app; synchronized (tv) { app = tv.back(); }
        if (app == null || !Settings.canDrawOverlays(this)) return;
        Set<String> g = new Prefs(this).guarded();
        for (Inputs.Port x : Inputs.all(this)) if (g.contains(x.id) && x.on()) return; // the TV doesn't say which port is showing
        if (Inputs.reopen(this, app)) { status = R.string.st_back; holdStatus = SystemClock.elapsedRealtime() + 60_000; }
    }
    /** A protected device turned off, so its input shows nothing: show the music if it is playing, or what was on before. */
    private void protectedOff() {
        if (!Settings.canDrawOverlays(this)) return;
        Prefs p = new Prefs(this); Set<String> g = p.guarded(); boolean other = false, input, receiver; String app;
        for (Inputs.Port x : Inputs.all(this)) if (x.on() && !x.id.equals(p.input())) { if (g.contains(x.id)) return; other = true; }
        synchronized (tv) { input = tv.showsInput(); receiver = tv.showsReceiver(); app = tv.afterProtected(); }
        if (!input || other && !receiver) return; // someone may be watching the other device
        if (streaming || receiver) { if (showReceiver()) { status = R.string.st_sw; holdStatus = SystemClock.elapsedRealtime() + 60_000; } }
        else if (app != null && !other) Inputs.reopen(this, app);
    }
    private boolean showReceiver() {
        if (!Inputs.show(this, new Prefs(this).input())) return false;
        synchronized (tv) { tv.switched(); }
        return true;
    }
    /** Music that also plays in other rooms is left alone: pausing would stop it everywhere. */
    private boolean inOtherRooms() {
        Prefs p = new Prefs(this);
        try { return Yamaha.is(p.playerId()) ? Yamaha.grouped(p.host(), p.port()) : Net.grouped(p.host(), p.port()); } catch (IOException e) { return false; }
    }
    private void pauseMusic(int why) {
        Prefs p = new Prefs(this);
        if (inOtherRooms()) return;
        try { if (Yamaha.is(p.playerId())) Yamaha.pause(p.host(), p.port()); else Net.pause(p.host(), p.port()); } catch (IOException e) { return; }
        status = why; holdStatus = SystemClock.elapsedRealtime() + 60_000;
    }

    /** Music started: switch, unless a protected device is on the screen. Then show a message and pause the music. */
    private int act() {
        Prefs p = new Prefs(this); Set<String> g = p.guarded(); Inputs.Port on = null;
        for (Inputs.Port x : Inputs.all(this)) if (g.contains(x.id) && x.on()) { on = x; break; }
        if (on != null) {
            boolean sees = canSeeLeaving(this), block, there;
            if (sees) look();
            synchronized (tv) { block = !sees || tv.mayShowProtected(); there = sees && tv.showsReceiver(); }
            if (block) { Notice.busy(this, on.label, inOtherRooms()); pauseMusic(R.string.st_skip); return R.string.st_skip; }
            if (there) return R.string.st_play; // nothing to switch, and someone may have moved on to the protected device
        }
        if (!Settings.canDrawOverlays(this)) return R.string.st_perm;
        if (canSeeLeaving(this)) look();
        return showReceiver() ? R.string.st_sw : R.string.st_fail;
    }
}
