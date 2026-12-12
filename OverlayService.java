package com.b24.shobito;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class OverlayService extends Service {
    static volatile boolean running = false;
    static volatile boolean appVis = false;
    static OverlayService inst;

    static final String SBURL = "https://dkxkieavqicaknpqwyzm.supabase.co";
    static final String SBKEY = "sb_publishable_V1ZtfUycWh-lQS73WTy6nA_T27WxuqZ";
    static final String CH = "shobito_overlay";
    static final String ACTION_STOP = "com.b24.shobito.STOP";
    static final long POLL_MS = 45000;

    final Handler main = new Handler(Looper.getMainLooper());
    HandlerThread ht;
    Handler bg;
    SharedPreferences sp;
    WindowManager wm;
    WebView web;
    Touchy root;
    WindowManager.LayoutParams lp;
    TextView bub;
    WindowManager.LayoutParams blp;
    boolean bubOn = false;
    boolean screenOn = true;
    float dp;
    int BW, BH, SW, SH;
    int lastCode = 0;
    BroadcastReceiver screenRx;
    final Random rnd = new Random();

    static void setAppVisible(boolean v) {
        appVis = v;
        final OverlayService s = inst;
        if (s != null) s.main.post(new Runnable() { public void run() { s.applyVis(); } });
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        sp = getSharedPreferences("shobito", MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        dp = getResources().getDisplayMetrics().density;
        BW = (int) (96 * dp);
        BH = (int) (124 * dp);
        ht = new HandlerThread("shobito-poll");
        ht.start();
        bg = new Handler(ht.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            sp.edit().putBoolean("enabled", false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        goForeground();
        if (root == null) {
            if (!createOverlay()) { stopSelf(); return START_NOT_STICKY; }
            running = true;
            bg.removeCallbacksAndMessages(null);
            bg.postDelayed(pollRun, 4000);
            main.postDelayed(idleRun, 25000);
        }
        applyVis();
        return START_STICKY;
    }

    void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel c = new NotificationChannel(CH, "شوبيتو فوق الشاشة", NotificationManager.IMPORTANCE_MIN);
            c.setShowBadge(false);
            nm.createNotificationChannel(c);
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent po = PendingIntent.getActivity(this, 0, open == null ? new Intent() : open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent ps = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new NotificationCompat.Builder(this, CH)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("شوبيتو شغّال")
                .setContentText("بيظهر فوق الشاشة ويجيب ليك إشعارات B24")
                .setContentIntent(po)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .addAction(0, "إيقاف", ps)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(77, n);
        }
    }

    // ---------------- overlay window ----------------
    boolean createOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return false;
        try {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            SW = dm.widthPixels;
            SH = dm.heightPixels;

            web = new WebView(getApplicationContext());
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setAllowFileAccess(true);
            web.setBackgroundColor(Color.TRANSPARENT);
            web.setVerticalScrollBarEnabled(false);
            web.setHorizontalScrollBarEnabled(false);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String u) { js("greet()"); }
            });
            web.loadUrl("file:///android_asset/public/overlay.html");

            root = new Touchy(this);
            root.addView(web, new FrameLayout.LayoutParams(-1, -1));

            lp = new WindowManager.LayoutParams(BW, BH, overlayType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = sp.getInt("px", SW - BW);
            lp.y = sp.getInt("py", (int) (SH * 0.55f));
            clamp();
            wm.addView(root, lp);

            makeBubble();

            screenRx = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    screenOn = Intent.ACTION_SCREEN_ON.equals(i.getAction());
                    applyVis();
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            ContextCompat.registerReceiver(this, screenRx, f, ContextCompat.RECEIVER_NOT_EXPORTED);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    void makeBubble() {
        bub = new TextView(this);
        bub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bub.setTextColor(Color.parseColor("#0B1B33"));
        bub.setTypeface(bub.getTypeface(), android.graphics.Typeface.BOLD);
        bub.setLineSpacing(0, 1.15f);
        bub.setMaxWidth((int) (230 * dp));
        bub.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        int ph = (int) (13 * dp), pv = (int) (9 * dp);
        bub.setPadding(ph, pv, ph, pv);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#F2F7FF"));
        g.setCornerRadius(16 * dp);
        g.setStroke((int) Math.max(1, dp), Color.parseColor("#C7D6EA"));
        bub.setBackground(g);
        bub.setElevation(8 * dp);
        bub.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openApp(); }
        });
        blp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        blp.gravity = Gravity.TOP | Gravity.START;
    }

    void clamp() {
        lp.x = Math.max((int) (-10 * dp), Math.min(SW - BW + (int) (10 * dp), lp.x));
        lp.y = Math.max((int) (24 * dp), Math.min(SH - BH - (int) (24 * dp), lp.y));
    }

    void applyVis() {
        if (root == null) return;
        boolean show = !appVis && screenOn;
        root.setVisibility(appVis ? View.GONE : View.VISIBLE);
        if (appVis) hideBubble();
        if (show) web.onResume(); else web.onPause();
    }

    void js(final String code) {
        main.post(new Runnable() {
            public void run() { if (web != null) web.evaluateJavascript(code, null); }
        });
    }

    void openApp() {
        hideBubble();
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(i);
            }
        } catch (Exception e) { }
    }

    // ---------------- bubble ----------------
    final Runnable hideRun = new Runnable() { public void run() { hideBubble(); } };

    void showBubble(String text) {
        if (bub == null || root == null || appVis) return;
        bub.setText(text);
        main.removeCallbacks(hideRun);
        try {
            if (!bubOn) { wm.addView(bub, blp); bubOn = true; }
        } catch (Exception e) { return; }
        placeBubble();
        main.postDelayed(hideRun, 10000);
    }

    void hideBubble() {
        main.removeCallbacks(hideRun);
        if (bubOn) {
            try { wm.removeView(bub); } catch (Exception e) { }
            bubOn = false;
        }
    }

    void placeBubble() {
        if (!bubOn) return;
        bub.measure(View.MeasureSpec.makeMeasureSpec(SW - (int) (12 * dp), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.AT_MOST));
        int w = bub.getMeasuredWidth(), h = bub.getMeasuredHeight();
        int bx = lp.x + BW / 2 - w / 2;
        bx = Math.max((int) (6 * dp), Math.min(SW - w - (int) (6 * dp), bx));
        int by = lp.y + (int) (16 * dp) - h;
        if (by < (int) (30 * dp)) by = lp.y + BH - (int) (6 * dp);
        blp.x = bx;
        blp.y = by;
        try { wm.updateViewLayout(bub, blp); } catch (Exception e) { }
    }

    // ---------------- idle life ----------------
    final Runnable idleRun = new Runnable() {
        public void run() {
            if (root != null && !appVis && screenOn && !bubOn && rnd.nextInt(10) < 4) js("greet()");
            main.postDelayed(this, 25000 + rnd.nextInt(20000));
        }
    };

    // ---------------- touch ----------------
    class Touchy extends FrameLayout {
        float sx, sy;
        int ox, oy;
        boolean drag;
        final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();

        Touchy(Context c) { super(c); }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; drag = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float mx = e.getRawX() - sx, my = e.getRawY() - sy;
                    if (!drag && Math.hypot(mx, my) > slop) { drag = true; js("setDrag(true)"); }
                    if (drag) {
                        lp.x = (int) (ox + mx);
                        lp.y = (int) (oy + my);
                        clamp();
                        try { wm.updateViewLayout(this, lp); } catch (Exception ex) { }
                        placeBubble();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (drag) { js("setDrag(false)"); snap(); } else { openApp(); }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (drag) { js("setDrag(false)"); snap(); }
                    return true;
            }
            return true;
        }
    }

    void snap() {
        final int from = lp.x;
        final int to = (lp.x + BW / 2 < SW / 2) ? 0 : SW - BW;
        sp.edit().putInt("py", lp.y).putInt("px", to).apply();
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(220);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                if (root == null) return;
                lp.x = (Integer) va.getAnimatedValue();
                try { wm.updateViewLayout(root, lp); } catch (Exception ex) { }
                placeBubble();
            }
        });
        a.start();
    }

    // ---------------- notifications polling ----------------
    final Runnable pollRun = new Runnable() {
        public void run() {
            try { if (!appVis) poll(); } catch (Throwable t) { }
            if (bg != null) bg.postDelayed(this, POLL_MS);
        }
    };

    void poll() throws Exception {
        String at = sp.getString("at", ""), rt = sp.getString("rt", "");
        if (at.isEmpty() || rt.isEmpty()) return;
        long exp = sp.getLong("exp", 0);
        if (exp > 0 && System.currentTimeMillis() / 1000 > exp - 60) {
            if (!refresh()) return;
            at = sp.getString("at", "");
        }
        String q = "/rest/v1/notifications?select=id,title,body,created_at&order=created_at.desc&limit=10";
        String a = get(q, at);
        if (a == null && lastCode == 401 && refresh()) {
            at = sp.getString("at", "");
            a = get(q, at);
        }
        if (a == null) return;
        String b = get("/rest/v1/notification_reads?select=notification_id", at);
        Set<String> read = new HashSet<>();
        if (b != null) {
            JSONArray rb = new JSONArray(b);
            for (int i = 0; i < rb.length(); i++) read.add(String.valueOf(rb.getJSONObject(i).opt("notification_id")));
        }
        Set<String> shown = new HashSet<>(sp.getStringSet("shown", new HashSet<String>()));
        JSONArray arr = new JSONArray(a);
        List<JSONObject> fresh = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String id = String.valueOf(o.opt("id"));
            if (!read.contains(id) && !shown.contains(id)) fresh.add(o);
        }
        if (fresh.isEmpty()) return;
        for (JSONObject o : fresh) shown.add(String.valueOf(o.opt("id")));
        if (shown.size() > 200) {
            Set<String> keep = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) keep.add(String.valueOf(arr.getJSONObject(i).opt("id")));
            shown = keep;
        }
        sp.edit().putStringSet("shown", shown).apply();
        JSONObject f = fresh.get(0);
        String title = f.optString("title", "إشعار جديد");
        if (title.equals("null") || title.isEmpty()) title = "إشعار جديد";
        String body = f.optString("body", "");
        if (body.equals("null")) body = "";
        if (body.length() > 90) body = body.substring(0, 90) + "…";
        String text = "B24 · " + title + (body.isEmpty() ? "" : "\n" + body);
        if (fresh.size() > 1) text += "\n(+" + (fresh.size() - 1) + " إشعارات أخرى)";
        final String fin = text;
        main.post(new Runnable() {
            public void run() {
                if (appVis || root == null) return;
                js("alertNote()");
                showBubble(fin);
            }
        });
    }

    String get(String path, String token) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(SBURL + path).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("apikey", SBKEY);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            lastCode = c.getResponseCode();
            if (lastCode != 200) return null;
            return read(c.getInputStream());
        } catch (Exception e) {
            lastCode = -1;
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    boolean refresh() {
        HttpURLConnection c = null;
        try {
            String rt = sp.getString("rt", "");
            c = (HttpURLConnection) new URL(SBURL + "/auth/v1/token?grant_type=refresh_token").openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setDoOutput(true);
            c.setRequestProperty("apikey", SBKEY);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] body = new JSONObject().put("refresh_token", rt).toString().getBytes("UTF-8");
            OutputStream os = c.getOutputStream();
            os.write(body);
            os.close();
            if (c.getResponseCode() != 200) return false;
            JSONObject o = new JSONObject(read(c.getInputStream()));
            long exp = o.optLong("expires_at", 0);
            if (exp == 0) exp = System.currentTimeMillis() / 1000 + o.optLong("expires_in", 3600);
            sp.edit().putString("at", o.getString("access_token"))
                    .putString("rt", o.getString("refresh_token"))
                    .putLong("exp", exp).apply();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static String read(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) sb.append(l);
        r.close();
        return sb.toString();
    }

    @Override
    public void onDestroy() {
        running = false;
        inst = null;
        main.removeCallbacksAndMessages(null);
        if (bg != null) bg.removeCallbacksAndMessages(null);
        if (ht != null) ht.quitSafely();
        hideBubble();
        try { if (screenRx != null) unregisterReceiver(screenRx); } catch (Exception e) { }
        try { if (root != null) wm.removeView(root); } catch (Exception e) { }
        if (web != null) { web.destroy(); web = null; }
        root = null;
        super.onDestroy();
    }
}
