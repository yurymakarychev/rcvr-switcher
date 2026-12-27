package com.averia.rcvrswitch;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.media.tv.TvInputManager;
import android.os.*;
import android.provider.Settings;
import java.io.IOException;
import java.net.*;
import java.util.*;

/** Watches the player and switches the TV when music starts. While the TV is off it only does so if the user chose that. */
public final class WatchService extends Service {
    static volatile int status = R.string.st_off;
    private volatile boolean run, armNow, restarted, screenChanged, poked;
    private volatile HttpURLConnection live;
    private volatile boolean streaming;
    private volatile long holdStatus;
    /** How long the music must be over before the TV goes back. One phone taking over from another takes less than a second. */
    private static final long END_MS = 1500, END_SLOW_MS = 4000; // slow: for receivers that are only asked every two seconds
    private volatile long endWait = END_SLOW_MS;
    private volatile long endedAt; // 0: not ended, or already handled
    /** How long a device must stay off, so a short loss of signal doesn't count. */
    private static final long OFF_MS = 3000;
    private volatile String offPort = "";
    private volatile long offAt; // when another HDMI device turned off; 0: not, or already handled
    private final Set<String> portsOn = Collections.synchronizedSet(new HashSet<>());
    private final Map<String, PlayStation> consoles = new HashMap<>(); // by port; guarded by itself
    private volatile String consoleOff; // the port of a PlayStation that said it turned off
    private boolean played; // music has played since the TV was turned on; used by the loop only
    private String before; // the last music seen before this service started
    private Screen tv; // guarded by itself
    /** How far the screen's history has been read. Nothing from before the TV started counts: a restart doesn't record what it closed. */
    private long seen = System.currentTimeMillis() - Math.min(SystemClock.elapsedRealtime(), 12 * 3_600_000L);
    private final TvInputManager.TvInputCallback ports = new TvInputManager.TvInputCallback() {
        @Override public void onInputStateChanged(String id, int state) {
            // Only the TV's HDMI ports count: some TVs also list the device behind a port separately.
            if (id.equals(new Prefs(WatchService.this).input()) || Inputs.find(WatchService.this, id) == null) return;
            if (state == TvInputManager.INPUT_STATE_CONNECTED) {
                offAt = 0; if (portsOn.add(id)) { synchronized (tv) { tv.deviceTurnedOn(); } synchronized (consoles) { console(id).portOn(SystemClock.elapsedRealtime()); } }
            } else if (portsOn.remove(id)) { offPort = id; offAt = SystemClock.elapsedRealtime(); }
        }
    };
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            stayAwake(); screenOn = Intent.ACTION_SCREEN_ON.equals(i.getAction()); if (!screenOn) { woke = movedOn = interrupted = false; stopSleep(); synchronized (tv) { tv.unsure(); tv.power(false); } }
            screenChanged = true; poke();
        }
    };
    /** Sony TVs tell every app which input they show. It isn't documented, so the app also works without it. */
    private static final String SONY = "com.sony.dtv.tvplayer.intent.";
    private final BroadcastReceiver inputs = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String id = i.getStringExtra(SONY + "extra.INPUT_ID"), port = id == null || id.isEmpty() ? "" : Inputs.port(c, id);
            if (id != null && port.isEmpty()) port = null;
            synchronized (tv) { if (tv.announced(port, new Prefs(c).input())) movedOn = true; else if (tv.showsReceiver()) movedOn = false; }
        }
    };
    /** The Home button never reaches an app, but Android tells that it was pressed. */
    private final BroadcastReceiver homeButton = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { wokeAt = 0; if (sleepAt != 0) keepOn(); }
    };
    private volatile boolean movedOn; // from the receiver straight to another input
    private volatile boolean interrupted; // the music was paused because of that, so it is what to go back to
    private volatile boolean woke; // we turned the TV on for the music, and nobody has used it for anything else since
    /** Android has told every app that the screen is on. Apps are told one after another, so by then the TV's own services have started. */
    private volatile boolean screenOn;
    /** For how long after that the TV may still close the receiver's screen on its own; it is then opened once more. */
    private static final long SETTLE_MS = 20_000;
    private volatile long wokeAt; // when we opened it; 0: long ago, already opened again, or someone pressed Home or we left it ourselves
    /** How long the TV stays on after that music, and how long before the end it says so. */
    private static final long SLEEP_MS = 60_000, WARN_MS = 15_000;
    private volatile long sleepAt; // when to turn the TV off; 0: not
    private boolean warned; // used by watchLeaving only
    private PowerManager.WakeLock awake;
    private Thread worker, leaver, asker;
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
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rcvrswitch:listen");
        awake.setReferenceCounted(false); stayAwake();
        before = new Prefs(this).p.getString("lastSession", "");
        tv = new Screen(new Prefs(this).p.getString("tvApp", ""));
        IntentFilter s = new IntentFilter(SONY + "action.INPUT_CHANGED");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(inputs, s, Context.RECEIVER_EXPORTED); else registerReceiver(inputs, s);
        IntentFilter h = new IntentFilter("android.intent.action.CLOSE_SYSTEM_DIALOGS");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(homeButton, h, Context.RECEIVER_EXPORTED); else registerReceiver(homeButton, h);
        TvInputManager m = getSystemService(TvInputManager.class);
        for (Inputs.Port x : Inputs.all(this)) if (x.on()) portsOn.add(x.id);
        if (m != null) m.registerCallback(ports, new Handler(Looper.getMainLooper()));
        run = true;
        worker = new Thread(this::loop, "watch"); worker.start();
        leaver = new Thread(this::watchLeaving, "leaving"); leaver.start();
        asker = new Thread(this::askConsole, "console"); asker.start();
    }
    @Override public int onStartCommand(Intent i, int f, int id) { if (i != null && i.getBooleanExtra("now", false)) { armNow = true; poke(); }
        if (i != null && i.getBooleanExtra("restarted", false) && !before.isEmpty()) { restarted = true; poke(); } return START_STICKY; }
    @Override public void onDestroy() { run = false; unregisterReceiver(screen); unregisterReceiver(inputs); unregisterReceiver(homeButton);
        TvInputManager m = getSystemService(TvInputManager.class); if (m != null) m.unregisterCallback(ports);
        poke(); worker.interrupt(); leaver.interrupt(); asker.interrupt(); search.stop(); awake.release(); stopSleep(); status = R.string.st_off; }
    @Override public IBinder onBind(Intent i) { return null; }

    /** Keeps a TV that is off from falling into deep sleep, where nothing can be heard. Its screen stays off. */
    private void stayAwake() {
        if (new Prefs(this).wake() && !getSystemService(PowerManager.class).isInteractive()) awake.acquire(); else awake.release();
    }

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
            boolean off = !pm.isInteractive();
            if (screenChanged) { screenChanged = false; if (off) t.off(p.p.getString("lastSession", "")); else t.reset(); etag = ""; }
            if (restarted) { restarted = false; t.resume(before); etag = ""; }
            if (armNow) { armNow = false; t.arm(); etag = ""; }
            if (off) { played = streaming = interrupted = false; endedAt = offAt = 0; }
            if (off && !p.wake()) { t.reset(); etag = ""; wait = 5000; }
            else try {
                boolean yamaha = Yamaha.is(p.playerId());
                Net.Reading r = yamaha ? Yamaha.read(p.host(), p.port())
                    : Net.read(Net.status(p.host(), p.port(), etag, 15, c -> { live = c; if (poked) throw new IOException("poked"); }));
                if (!run) return;
                if (poked) continue;
                boolean on = r.music, unsure = r.unsure; long now = SystemClock.elapsedRealtime();
                failures = 0; etag = r.etag;
                boolean wakes = off && !unsure && t.wakes(on, r.ended(p.p.getString("lastSession", "")), r.session, now);
                if (off) { if (wakes) { status = turnOn(pm); played = woke; holdStatus = SystemClock.elapsedRealtime() + 60_000; } }
                else {
                    if (!unsure) streaming = on;
                    if (on) { played = true; endedAt = 0; }
                    else if (!r.ended(p.p.getString("lastSession", ""))) endedAt = 0;
                    else { interrupted = false; if (played) { played = false; endWait = etag.isEmpty() || yamaha ? END_SLOW_MS : END_MS; endedAt = now; } }
                    if (!unsure && t.update(on, r.session)) { status = act(); holdStatus = now + 60_000; interrupted &= status == R.string.st_skip; }
                    if (on) stopSleep();
                    else if (!unsure && now > holdStatus) status = on ? R.string.st_play : R.string.st_wait;
                }
                if (on && !r.session.equals(p.p.getString("lastSession", ""))) p.p.edit().putString("lastSession", r.session).apply();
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
                boolean left = look();
                if (left && !movedOn && woke && wokeAt != 0 && SystemClock.elapsedRealtime() - wokeAt < SETTLE_MS) { wokeAt = 0; left = !showReceiver(false); }
                if (left || movedOn) woke = false;
                if (left && !catchUp && p.pause() && streaming) pauseMusic(R.string.st_paused);
                if (movedOn) { movedOn = false; if (p.pause() && streaming) interrupted = pauseMusic(R.string.st_paused); }
                if (endedAt != 0 && SystemClock.elapsedRealtime() - endedAt >= endWait) {
                    endedAt = 0; boolean sleep = woke && p.sleep() && TurnOff.allowed(this);
                    if (sleep) synchronized (tv) { tv.goingHome(System.currentTimeMillis()); }
                    if ((p.goBack() || sleep) && goBack() && sleep) { warned = false; sleepAt = SystemClock.elapsedRealtime() + SLEEP_MS; }
                }
                if (sleepAt != 0) sleepSoon();
                if (offAt != 0 && SystemClock.elapsedRealtime() - offAt >= OFF_MS) { offAt = 0; if (!catchUp && p.goBack()) deviceOff(offPort); }
                String c = consoleOff; if (c != null) { consoleOff = null; if (!catchUp && p.goBack()) deviceOff(c); }
                catchUp = false; wait = streaming || endedAt != 0 || sleepAt != 0 ? 300 : 1000;
            }
            try { Thread.sleep(wait); } catch (InterruptedException x) { if (!run) return; }
        }
    }
    /** The music that turned the TV on is over. Turns the TV off again, unless someone uses it. */
    private void sleepSoon() {
        long at = sleepAt, left = at - SystemClock.elapsedRealtime(); boolean used; synchronized (tv) { used = tv.usedSince(); }
        if (at == 0) return;
        if (used) keepOn();
        else if (left > 0) { if (left <= WARN_MS && !warned) { warned = true; Notice.turningOff(this, this::keepOn); } }
        else { stopSleep(); TurnOff.now(this); }
    }
    private void stopSleep() { if (sleepAt != 0) { sleepAt = 0; Notice.done(); } }
    private void keepOn() { woke = false; stopSleep(); }

    private PlayStation console(String port) {
        PlayStation x = consoles.get(port);
        if (x == null) consoles.put(port, x = new PlayStation(new Prefs(this).p.getString("console:" + port, "")));
        return x;
    }
    /** While a PlayStation may be on the screen, asks it every second whether it is still on. */
    private void askConsole() {
        PowerManager pm = getSystemService(PowerManager.class); Prefs p = new Prefs(this);
        InetAddress at = null; int silent = 0; byte[] buf = new byte[2048];
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            while (run) {
                String port = null; boolean learning = false; long began = SystemClock.elapsedRealtime();
                if (!portsOn.isEmpty() && pm.isInteractive() && p.goBack() && canSeeLeaving(this))
                    for (Inputs.Port x : Inputs.all(this)) {
                        if (!x.on() || x.id.equals(p.input()) || !PlayStation.is(x.label)) continue;
                        boolean l, shown; synchronized (consoles) { l = console(x.id).learning(began); } synchronized (tv) { shown = tv.mayShow(x.id); }
                        if (l || shown) { port = x.id; learning = l; if (shown) break; }
                    }
                if (port == null) { at = null; Thread.sleep(1000); continue; }
                if (learning || silent > 4) at = null;
                ask(s, at); boolean answered = false;
                for (long left; (left = began + 1000 - SystemClock.elapsedRealtime()) > 0; ) try {
                    s.setSoTimeout((int) left);
                    DatagramPacket r = new DatagramPacket(buf, buf.length); s.receive(r);
                    String[] a = PlayStation.parse(buf, r.getLength()); if (a == null) continue;
                    synchronized (consoles) {
                        PlayStation c = console(port); String known = c.id;
                        if (c.heard(a[0], a[1].equals("on"), SystemClock.elapsedRealtime())) consoleOff = port;
                        if (!known.equals(c.id)) p.p.edit().putString("console:" + port, c.id).apply();
                        if (a[0].equals(c.id)) { at = r.getAddress(); answered = true; }
                    }
                } catch (SocketTimeoutException e) { break; } catch (IOException e) { Thread.sleep(200); }
                silent = answered ? 0 : silent + 1;
            }
        } catch (InterruptedException | SocketException e) { } // stopping, or no network: the HDMI signal still tells, only later
    }
    private static void ask(DatagramSocket s, InetAddress at) {
        List<InetAddress> to = new ArrayList<>();
        if (at != null) to.add(at);
        else try { for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
            if (n.isUp() && !n.isLoopback()) for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null) to.add(a.getBroadcast());
        } catch (SocketException e) { return; } // no network right now
        for (InetAddress a : to) for (int i = 0; i < PlayStation.PORTS.length; i++)
            try { s.send(new DatagramPacket(PlayStation.QUERIES[i], PlayStation.QUERIES[i].length, a, PlayStation.PORTS[i])); } catch (IOException ignored) { }
    }
    /** The music is over: show what was on the screen before it, unless someone may be using a protected device. */
    private boolean goBack() {
        String app; boolean sure; synchronized (tv) { app = tv.back(); sure = tv.sure(); if (woke && tv.showsReceiver()) app = ""; }
        if (app == null || !Settings.canDrawOverlays(this)) return false;
        Set<String> g = new Prefs(this).guarded();
        if (!sure) for (Inputs.Port x : Inputs.all(this)) if (g.contains(x.id) && x.on()) return false; // it may be the one showing
        if (!leaveFor(app)) return false;
        status = R.string.st_back; holdStatus = SystemClock.elapsedRealtime() + 60_000; return true;
    }
    /** Leaves the TV's inputs for an app. That is us, not the TV closing the receiver's screen, so it must not be opened again. */
    private boolean leaveFor(String app) { wokeAt = 0; return Inputs.reopen(this, app); }
    /** Another HDMI device turned off: show the music if it is playing, or what was on before. */
    private void deviceOff(String device) {
        if (!Settings.canDrawOverlays(this)) return;
        Prefs p = new Prefs(this); Set<String> g = p.guarded(); boolean guarded = false, other = false; String next;
        for (Inputs.Port x : Inputs.all(this)) if (x.on() && !x.id.equals(p.input()) && !x.id.equals(device)) { other = true; guarded |= g.contains(x.id); }
        synchronized (tv) { next = tv.afterDevice(device, guarded, other, streaming || interrupted); }
        if (next == null) return;
        if (!next.equals(Screen.RECEIVER)) leaveFor(next);
        else if (showReceiver(true) && streaming) { status = R.string.st_sw; holdStatus = SystemClock.elapsedRealtime() + 60_000; }
    }
    /** Music started while the TV was off. Nobody is watching anything, so there is nothing to protect. */
    private int turnOn(PowerManager pm) {
        if (!Settings.canDrawOverlays(this)) return R.string.st_perm;
        if (pm.isInteractive()) return R.string.st_play; // someone was faster
        screenOn = false; Inputs.wake(this);
        // Opening an input too early makes a Sony's input screen hang, and Android then closes it.
        try {
            for (int i = 0; i < 50 && !pm.isInteractive(); i++) Thread.sleep(100);
            if (!pm.isInteractive()) return R.string.st_fail;
            for (int i = 0; i < 150 && !screenOn; i++) Thread.sleep(100);
            Thread.sleep(1500);
        } catch (InterruptedException e) { return R.string.st_fail; }
        if (!pm.isInteractive()) return R.string.st_wait; // someone turned it off again
        if (!showReceiver(false)) return R.string.st_fail;
        wokeAt = SystemClock.elapsedRealtime(); woke = true; return R.string.st_sw;
    }
    private boolean showReceiver(boolean fromDeadInput) {
        if (!Inputs.show(this, new Prefs(this).input())) return false;
        synchronized (tv) { tv.switched(fromDeadInput); }
        return true;
    }
    /** Music that also plays in other rooms is left alone: pausing would stop it everywhere. */
    private boolean inOtherRooms() {
        Prefs p = new Prefs(this);
        try { return Yamaha.is(p.playerId()) ? Yamaha.grouped(p.host(), p.port()) : Net.grouped(p.host(), p.port()); } catch (IOException e) { return false; }
    }
    private boolean pauseMusic(int why) {
        Prefs p = new Prefs(this);
        if (inOtherRooms()) return false;
        try { if (Yamaha.is(p.playerId())) Yamaha.pause(p.host(), p.port()); else Net.pause(p.host(), p.port()); } catch (IOException e) { return false; }
        status = why; holdStatus = SystemClock.elapsedRealtime() + 60_000; return true;
    }

    /** Music started: switch, unless a protected device is on the screen. Then show a message and pause the music. */
    private int act() {
        Prefs p = new Prefs(this); Set<String> g = p.guarded(); Inputs.Port on = null; Set<String> ids = new HashSet<>();
        for (Inputs.Port x : Inputs.all(this)) if (g.contains(x.id) && x.on()) { on = x; ids.add(x.id); }
        if (on != null) {
            boolean sees = canSeeLeaving(this), block, there;
            if (sees) look();
            synchronized (tv) { block = !sees || tv.mayShowProtected(ids); there = sees && tv.showsReceiver(); }
            if (block) { Notice.busy(this, on.label, inOtherRooms()); pauseMusic(R.string.st_skip); return R.string.st_skip; }
            if (there) return R.string.st_play; // nothing to switch, and someone may have moved on to the protected device
        }
        if (!Settings.canDrawOverlays(this)) return R.string.st_perm;
        if (canSeeLeaving(this)) look();
        synchronized (tv) { if (sleepAt == 0 && !tv.showsReceiver()) woke = false; } // someone was watching something else
        return showReceiver(false) ? R.string.st_sw : R.string.st_fail;
    }
}
