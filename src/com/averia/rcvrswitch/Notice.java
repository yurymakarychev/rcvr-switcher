package com.averia.rcvrswitch;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** A small message in the corner of the TV. It never takes focus, so the game and controller are unaffected. */
final class Notice {
    private static final Handler UI = new Handler(Looper.getMainLooper());

    static void busy(Context c, String device, boolean otherRooms) {
        show(c, c.getString(R.string.n_t), c.getString(otherRooms ? R.string.n_g : R.string.n_b, device));
    }
    static void show(Context context, String title, String text) {
        Context c = context.getApplicationContext();
        UI.post(() -> {
            if (!Settings.canDrawOverlays(c)) { Toast.makeText(c, title + ". " + text, Toast.LENGTH_LONG).show(); return; }
            WindowManager wm = c.getSystemService(WindowManager.class);
            float d = c.getResources().getDisplayMetrics().density;
            LinearLayout v = new LinearLayout(c);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setPadding((int) (20 * d), (int) (14 * d), (int) (20 * d), (int) (14 * d));
            GradientDrawable bg = new GradientDrawable(); bg.setColor(0xE61B3A4B); bg.setCornerRadius(12 * d);
            v.setBackground(bg);
            TextView a = new TextView(c); a.setText(title); a.setTextColor(Color.WHITE); a.setTextSize(18);
            a.setTypeface(Typeface.DEFAULT_BOLD); v.addView(a);
            TextView b = new TextView(c); b.setText(text); b.setTextColor(0xFFE0E6EA); b.setTextSize(15); v.addView(b);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams((int) (380 * d), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.END; p.x = (int) (32 * d); p.y = (int) (32 * d);
            try { wm.addView(v, p); } catch (RuntimeException e) { return; }
            UI.postDelayed(() -> { try { wm.removeView(v); } catch (RuntimeException ignored) { } }, 8000);
        });
    }
    private Notice() {}
}
