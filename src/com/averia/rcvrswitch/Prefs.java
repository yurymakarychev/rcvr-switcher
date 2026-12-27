package com.averia.rcvrswitch;

import android.content.*;
import java.util.*;

/** Saved choices. */
final class Prefs {
    final SharedPreferences p;
    Prefs(Context c) {
        p = c.getApplicationContext().getSharedPreferences("s", Context.MODE_PRIVATE);
    }
    boolean ready() { return p.getBoolean("done", false); }
    boolean on() { return ready() && p.getBoolean("on", true); }
    /** Pause the music when someone leaves the receiver's screen. */
    boolean pause() { return p.getBoolean("pause", true); }
    /** Go back to the previous app when the music ends. */
    boolean goBack() { return p.getBoolean("goBack", true); }
    /** Turn the TV on when music starts. Keeps the TV out of deep sleep while it is off, so only if someone chose it. */
    boolean wake() { return p.getBoolean("wake", false); }
    /** Turn it off again when that music ends. */
    boolean sleep() { return wake() && p.getBoolean("sleep", false); }
    String playerId() { return p.getString("playerId", ""); }
    String playerName() { return p.getString("playerName", ""); }
    String host() { return p.getString("host", ""); }
    int port() { return p.getInt("port", 11000); }
    String input() { return p.getString("input", ""); }
    String inputName() { return p.getString("inputName", ""); }
    Set<String> guarded() { return new HashSet<>(p.getStringSet("guarded", Collections.emptySet())); }
    void player(Players.Player x) {
        p.edit().putString("playerId", x.id).putString("playerName", x.name + (x.model.isEmpty() ? "" : " (" + x.model + ")"))
            .putString("host", x.host).putInt("port", x.port).apply();
    }
    void input(Inputs.Port x) {
        Set<String> g = guarded(); g.remove(x.id);
        p.edit().putString("input", x.id).putString("inputName", x.label).putStringSet("guarded", g).apply();
    }
    void guard(String id, boolean yes) {
        Set<String> g = guarded(); if (yes) g.add(id); else g.remove(id); p.edit().putStringSet("guarded", g).apply();
    }
}
