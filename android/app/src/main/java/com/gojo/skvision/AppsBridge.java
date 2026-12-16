package com.gojo.skvision;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/**
 * The bridge the page talks to. Everything here stays on the phone: the app list is built
 * locally and only handed to the page running inside this app.
 */
public class AppsBridge {
    private static final String TAG = "SKVision";

    private final MainActivity activity;
    private final WebView web;
    private volatile String cachedJson = null;

    AppsBridge(MainActivity activity, WebView web) {
        this.activity = activity;
        this.web = web;
    }

    /** Building the list means loading every app icon, so it runs once, off the UI thread. */
    void prepareAsync() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                long started = System.currentTimeMillis();
                try {
                    cachedJson = build();
                    Log.i(TAG, "SKV app list ready in " + (System.currentTimeMillis() - started) + "ms");
                } catch (Throwable e) {
                    Log.w(TAG, "SKV app list failed", e);
                    cachedJson = "{\"ready\":true,\"apps\":[],\"device\":\"\"}";
                }
            }
        }, "skv-app-list");
        t.setDaemon(true);
        t.start();
    }

    private String build() throws Exception {
        PackageManager pm = activity.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN, null);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);

        List<JSONObject> apps = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (ResolveInfo info : resolved) {
            if (info.activityInfo == null || info.activityInfo.packageName == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(activity.getPackageName())) continue;
            if (!seen.add(pkg)) continue;
            JSONObject o = new JSONObject();
            o.put("pkg", pkg);
            o.put("label", String.valueOf(info.loadLabel(pm)));
            o.put("icon", iconFor(pm, info));
            apps.add(o);
        }
        Collections.sort(apps, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) {
                return a.optString("label").compareToIgnoreCase(b.optString("label"));
            }
        });

        JSONArray arr = new JSONArray();
        for (JSONObject o : apps) arr.put(o);
        JSONObject root = new JSONObject();
        root.put("ready", true);
        root.put("device", Build.MANUFACTURER + " " + Build.MODEL + " / Android " + Build.VERSION.RELEASE);
        root.put("apps", arr);
        Log.i(TAG, "SKV apps found: " + apps.size());
        return root.toString();
    }

    private String iconFor(PackageManager pm, ResolveInfo info) {
        try {
            Drawable d = info.loadIcon(pm);
            int size = 72;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            bmp.recycle();
            return "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }

    @JavascriptInterface public String list() {
        String json = cachedJson;
        return json == null ? "{\"ready\":false}" : json;
    }

    @JavascriptInterface public String launch(String pkg) {
        boolean ok = activity.openExternal("package:" + pkg);
        Log.i(TAG, "SKV launch " + pkg + " -> " + ok);
        return ok ? "ok" : "fail";
    }

    @JavascriptInterface public String open(String uri) {
        boolean ok = activity.openExternal(uri);
        Log.i(TAG, "SKV open " + uri + " -> " + ok);
        return ok ? "ok" : "fail";
    }

    @JavascriptInterface public void reload() {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { activity.reloadLive(); }
        });
    }

    @JavascriptInterface public void exit() {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { activity.finish(); }
        });
    }

    @JavascriptInterface public String version() {
        return "1.0";
    }
}
