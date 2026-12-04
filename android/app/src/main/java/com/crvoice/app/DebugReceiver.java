package com.crvoice.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Test hook for USB debugging only (the manifest protects it with android.permission.DUMP, which only the adb shell
 * and the system hold). Sends a command exactly as if it had been spoken:
 *   adb shell am broadcast -n com.crvoice.app/.DebugReceiver -a com.crvoice.app.SAY --es text "giant right bridge"
 */
public final class DebugReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        ControlService cs = ControlService.inst;
        String t = i.getStringExtra("text");
        if (cs == null || t == null) return;
        ControlService.uiLog("adb command: " + t);
        cs.submit(t, SystemClock.uptimeMillis());
    }
}
