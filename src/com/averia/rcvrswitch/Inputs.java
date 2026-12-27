package com.averia.rcvrswitch;

import android.content.*;
import android.media.tv.*;
import android.os.PowerManager;
import java.util.*;

/** The TV's HDMI ports, as reported by Android itself, and switching between them. */
final class Inputs {
    static final class Port {
        final String id, label; final int state;
        Port(String id, String label, int state) { this.id = id; this.label = label; this.state = state; }
        boolean on() { return state == TvInputManager.INPUT_STATE_CONNECTED; }
        int stateText() {
            return on() ? R.string.s_on : state == TvInputManager.INPUT_STATE_CONNECTED_STANDBY ? R.string.s_standby : R.string.s_off;
        }
    }
    static List<Port> all(Context c) {
        List<Port> out = new ArrayList<>();
        TvInputManager m = c.getSystemService(TvInputManager.class);
        if (m == null) return out;
        Map<String, String> devices = new HashMap<>();
        List<TvInputInfo> list = m.getTvInputList();
        for (TvInputInfo i : list) if (i.getParentId() != null) devices.put(i.getParentId(), String.valueOf(i.loadLabel(c)));
        for (TvInputInfo i : list) {
            if (!i.isPassthroughInput() || i.getParentId() != null || i.getType() != TvInputInfo.TYPE_HDMI) continue;
            CharSequence custom = i.loadCustomLabel(c);
            String label = String.valueOf(i.loadLabel(c)), device = devices.get(i.getId());
            if (custom != null && custom.length() > 0 && !label.contentEquals(custom)) label += " · " + custom;
            else if (device != null && !device.equals(label)) label += " · " + device;
            int state; try { state = m.getInputState(i.getId()); } catch (IllegalArgumentException e) { continue; }
            out.add(new Port(i.getId(), label, state));
        }
        out.sort((a, b) -> a.label.compareTo(b.label));
        return out;
    }
    static Port find(Context c, String id) { for (Port p : all(c)) if (p.id.equals(id)) return p; return null; }

    /** The HDMI port an input belongs to: some TVs list the device behind a port separately. "" if the TV doesn't know it. */
    static String port(Context c, String id) {
        TvInputManager m = c.getSystemService(TvInputManager.class);
        TvInputInfo i = m == null ? null : m.getTvInputInfo(id);
        return i == null ? "" : i.getParentId() != null ? i.getParentId() : id;
    }

    static boolean show(Context c, String id) {
        long at = System.currentTimeMillis();
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            new Prefs(c).p.edit().putLong("switchedAt", at).apply();
            endScreensaver(c);
            return true;
        } catch (RuntimeException e) { return false; }
    }
    /** A screensaver stays on top of whatever is opened, until the TV is woken. A TV that is off is left alone. */
    @SuppressWarnings("deprecation")
    private static void endScreensaver(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class); if (!pm.isInteractive()) return;
        try { pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "rcvrswitch:show").acquire(1000); }
        catch (RuntimeException ignored) { } // the input is open, only not visible yet
    }
    /** Brings an app back to the screen, or the home screen if it can't be opened. */
    static boolean reopen(Context c, String app) {
        new Prefs(c).p.edit().putLong("switchedAt", 0).apply(); // what appears next isn't the TV's input screen
        Intent i = app.isEmpty() ? null : c.getPackageManager().getLeanbackLaunchIntentForPackage(app);
        if (i == null && !app.isEmpty()) i = c.getPackageManager().getLaunchIntentForPackage(app);
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (Intent x : i == null ? new Intent[]{home} : new Intent[]{i, home})
            try { c.startActivity(x.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; } catch (RuntimeException ignored) { }
        return false;
    }
    private Inputs() {}
}
