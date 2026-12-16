package com.gojo.skvision;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * SK Vision as an installed app.
 *
 * The page is the same web app that runs at the live URL. It is loaded from the network so
 * it stays current, and the copy bundled in the APK is used when there is no network.
 *
 * Two things this adds over the browser:
 *  - the camera and mic permission request from the page is answered by the app itself
 *  - a JS bridge (SKVisionAndroid) that lists the apps installed on this phone and launches
 *    them, which a web page is not allowed to do
 */
public class MainActivity extends Activity {
    private static final String TAG = "SKVision";
    private static final String LIVE_URL = "https://sk-vision-five.vercel.app/";
    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String OFFLINE_URL = "https://" + ASSET_HOST + "/index.html";
    private static final int REQ_PAGE = 1001;
    private static final int REQ_START = 1002;

    private WebView web;
    private WebViewAssetLoader assetLoader;
    private PermissionRequest pendingPagePermission;
    private boolean pageLoaded = false;
    private boolean offlineMode = false;
    private String shimJs = "";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (!pageLoaded) {
                Log.w(TAG, "SKV live load did not finish, switching to the bundled copy");
                loadOffline();
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();

        assetLoader = new WebViewAssetLoader.Builder()
                .setDomain(ASSET_HOST)
                .addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        shimJs = readAsset("skvision.js");

        web = new WebView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        configureWebView();

        AppsBridge bridge = new AppsBridge(this, web);
        web.addJavascriptInterface(bridge, "SKVisionAndroid");
        bridge.prepareAsync();

        askForCameraOnce();

        web.loadUrl(LIVE_URL);
        ui.postDelayed(watchdog, 9000);

        handleDeepLink(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDeepLink(intent);
    }

    private void configureWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setUserAgentString(s.getUserAgentString() + " SKVisionApp/1.0");

        web.setBackgroundColor(0xFF000000);

        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (u != null && ASSET_HOST.equals(u.getHost())) {
                    return assetLoader.shouldInterceptRequest(u);
                }
                return null;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return routeUrl(request.getUrl());
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return routeUrl(Uri.parse(url));
            }

            @Override public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                ui.removeCallbacks(watchdog);
                Log.i(TAG, "SKV page finished " + url);
                if (shimJs != null && shimJs.length() > 0) {
                    view.evaluateJavascript(shimJs, null);
                }
            }

            /* A dead host is a network error, but a live host serving a 404 is not: the page would
               render the host's error page instead of the app. Both switch to the bundled copy. */
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                if (request.isForMainFrame() && errorResponse != null && errorResponse.getStatusCode() >= 400) {
                    Log.w(TAG, "SKV main frame HTTP " + errorResponse.getStatusCode());
                    if (!offlineMode) loadOffline();
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    Log.w(TAG, "SKV main frame error " + error.getErrorCode() + " " + error.getDescription());
                    if (!offlineMode) loadOffline();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(final PermissionRequest request) {
                Log.i(TAG, "SKV page asked for " + Arrays.toString(request.getResources()));
                runOnUiThread(new Runnable() {
                    @Override public void run() { answerPagePermission(request); }
                });
            }

            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i(TAG, "SKV console: " + m.message() + " (line " + m.lineNumber() + ")");
                return true;
            }
        });
    }

    /** The page asks for the camera and mic; the app has to hold the Android permission before it can say yes. */
    private void answerPagePermission(PermissionRequest request) {
        List<String> needed = new ArrayList<>();
        for (String res : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res) && !granted(Manifest.permission.CAMERA)) {
                needed.add(Manifest.permission.CAMERA);
            }
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res) && !granted(Manifest.permission.RECORD_AUDIO)) {
                needed.add(Manifest.permission.RECORD_AUDIO);
            }
        }
        if (needed.isEmpty()) {
            Log.i(TAG, "SKV granting page permission " + Arrays.toString(request.getResources()));
            request.grant(request.getResources());
            return;
        }
        pendingPagePermission = request;
        requestPermissions(needed.toArray(new String[0]), REQ_PAGE);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == REQ_PAGE && pendingPagePermission != null) {
            boolean all = true;
            for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) all = false;
            Log.i(TAG, "SKV permission result " + all + " " + Arrays.toString(permissions));
            if (all) pendingPagePermission.grant(pendingPagePermission.getResources());
            else pendingPagePermission.deny();
            pendingPagePermission = null;
            return;
        }
        if (code == REQ_START) return;
        super.onRequestPermissionsResult(code, permissions, results);
    }

    private void askForCameraOnce() {
        List<String> need = new ArrayList<>();
        if (!granted(Manifest.permission.CAMERA)) need.add(Manifest.permission.CAMERA);
        if (!granted(Manifest.permission.RECORD_AUDIO)) need.add(Manifest.permission.RECORD_AUDIO);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_START);
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** http(s) stays inside the app; anything else (intent://, package://, app schemes) is handed to Android. */
    private boolean routeUrl(Uri u) {
        if (u == null) return false;
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        if (scheme.equals("http") || scheme.equals("https")) return false;
        if (scheme.equals("about") || scheme.equals("data") || scheme.equals("blob")
                || scheme.equals("javascript") || scheme.equals("file")) return false;
        Log.i(TAG, "SKV handing off " + u);
        openExternal(u.toString());
        return true;
    }

    /** Parses intent:// package:// and plain app schemes and starts the target app. */
    boolean openExternal(String url) {
        try {
            Intent intent = parseTarget(url);
            if (intent == null) return false;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(getPackageManager()) == null) {
                String fallback = intent.getStringExtra("browser_fallback_url");
                if (fallback != null && fallback.length() > 0) return openExternal(fallback);
                Log.w(TAG, "SKV nothing can handle " + url);
                return false;
            }
            final Intent target = intent;
            ui.post(new Runnable() {
                @Override public void run() {
                    try {
                        startActivity(target);
                        Log.i(TAG, "SKV started " + target);
                    } catch (Exception e) {
                        Log.w(TAG, "SKV start failed", e);
                    }
                }
            });
            return true;
        } catch (Exception e) {
            Log.w(TAG, "SKV could not open " + url, e);
            return false;
        }
    }

    private Intent parseTarget(String url) throws Exception {
        if (url.startsWith("intent:")) {
            Intent i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            return i;
        }
        if (url.startsWith("package:")) {
            String rest = url.substring("package:".length()).trim();
            if (rest.contains("/")) {
                String pkg = rest.substring(0, rest.indexOf('/'));
                String act = rest.substring(rest.indexOf('/') + 1);
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.setClassName(pkg, act.startsWith(".") ? pkg + act : act);
                return i;
            }
            Intent launch = getPackageManager().getLaunchIntentForPackage(rest);
            if (launch != null) return launch;
            return new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + rest));
        }
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url));
    }

    private void loadOffline() {
        if (offlineMode) return;
        offlineMode = true;
        pageLoaded = false;
        ui.removeCallbacks(watchdog);
        Log.i(TAG, "SKV loading bundled copy from the APK");
        web.loadUrl(OFFLINE_URL);
    }

    void reloadLive() {
        offlineMode = false;
        pageLoaded = false;
        web.loadUrl(LIVE_URL);
        ui.postDelayed(watchdog, 9000);
    }

    /** skvision://apps opens the app drawer, skvision://launch?package=x launches an app, skvision://offline forces the bundled copy. */
    private void handleDeepLink(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        Uri u = intent.getData();
        if (!"skvision".equals(u.getScheme())) return;
        String host = u.getHost() == null ? "" : u.getHost();
        Log.i(TAG, "SKV deep link " + u);
        if (host.equals("apps")) {
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    runJs("(function(){try{if(window.SKVisionNative&&window.SKVisionNative.open){"
                            + "window.SKVisionNative.open();return 'ok';}return 'missing';}"
                            + "catch(e){return 'err:'+e.message}})()", "open-apps");
                }
            }, 1200);
        } else if (host.equals("start")) {
            // Same as tapping the app's own start button; used by the CI emulator to reach the camera.
            ui.postDelayed(new Runnable() {
                @Override public void run() {
                    runJs("(function(){try{var b=document.querySelectorAll('button');"
                            + "for(var i=0;i<b.length;i++){if(/start/i.test(b[i].textContent||'')){b[i].click();return 'clicked:'+i;}}"
                            + "return 'nostart';}catch(e){return 'err:'+e.message}})()", "start");
                }
            }, 1200);
        } else if (host.equals("launch")) {
            String pkg = u.getQueryParameter("package");
            if (pkg != null) {
                boolean ok = openExternal("package:" + pkg);
                Log.i(TAG, "SKV deep launch " + pkg + " -> " + ok);
            }
        } else if (host.equals("pick")) {
            // Drives the page's own selection chain at a point on screen, for the CI emulator:
            // elementFromPoint -> closest([data-act]) -> flash (the first thing run() does).
            final String x = u.getQueryParameter("x");
            final String y = u.getQueryParameter("y");
            if (x != null && y != null) {
                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        runJs("(function(){try{var el=document.elementFromPoint(" + x + "," + y + "),"
                                + "b=el?el.closest('[data-act]'):null;if(!b)return 'none';"
                                + "b.classList.add('flash');return 'act:'+b.getAttribute('data-act')+':'+"
                                + "(b.getAttribute('data-pkg')||'');}catch(e){return 'err:'+e.message}})()", "pick");
                    }
                }, 900);
            }
        } else if (host.equals("offline")) {
            loadOffline();
        }
    }

    private void runJs(String script, final String label) {
        web.evaluateJavascript(script, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                Log.i(TAG, "SKV js " + label + " -> " + value);
            }
        });
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            Log.w(TAG, "SKV could not read " + name, e);
            return "";
        }
    }

    private void hideSystemUi() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
        }
        super.onDestroy();
    }
}
