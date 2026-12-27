package com.averia.rcvrswitch;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Setup in seven short steps, then a simple main screen. Everything works with the TV remote. */
public final class MainActivity extends Activity {
    private static final int STEPS = 7, HOME = 99, WAKE = 98; // WAKE: what to know before the app may turn the TV on
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String, Players.Player> players = new LinkedHashMap<>();
    private Prefs p;
    private Players search;
    private int step;
    private boolean moved, asked;
    private LinearLayout body;
    private Runnable refresh;
    private String shown = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = new Prefs(this);
        search = new Players(this, x -> {
            Players.Player old = players.put(x.id, x);
            if (step != 1 || old != null && old.name.equals(x.name)) return;
            redraw();
            if (moved) return; // until the remote is used, highlight the saved player, or else the top one
            View saved = body.findViewWithTag("first");
            (saved != null ? saved : body.getChildAt(3)).requestFocus();
        });
        step = b != null ? b.getInt("step") : p.ready() ? HOME : p.p.getInt("step", 0);
    }
    @Override protected void onSaveInstanceState(Bundle b) { b.putInt("step", step); }
    @Override protected void onResume() { super.onResume(); if (p.on()) WatchService.start(this); go(step); ui.post(tick); }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); search.stop(); }
    @Override public void onBackPressed() {
        if (step == WAKE) go(HOME); else if (step == HOME || step == 0) { if (step == 0 && p.ready()) go(HOME); else super.onBackPressed(); } else go(step - 1);
    }
    @Override public void onUserInteraction() { moved = true; }
    /** Keeps port states, permission and status on screen up to date. */
    private final Runnable tick = new Runnable() {
        @Override public void run() { if (refresh != null) refresh.run(); ui.postDelayed(this, 1000); }
    };

    private void go(int s) { step = s; shown = ""; moved = false; if (s < STEPS) p.p.edit().putInt("step", s).apply(); if (s == 1) { players.clear(); search.start(); } else search.stop(); redraw(); }

    private void redraw() {
        View f = getCurrentFocus(); Object focused = f == null || shown.isEmpty() ? null : f.getTag();
        refresh = null;
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL); v.setPadding(dp(72), dp(36), dp(72), dp(36)); body = v;
        if (step < STEPS) text(getString(R.string.step, step + 1, STEPS), 14, 0xFFF2A541);
        switch (step) {
            case 0: page(R.string.w_t, R.string.w_b); nav(R.string.start, true); break;
            case 1: receiver(); break;
            case 2: port(); break;
            case 3: guard(); break;
            case 4: permission(); break;
            case 5: pausing(); break;
            case 6: tryIt(); break;
            case WAKE: waking(); break;
            default: home();
        }
        ScrollView s = new ScrollView(this); s.setBackgroundColor(0xFF10222C); s.setFillViewport(true); s.addView(v);
        setContentView(s);
        View again = focused == null ? null : v.findViewWithTag(focused);
        if (again == null) again = v.findViewWithTag("first");
        if (again == null) again = v.findViewWithTag("nav");
        if (again == null || !again.requestFocus()) v.requestFocus();
        shown = signature();
    }

    private void receiver() {
        page(R.string.p_t, R.string.p_b);
        List<Players.Player> sorted = new ArrayList<>(players.values());
        sorted.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        for (Players.Player x : sorted)
            choice("p" + x.id, x.name + (x.model.isEmpty() ? "" : "  ·  " + x.model), x.id.equals(p.playerId()), () -> { p.player(x); go(2); });
        TextView t = text(getString(R.string.p_search), 14, 0xFF9FB3BD);
        long begun = SystemClock.elapsedRealtime();
        refresh = () -> { if (players.isEmpty() && SystemClock.elapsedRealtime() - begun > 8000) t.setText(R.string.p_none); };
        button("again", getString(R.string.p_again), () -> go(1));
        nav(R.string.next, !p.playerId().isEmpty());
    }
    private void port() {
        page(R.string.h_t, R.string.h_b);
        List<Inputs.Port> ports = Inputs.all(this);
        if (ports.isEmpty()) text(getString(R.string.h_none), 18, 0xFFFFB4A2);
        for (Inputs.Port x : ports)
            choice(x.id, line(x), x.id.equals(p.input()), () -> { p.input(x); go(3); });
        boolean chosen = false; for (Inputs.Port x : ports) chosen |= x.id.equals(p.input());
        refresh = this::ifChanged; nav(R.string.next, chosen);
    }
    private void guard() {
        page(R.string.b_t, R.string.b_b);
        for (Inputs.Port x : Inputs.all(this)) {
            if (x.id.equals(p.input())) continue;
            CheckBox c = new CheckBox(this); c.setChecked(p.guarded().contains(x.id));
            c.setOnCheckedChangeListener((q, yes) -> p.guard(x.id, yes)); style(c, line(x), x.id); body.addView(c, wide());
        }
        refresh = this::ifChanged; nav(R.string.next, true);
    }
    private void permission() {
        page(R.string.o_t, R.string.o_b);
        TextView t = text("", 18, Color.WHITE);
        button("open", getString(R.string.o_btn), () -> {
            asked = true;
            for (Intent i : new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())),
                    new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), new Intent(Settings.ACTION_SETTINGS)})
                try { startActivity(i); return; } catch (RuntimeException ignored) { }
        });
        Button next = nav(R.string.next, true);
        TextView help = text(getString(R.string.o_help), 15, 0xFFD5DEE3);
        refresh = () -> { boolean ok = Settings.canDrawOverlays(this), fresh = ok && !next.isEnabled();
            help.setVisibility(asked && !ok ? View.VISIBLE : View.GONE);
            t.setText(ok ? R.string.o_ok : R.string.o_no); t.setTextColor(ok ? 0xFF8FD694 : 0xFFFFB4A2); next.setEnabled(ok); next.setFocusable(ok); if (fresh) next.requestFocus(); };
        refresh.run();
    }
    private void pausing() {
        page(R.string.q_t, R.string.q_b);
        TextView t = text("", 18, Color.WHITE);
        button(WatchService.canSeeLeaving(this) ? "open" : "first", getString(R.string.o_btn), () -> {
            for (String s : new String[]{Settings.ACTION_USAGE_ACCESS_SETTINGS, Settings.ACTION_SETTINGS})
                try { startActivity(new Intent(s)); p.p.edit().putBoolean("pause", true).apply(); return; } catch (RuntimeException ignored) { }
        });
        nav(R.string.next, true);
        refresh = () -> { boolean ok = WatchService.canSeeLeaving(this);
            t.setText(ok ? R.string.o_ok : R.string.o_no); t.setTextColor(ok ? 0xFF8FD694 : 0xFFD5DEE3); };
        refresh.run();
    }
    private void tryIt() {
        page(R.string.t_t, R.string.t_b);
        button("first", getString(R.string.t_btn), this::testSwitch);
        nav(R.string.finish, true);
    }
    private void waking() {
        page(R.string.k_t, R.string.k_b);
        button("first", getString(R.string.k_on), () -> { p.p.edit().putBoolean("wake", true).apply(); go(HOME); });
        button("open", getString(R.string.k_set), () -> { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (RuntimeException ignored) { } });
        button("no", getString(R.string.back), () -> go(HOME));
    }
    private void home() {
        text(getString(R.string.app), 28, Color.WHITE);
        List<String> g = new ArrayList<>(); Set<String> ids = p.guarded();
        for (Inputs.Port x : Inputs.all(this)) if (ids.contains(x.id)) g.add(x.label);
        text(getString(R.string.m_sum, p.playerName(), p.inputName(), g.isEmpty() ? getString(R.string.none) : String.join(", ", g)), 18, 0xFFD5DEE3);
        TextView t = text("", 18, 0xFFF2A541);
        refresh = () -> t.setText(!p.on() ? R.string.st_off : !Settings.canDrawOverlays(this) ? R.string.st_perm : WatchService.status);
        refresh.run();
        CheckBox c = new CheckBox(this); c.setChecked(p.on());
        c.setOnCheckedChangeListener((q, yes) -> { p.p.edit().putBoolean("on", yes).apply(); if (yes) WatchService.startNow(this); else WatchService.stop(this); });
        style(c, getString(R.string.m_on), "first"); body.addView(c, wide());
        CheckBox q = new CheckBox(this); q.setChecked(p.pause() && WatchService.canSeeLeaving(this));
        q.setOnCheckedChangeListener((x, yes) -> { p.p.edit().putBoolean("pause", yes).apply(); if (yes && !WatchService.canSeeLeaving(this)) go(5); });
        style(q, getString(R.string.m_pause), "pause"); body.addView(q, wide());
        CheckBox e = new CheckBox(this); e.setChecked(p.goBack() && WatchService.canSeeLeaving(this));
        e.setOnCheckedChangeListener((x, yes) -> { p.p.edit().putBoolean("goBack", yes).apply(); if (yes && !WatchService.canSeeLeaving(this)) go(5); });
        style(e, getString(R.string.m_back), "back2"); body.addView(e, wide());
        CheckBox w = new CheckBox(this); w.setChecked(p.wake());
        w.setOnCheckedChangeListener((x, yes) -> {
            if (yes) { go(WAKE); return; }
            p.p.edit().putBoolean("wake", false).putBoolean("sleep", false).apply(); TurnOff.giveBack(this); redraw();
        });
        style(w, getString(R.string.m_wake), "wake"); body.addView(w, wide());
        if (p.wake() && TurnOff.possible(this) && WatchService.canSeeLeaving(this)) {
            CheckBox z = new CheckBox(this); z.setChecked(p.sleep() && TurnOff.allowed(this));
            z.setOnCheckedChangeListener((x, yes) -> { p.p.edit().putBoolean("sleep", yes).apply();
                if (!yes) TurnOff.giveBack(this); else if (!TurnOff.allowed(this)) try { startActivity(TurnOff.ask(this)); } catch (RuntimeException ignored) { } });
            style(z, getString(R.string.m_sleep), "sleep"); body.addView(z, wide());
        }
        button("t1", getString(R.string.m_test), this::testSwitch);
        button("t2", getString(R.string.m_msg), () -> ui.postDelayed(() -> Notice.busy(getApplicationContext(),
            g.isEmpty() ? "HDMI" : g.get(0), false), 10_000));
        button("setup", getString(R.string.m_setup), () -> go(0));
        text(getString(R.string.m_privacy), 13, 0xFF9FB3BD);
    }
    /** Leaves this screen first, so the test proves that switching works from the background. */
    private void testSwitch() {
        Context c = getApplicationContext(); String id = p.input();
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        ui.postDelayed(() -> { if (!Inputs.show(c, id)) WatchService.status = R.string.st_fail; }, 5000);
    }

    // --- building blocks ---
    private String signature() { StringBuilder b = new StringBuilder("."); for (Inputs.Port x : Inputs.all(this)) b.append(line(x)); return b.toString(); }
    private void ifChanged() { if (!signature().equals(shown)) redraw(); }
    private String line(Inputs.Port x) { return x.label + "  ·  " + getString(x.stateText()); }
    private void page(int title, int text) { text(getString(title), 28, Color.WHITE); text(getString(text), 17, 0xFFD5DEE3); }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setPadding(0, dp(4), 0, dp(10));
        t.setMaxWidth(dp(760)); body.addView(t); return t;
    }
    private Button nav(int next, boolean ahead) {
        LinearLayout r = new LinearLayout(this); r.setPadding(0, dp(10), 0, 0); Button n = null;
        if (step > 0) { Button b = new Button(this); style(b, getString(R.string.back), "back"); r.addView(b, gap()); b.setOnClickListener(x -> go(step - 1)); }
        if (ahead) {
            n = new Button(this); style(n, getString(next), "nav"); r.addView(n, gap());
            n.setOnClickListener(x -> { if (step < STEPS - 1) { go(step + 1); return; }
                p.p.edit().putBoolean("done", true).putBoolean("on", true).apply(); WatchService.startNow(this); go(HOME); });
        }
        body.addView(r); return n;
    }
    private void choice(String tag, String label, boolean current, Runnable r) { button(body.findViewWithTag("first") == null && current ? "first" : tag, (current ? "✓  " : "") + label, r); }
    private void button(String tag, String label, Runnable r) {
        Button b = new Button(this); style(b, label, tag); b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setOnClickListener(x -> r.run()); body.addView(b, wide());
    }
    private void style(Button b, String label, String tag) {
        b.setText(label); b.setTag(tag); b.setAllCaps(false); b.setTextSize(17); b.setPadding(dp(18), dp(8), dp(18), dp(8)); b.setStateListAnimator(null);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}}, new int[]{0xFF6B7F89, 0xFF10222C, Color.WHITE}));
        if (b instanceof CheckBox) ((CheckBox) b).setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF10222C, 0xFFF2A541}));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(0xFFF2A541)); s.addState(new int[]{}, round(0xFF1B3A4B)); b.setBackground(s);
    }
    private GradientDrawable round(int c) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(8)); return g; }
    private LinearLayout.LayoutParams wide() { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(620), -2); l.bottomMargin = dp(8); return l; }
    private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(12); return l; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
