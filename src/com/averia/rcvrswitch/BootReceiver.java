package com.averia.rcvrswitch;

import android.content.*;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { if (new Prefs(c).on()) WatchService.start(c); }
}
