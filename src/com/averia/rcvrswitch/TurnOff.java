package com.averia.rcvrswitch;

import android.app.admin.*;
import android.content.*;
import android.content.pm.PackageManager;

/** Turning the TV off. Android only allows that to a "device admin"; this one may do nothing else. */
public final class TurnOff extends DeviceAdminReceiver {
    private static DevicePolicyManager dpm(Context c) { return c.getSystemService(DevicePolicyManager.class); }
    private static ComponentName me(Context c) { return new ComponentName(c, TurnOff.class); }

    static boolean possible(Context c) { return dpm(c) != null && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN); }
    static boolean allowed(Context c) { return possible(c) && dpm(c).isAdminActive(me(c)); }
    static Intent ask(Context c) {
        return new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, me(c))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, c.getString(R.string.a_why));
    }
    /** An app with this permission can't be uninstalled, so it is given back as soon as it isn't needed. */
    static void giveBack(Context c) { if (allowed(c)) dpm(c).removeActiveAdmin(me(c)); }
    static boolean now(Context c) {
        try { if (!allowed(c)) return false; dpm(c).lockNow(); return true; } catch (RuntimeException e) { return false; }
    }
}
