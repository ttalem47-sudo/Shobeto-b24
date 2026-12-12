package com.b24.shobito;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "ShobitoOverlay")
public class ShobitoOverlayPlugin extends Plugin {

    private SharedPreferences prefs() {
        return getContext().getSharedPreferences("shobito", Context.MODE_PRIVATE);
    }

    private boolean granted() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(getContext());
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject o = new JSObject();
        o.put("granted", granted());
        o.put("running", OverlayService.running);
        o.put("enabled", prefs().getBoolean("enabled", false));
        call.resolve(o);
    }

    @PluginMethod
    public void requestPermission(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Exception e) { }
        call.resolve();
    }

    @PluginMethod
    public void start(PluginCall call) {
        if (!granted()) { call.reject("no_permission"); return; }
        prefs().edit().putBoolean("enabled", true).apply();
        try {
            Intent i = new Intent(getContext(), OverlayService.class);
            ContextCompat.startForegroundService(getContext(), i);
            call.resolve();
        } catch (Exception e) {
            call.reject("start_failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void stop(PluginCall call) {
        prefs().edit().putBoolean("enabled", false).apply();
        getContext().stopService(new Intent(getContext(), OverlayService.class));
        call.resolve();
    }

    @PluginMethod
    public void setSession(PluginCall call) {
        prefs().edit()
                .putString("at", call.getString("access_token", ""))
                .putString("rt", call.getString("refresh_token", ""))
                .putLong("exp", call.getData().optLong("expires_at", 0))
                .apply();
        call.resolve();
    }

    @PluginMethod
    public void getSession(PluginCall call) {
        SharedPreferences p = prefs();
        JSObject o = new JSObject();
        o.put("access_token", p.getString("at", ""));
        o.put("refresh_token", p.getString("rt", ""));
        o.put("expires_at", p.getLong("exp", 0));
        call.resolve(o);
    }

    @PluginMethod
    public void clearSession(PluginCall call) {
        prefs().edit().remove("at").remove("rt").remove("exp").remove("shown").apply();
        call.resolve();
    }
}
