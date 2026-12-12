package com.b24.shobito;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import androidx.core.content.ContextCompat;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        try {
            if (c.getSharedPreferences("shobito", Context.MODE_PRIVATE).getBoolean("enabled", false)) {
                ContextCompat.startForegroundService(c, new Intent(c, OverlayService.class));
            }
        } catch (Exception e) { }
    }
}
