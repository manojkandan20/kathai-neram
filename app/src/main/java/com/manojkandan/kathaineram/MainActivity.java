package com.manojkandan.kathaineram;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.util.Locale;

/** Shows the bundled story page and lends it the phone's Tamil, English and Hindi voices. */
public class MainActivity extends Activity {
    private FrameLayout root;
    private WebView web;
    private TextToSpeech tts;
    private volatile boolean voiceReady;
    private volatile boolean voiceFailed;
    private Store store;
    /** Space taken by the system bars, as top,right,bottom,left in page pixels. */
    private volatile String insets = "0,0,0,0";

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            // Edge to edge: the scenery runs behind the system bars, and the page keeps its controls clear of them.
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int keyboard = in.getInsets(WindowInsets.Type.ime()).bottom;
                v.setPadding(0, 0, 0, keyboard);
                float d = getResources().getDisplayMetrics().density;
                insets = Math.round(i.top / d) + "," + Math.round(i.right / d) + ","
                        + (keyboard > 0 ? 0 : Math.round(i.bottom / d)) + "," + Math.round(i.left / d);
                if (web != null) web.evaluateJavascript("window.insets&&window.insets(" + insets + ")", null);
                return WindowInsets.CONSUMED;
            });
        }
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        store = new Store(this, json -> runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.storeState&&window.storeState(" + json + ")", null);
        }));
        web.addJavascriptInterface(new Bridge(), "Android");

        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) { voiceFailed = true; return; }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onRangeStart(String id, int start, int end, int frame) {
                    if (!id.matches("\\d+")) return;
                    runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.saying&&window.saying('" + id + "'," + start + ")", null); });
                }
                @Override public void onDone(String id) { spoken(id); }
                @Override public void onError(String id) { spoken(id); }
            });
            voiceReady = true;
        });
        web.loadUrl("file:///android_asset/index.html");
    }

    private void spoken(String id) {
        if (!id.matches("\\d+")) return;
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.spoken('" + id + "')", null); });
    }

    private class Bridge {
        /** Returns false when the phone has no voice for the language; the page then turns by itself. */
        @JavascriptInterface public boolean speak(String text, String id, String lang, float rate) {
            if (!voiceReady || tts.setLanguage(new Locale(lang, "IN")) < TextToSpeech.LANG_AVAILABLE) return false;
            tts.setSpeechRate(rate);
            return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS;
        }
        /** The voice needs a moment after launch; the page waits instead of saying there is none. */
        @JavascriptInterface public String voice() { return voiceReady ? "ready" : voiceFailed ? "none" : "loading"; }
        @JavascriptInterface public void stop() { if (voiceReady) tts.stop(); }
        /** True when TalkBack is on, so the story voice does not start over it. */
        @JavascriptInterface public boolean talkback() {
            AccessibilityManager am = getSystemService(AccessibilityManager.class);
            return am != null && am.isTouchExplorationEnabled();
        }
        @JavascriptInterface public String insets() { return insets; }
        @JavascriptInterface public String store() { return store.state(null); }
        @JavascriptInterface public void buy() { runOnUiThread(() -> store.buy()); }
        @JavascriptInterface public void restore() { runOnUiThread(() -> store.refresh(true)); }
        @JavascriptInterface public void testOwn() { store.testOwn(); }
        @JavascriptInterface public void bars(boolean dark) { runOnUiThread(() -> barColours(dark)); }
        @JavascriptInterface public void video(boolean on) { runOnUiThread(() -> videoMode(on)); }
    }

    /** Keeps the clock and battery icons readable on the app's own light or dark colours. */
    @SuppressWarnings("deprecation")
    private void barColours(boolean dark) {
        int page = dark ? Color.rgb(16, 32, 30) : Color.rgb(238, 245, 226);
        root.setBackgroundColor(page);
        web.setBackgroundColor(page);
        if (Build.VERSION.SDK_INT >= 30) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) c.setSystemBarsAppearance(dark ? 0 : light, light);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT < 35) getWindow().setNavigationBarContrastEnforced(false);
        } else {
            getWindow().setStatusBarColor(page);
            getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    /** Landscape, no system bars, screen kept on: ready for the phone's screen recorder. */
    @SuppressWarnings("deprecation")
    private void videoMode(boolean on) {
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (on) c.hide(WindowInsets.Type.systemBars()); else c.show(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(on ? View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBack()", handled -> { if (!"true".equals(handled)) finish(); });
    }

    @Override protected void onResume() {
        super.onResume();
        if (store != null) store.refresh(false);
    }

    @Override protected void onDestroy() {
        if (store != null) store.close();
        if (tts != null) tts.shutdown();
        WebView w = web; web = null;
        if (w != null) w.destroy();
        super.onDestroy();
    }
}
