package com.gojo.skvision;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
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
        return "2.0";
    }

    /* ---------- voice: the phone's own recogniser, nothing recorded or uploaded by us ---------- */

    private SpeechRecognizer recognizer;

    @JavascriptInterface public String voiceStart() {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) return "unavailable";
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return "permission";
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { listen(); }
        });
        return "ok";
    }

    @JavascriptInterface public void voiceStop() {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                if (recognizer != null) {
                    try { recognizer.stopListening(); } catch (Throwable ignored) { }
                    try { recognizer.cancel(); } catch (Throwable ignored) { }
                }
            }
        });
    }

    private void listen() {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { Log.i(TAG, "SKV voice ready"); }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rms) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onError(int error) {
                    Log.i(TAG, "SKV voice error " + error);
                    js("window.SKVisionVoice&&window.SKVisionVoice.onError(" + error + ")");
                }
                @Override public void onResults(Bundle results) {
                    String text = first(results);
                    Log.i(TAG, "SKV voice result " + text);
                    js("window.SKVisionVoice&&window.SKVisionVoice.onText(" + org.json.JSONObject.quote(text) + ")");
                }
                @Override public void onPartialResults(Bundle partial) {
                    String text = first(partial);
                    if (text != null && text.length() > 0) {
                        js("window.SKVisionVoice&&window.SKVisionVoice.onPartial(" + org.json.JSONObject.quote(text) + ")");
                    }
                }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
        }
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
            recognizer.startListening(intent);
            Log.i(TAG, "SKV voice start");
        } catch (Throwable t) {
            Log.w(TAG, "SKV voice start failed", t);
            js("window.SKVisionVoice&&window.SKVisionVoice.onError(-1)");
        }
    }

    private String first(Bundle b) {
        if (b == null) return "";
        java.util.ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return (list == null || list.isEmpty()) ? "" : list.get(0);
    }

    private void js(final String code) {
        web.post(new Runnable() {
            @Override public void run() { web.evaluateJavascript(code, null); }
        });
    }

    /* ---------- sound: our own sheet, the system volume overlay ---------- */

    @JavascriptInterface public void sound() {
        try {
            AudioManager am = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
            }
            Log.i(TAG, "SKV sound");
        } catch (Throwable t) {
            Log.w(TAG, "SKV sound failed", t);
        }
    }

    /* ---------- media keys: no permission, routed by the system to the active session ---------- */

    @JavascriptInterface public void media(String what) {
        int key = android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        if ("next".equals(what)) key = android.view.KeyEvent.KEYCODE_MEDIA_NEXT;
        else if ("prev".equals(what)) key = android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS;
        else if ("play".equals(what)) key = android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        try {
            AudioManager am = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key));
            Log.i(TAG, "SKV media " + what + " key=" + key);
        } catch (Throwable t) {
            Log.w(TAG, "SKV media failed", t);
        }
    }
}
