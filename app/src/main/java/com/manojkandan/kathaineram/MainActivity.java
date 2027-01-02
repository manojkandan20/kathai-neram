package com.manojkandan.kathaineram;

import android.annotation.SuppressLint;
import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.File;
import java.util.Locale;

/** Shows the bundled story page and lends it the phone's Tamil, English and Hindi voices. */
public class MainActivity extends Activity {
    private FrameLayout root;
    private WebView web;
    private TextToSpeech tts;
    private volatile boolean voiceReady;
    private volatile boolean voiceFailed;
    private Store store;
    private MediaRecorder recorder;
    private MediaPlayer player;
    private String recKey;
    private long recStart;
    private ValueCallback<Uri[]> picking;
    private WebView printing;
    private int dailyHour = -1;
    private String dailyTitle = "", dailyText = "";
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
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        // The phone's own large-text setting is followed up to 1.3; the app's text size setting goes further.
        web.getSettings().setTextZoom(Math.round(100 * Math.max(1f, Math.min(1.3f, getResources().getConfiguration().fontScale))));
        // A parent picks one photo with the phone's own picker; the app gets that photo only.
        web.setWebChromeClient(new WebChromeClient() {
            // Only the app's own page runs here, and only the camera picture is ever allowed, never sound.
            @Override public void onPermissionRequest(PermissionRequest r) {
                String[] w = r.getResources();
                if (w.length == 1 && PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(w[0])
                        && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) r.grant(w);
                else r.deny();
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (picking != null) picking.onReceiveValue(null);
                picking = cb;
                try {
                    startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE).setType(java.util.Arrays.toString(params.getAcceptTypes()).contains("image") ? "image/*" : "*/*"), 9);
                } catch (android.content.ActivityNotFoundException e) {
                    picking = null;
                    return false;
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        store = new Store(this, json -> runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.storeState&&window.storeState(" + json + ")", null);
        }));
        web.addJavascriptInterface(new Bridge(), "Android");

        startVoice(hasGoogleVoice() ? GOOGLE_TTS : null);
        web.loadUrl("file:///android_asset/index.html");
    }

    private com.google.mlkit.nl.translate.Translator translator;
    private String trFrom, trTo;
    private boolean mlReady;

    private void translated(String id, boolean ok, String text) {
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.translated&&window.translated('" + id + "'," + ok + "," + org.json.JSONObject.quote(text) + ")", null);
        });
    }

    private static final String GOOGLE_TTS = "com.google.android.tts";

    private boolean hasGoogleVoice() {
        try { return getPackageManager().getApplicationInfo(GOOGLE_TTS, 0).enabled; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    /** Google's Tamil voice is usually the clearest on a phone. If it cannot speak Tamil, the phone's own choice is used. */
    private void startVoice(String engine) {
        TextToSpeech[] made = new TextToSpeech[1];
        made[0] = new TextToSpeech(this, status -> runOnUiThread(() -> {
            TextToSpeech t = made[0];
            if (t == null || isDestroyed()) return;
            boolean ok = status == TextToSpeech.SUCCESS;
            if (engine != null && (!ok || t.isLanguageAvailable(new Locale("ta", "IN")) < TextToSpeech.LANG_AVAILABLE)) {
                t.shutdown();
                startVoice(null);
                return;
            }
            if (!ok) { voiceFailed = true; return; }
            t.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onRangeStart(String id, int start, int end, int frame) {
                    if (!id.matches("\\d+(#\\d+)?!?")) return;
                    String k = id.replace("!", "");
                    runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.saying&&window.saying('" + k + "'," + start + ")", null); });
                }
                @Override public void onDone(String id) { spoken(id); }
                @Override public void onError(String id) { spoken(id); }
            });
            voiceReady = true;
        }), engine);
        tts = made[0];
    }

    /** Voices that are on the phone and work without the internet, clearest first. Online voices would send the child's name out, so they are never used. */
    private java.util.List<android.speech.tts.Voice> voicesFor(String lang) {
        java.util.List<android.speech.tts.Voice> l = new java.util.ArrayList<>();
        java.util.Set<android.speech.tts.Voice> all;
        try { all = tts.getVoices(); } catch (RuntimeException e) { all = null; }
        if (all == null) return l;
        for (android.speech.tts.Voice v : all) {
            if (v == null || v.getLocale() == null || v.isNetworkConnectionRequired()) continue;
            if (!new Locale(v.getLocale().getLanguage()).getLanguage().equals(new Locale(lang).getLanguage())) continue;
            if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
            l.add(v);
        }
        boolean india = false;
        for (android.speech.tts.Voice v : l) india |= "IN".equals(v.getLocale().getCountry());
        if (india) l.removeIf(v -> !"IN".equals(v.getLocale().getCountry()));
        l.sort((a, b) -> a.getQuality() != b.getQuality() ? b.getQuality() - a.getQuality() : a.getName().compareTo(b.getName()));
        return l;
    }

    private String chosenVoice(String lang) { return getSharedPreferences("voice", MODE_PRIVATE).getString(lang, ""); }

    private final java.util.Map<String, android.speech.tts.Voice> voiceCache = new java.util.concurrent.ConcurrentHashMap<>();

    private boolean setLang(String lang) {
        android.speech.tts.Voice v = voiceCache.get(lang);
        if (v == null) {
            java.util.List<android.speech.tts.Voice> l = voicesFor(lang);
            String want = chosenVoice(lang);
            for (android.speech.tts.Voice x : l) if (x.getName().equals(want)) v = x;
            /* with no choice made, the engine's own pick is kept when it is a good offline one */
            if (v == null && tts.setLanguage(new Locale(lang, "IN")) >= TextToSpeech.LANG_AVAILABLE) {
                android.speech.tts.Voice d = tts.getVoice();
                if (d != null) for (android.speech.tts.Voice x : l) if (x.getName().equals(d.getName()) && x.getQuality() >= l.get(0).getQuality()) v = x;
            }
            if (v == null && !l.isEmpty()) v = l.get(0);
            if (v != null) voiceCache.put(lang, v);
        }
        if (v != null && tts.setVoice(v) == TextToSpeech.SUCCESS) return true;
        if (tts.setLanguage(new Locale(lang, "IN")) < TextToSpeech.LANG_AVAILABLE) return false;
        android.speech.tts.Voice d = tts.getVoice();
        return d == null || !d.isNetworkConnectionRequired();
    }

    private void spoken(String raw) {
        String id = raw.endsWith("!") ? raw.substring(0, raw.indexOf('#')) : raw;
        if (!id.matches("\\d+")) return;
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.spoken('" + id + "')", null); });
    }

    private class Bridge {
        /** Returns false when the phone has no voice for the language; the page then turns by itself. */
        @JavascriptInterface public boolean speak(String text, String id, String lang, float rate) {
            if (!voiceReady || !setLang(lang)) return false;
            tts.setSpeechRate(rate);
            return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS;
        }
        /** Reads sentence by sentence with a short rest after each. parts is [[text, rest in ms], ...]. */
        @JavascriptInterface public boolean sayParts(String parts, String id, String lang, float rate) {
            if (!voiceReady || !id.matches("\\d+") || !setLang(lang)) return false;
            try {
                org.json.JSONArray a = new org.json.JSONArray(parts);
                tts.setSpeechRate(rate);
                for (int i = 0; i < a.length(); i++) {
                    boolean last = i == a.length() - 1;
                    if (a.getJSONArray(i).length() > 2) tts.setPitch((float) Math.max(.8, Math.min(1.3, a.getJSONArray(i).getDouble(2))));
                    int r = tts.speak(a.getJSONArray(i).getString(0), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id + "#" + i + (last ? "!" : ""));
                    if (r != TextToSpeech.SUCCESS) { tts.stop(); return false; }
                    int rest = a.getJSONArray(i).getInt(1);
                    if (!last && rest > 0) tts.playSilentUtterance(rest, TextToSpeech.QUEUE_ADD, "rest");
                }
                return a.length() > 0;
            } catch (org.json.JSONException e) { return false; }
        }
        /** The offline voices for a language, and the one in use. */
        @JavascriptInterface public String voices(String lang) {
            try {
                org.json.JSONArray n = new org.json.JSONArray();
                String now = "";
                if (voiceReady) {
                    for (android.speech.tts.Voice v : voicesFor(lang)) n.put(v.getName());
                    if (setLang(lang) && voiceCache.get(lang) != null) now = voiceCache.get(lang).getName();
                }
                return new org.json.JSONObject().put("names", n).put("now", now).toString();
            } catch (org.json.JSONException e) { return "{\"names\":[],\"now\":\"\"}"; }
        }
        @JavascriptInterface public void useVoice(String lang, String name) {
            getSharedPreferences("voice", MODE_PRIVATE).edit().putString(lang, name).apply();
            voiceCache.remove(lang);
        }
        /** Translates one line on the phone. The language files are downloaded once; the words themselves are never sent. A grown-up starts this. */
        @JavascriptInterface public void translate(String id, String from, String to, String text) {
            if (!id.matches("\\d+")) return;
            runOnUiThread(() -> {
                try {
                    if (isDestroyed()) return;
                    String a = com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(from), b = com.google.mlkit.nl.translate.TranslateLanguage.fromLanguageTag(to);
                    if (a == null || b == null) { translated(id, false, "language"); return; }
                    if (!a.equals(trFrom) || !b.equals(trTo)) {
                        if (translator != null) translator.close();
                        if (!mlReady) { com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(getApplicationContext()); mlReady = true; }
                        translator = com.google.mlkit.nl.translate.Translation.getClient(new com.google.mlkit.nl.translate.TranslatorOptions.Builder().setSourceLanguage(a).setTargetLanguage(b).build());
                        trFrom = a; trTo = b;
                    }
                    com.google.mlkit.nl.translate.Translator t = translator;
                    t.downloadModelIfNeeded().addOnFailureListener(e -> translated(id, false, String.valueOf(e.getMessage())))
                            .addOnSuccessListener(v -> t.translate(text).addOnSuccessListener(r -> translated(id, true, r))
                                    .addOnFailureListener(e -> translated(id, false, String.valueOf(e.getMessage()))));
                } catch (RuntimeException e) { translated(id, false, String.valueOf(e.getMessage())); }
            });
        }
        /** The phone's own text-to-speech settings, where a better voice can be added. The page asks a grown-up first. */
        @JavascriptInterface public void voiceSettings() {
            voiceCache.clear();
            runOnUiThread(() -> {
                try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
                catch (android.content.ActivityNotFoundException e) { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
            });
        }
        /** The voice needs a moment after launch; the page waits instead of saying there is none. */
        @JavascriptInterface public String voice() { return voiceReady ? "ready" : voiceFailed ? "none" : "loading"; }
        /** A daily reminder at this hour, or none when the hour is below zero. */
        @JavascriptInterface public void daily(int hour, String title, String text) { runOnUiThread(() -> askDaily(hour, title, text)); }
        /** Opens Android's share screen for one file. The page asks a grown-up first. */
        @JavascriptInterface public void share(String name, String b64, String mime, String title) {
            File f = Shared.file(MainActivity.this, name);
            if (f == null) return;
            try {
                java.nio.file.Files.write(f.toPath(), android.util.Base64.decode(b64, android.util.Base64.DEFAULT));
            } catch (java.io.IOException | IllegalArgumentException e) { return; }
            Uri u = Shared.uri(MainActivity.this, name);
            Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, title)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newRawUri("", u));
            runOnUiThread(() -> startActivity(Intent.createChooser(i, title)));
        }
        @JavascriptInterface public String voiceRead(String key) {
            File f = voiceFile(key);
            try {
                return f == null || !f.exists() ? "" : android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()), android.util.Base64.NO_WRAP);
            } catch (java.io.IOException e) { return ""; }
        }
        /** Saves a recording that came in a shared file. Only MP4 audio is accepted. */
        @JavascriptInterface public boolean voiceWrite(String key, String b64) {
            File f = voiceFile(key);
            if (f == null) return false;
            try {
                byte[] b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                if (b.length < 12 || b.length > 7000000 || b[4] != 'f' || b[5] != 't' || b[6] != 'y' || b[7] != 'p') return false;
                java.nio.file.Files.write(f.toPath(), b);
                return true;
            } catch (java.io.IOException | IllegalArgumentException e) { return false; }
        }
        /** A character's own voice: 1 is the phone's normal pitch. */
        @JavascriptInterface public void pitch(float p) { if (voiceReady) tts.setPitch(Math.max(.5f, Math.min(2f, p))); }
        /** Opens Android's print screen, where the book can also be saved as a PDF. */
        @JavascriptInterface public void print(String html, String title) { runOnUiThread(() -> printBook(html, title)); }
        @JavascriptInterface public void stop() {
            if (voiceReady) tts.stop();
            runOnUiThread(MainActivity.this::endPlay);
        }
        /** True when TalkBack is on, so the story voice does not start over it. */
        @JavascriptInterface public boolean talkback() {
            AccessibilityManager am = getSystemService(AccessibilityManager.class);
            return am != null && am.isTouchExplorationEnabled();
        }
        @JavascriptInterface public String insets() { return insets; }
        @JavascriptInterface public String store() { return store.state(null); }
        @JavascriptInterface public void buy() { runOnUiThread(() -> store.buy()); }
        @JavascriptInterface public void restore() { runOnUiThread(() -> store.refresh(true)); }
        @JavascriptInterface public String directInfo() { return Direct.info(MainActivity.this); }
        @JavascriptInterface public boolean directUnlock(String text) { return Direct.unlock(MainActivity.this, text); }
        @JavascriptInterface public void directChat(String text) { if (Direct.ON) runOnUiThread(() -> Direct.chat(MainActivity.this, text)); }
        @JavascriptInterface public void directOpen(String app) { if (Direct.ON) runOnUiThread(() -> Direct.open(MainActivity.this, app)); }
        @JavascriptInterface public void copy(String text) {
            runOnUiThread(() -> getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Kathai Neram", text)));
        }
        @JavascriptInterface public void bars(boolean dark) { runOnUiThread(() -> barColours(dark)); }
        @JavascriptInterface public void video(boolean on) { runOnUiThread(() -> videoMode(on)); }
        /** Bedtime: 2 dims the screen and keeps it on, 1 stays dim but lets the phone sleep, 0 is normal. */
        @JavascriptInterface public void night(int mode) { runOnUiThread(() -> nightMode(mode)); }

        /* Voices recorded by the family. They stay in the app's private folder and are never sent anywhere. */
        @JavascriptInterface public boolean micOk() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
        @JavascriptInterface public void askCam() {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camDone(true);
                else requestPermissions(new String[]{Manifest.permission.CAMERA}, 10);
            });
        }
        @JavascriptInterface public void askMic() { runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7)); }
        @JavascriptInterface public void rec(String key, int ms) { runOnUiThread(() -> startRec(key, ms)); }
        @JavascriptInterface public void recStop() { runOnUiThread(() -> endRec(true)); }
        @JavascriptInterface public boolean recPlay(String key, String id) {
            File f = voiceFile(key);
            if (f == null || !f.exists()) return false;
            runOnUiThread(() -> playRec(f, id));
            return true;
        }
        @JavascriptInterface public String recKeys() {
            StringBuilder b = new StringBuilder();
            String[] all = voiceDir().list();
            if (all != null) for (String n : all) if (n.endsWith(".m4a")) b.append(b.length() > 0 ? "," : "").append(n, 0, n.length() - 4);
            return b.toString();
        }
        @JavascriptInterface public void recDelete(String prefix) {
            File[] all = voiceDir().listFiles();
            if (all != null && prefix.matches("[a-z]+-")) for (File f : all) if (f.getName().startsWith(prefix)) f.delete();
        }
    }

    private File voiceDir() {
        File d = new File(getFilesDir(), "voice");
        d.mkdirs();
        return d;
    }

    /** "say" is the child's own try: it is kept only until the app closes. */
    private File voiceFile(String key) {
        if (key == null || !key.matches("[a-z0-9-]{1,40}")) return null;
        return "say".equals(key) ? new File(getCacheDir(), "say.m4a") : new File(voiceDir(), key + ".m4a");
    }

    private void recState(String state, String key) {
        if (web != null) web.evaluateJavascript("window.recState&&window.recState('" + state + "','" + key + "')", null);
    }

    @SuppressWarnings("deprecation")
    private void startRec(String key, int ms) {
        if (recorder != null || voiceFile(key) == null) return;
        if (voiceReady) tts.stop();
        endPlay();
        MediaRecorder m = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
        try {
            m.setAudioSource(MediaRecorder.AudioSource.MIC);
            m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            m.setAudioChannels(1);
            m.setAudioSamplingRate(44100);
            m.setAudioEncodingBitRate(64000);
            m.setMaxDuration(ms);
            m.setOutputFile(new File(getCacheDir(), "rec.tmp").getPath());
            m.setOnInfoListener((x, what, extra) -> { if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) runOnUiThread(() -> endRec(true)); });
            m.prepare();
            m.start();
            recorder = m;
            recKey = key;
            recStart = System.currentTimeMillis();
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            recState("on", key);
        } catch (Exception e) {
            m.release();
            recState("bad", key);
        }
    }

    /** The new take replaces the old one only after it was written properly. */
    private void endRec(boolean keep) {
        if (recorder == null) return;
        MediaRecorder m = recorder;
        recorder = null;
        boolean ok = keep && System.currentTimeMillis() - recStart > 400;
        try { m.stop(); } catch (RuntimeException e) { ok = false; }
        m.release();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        File tmp = new File(getCacheDir(), "rec.tmp");
        if (ok) ok = tmp.renameTo(voiceFile(recKey)); else tmp.delete();
        recState(ok ? "saved" : "bad", recKey);
    }

    private void playRec(File f, String id) {
        endPlay();
        if (voiceReady) tts.stop();
        MediaPlayer m = new MediaPlayer();
        try {
            m.setDataSource(f.getPath());
            m.setOnCompletionListener(x -> { if (player == x) { endPlay(); spoken(id); } });
            m.setOnErrorListener((x, a, b) -> { if (player == x) { endPlay(); spoken(id); } return true; });
            m.prepare();
            player = m;
            m.start();
        } catch (Exception e) {
            player = null;
            m.release();
            spoken(id);
        }
    }

    private void endPlay() {
        MediaPlayer m = player;
        player = null;
        if (m != null) m.release();
    }

    private void askDaily(int hour, String title, String text) {
        if (hour < 0) { Daily.set(this, -1, "", ""); return; }
        dailyHour = hour;
        dailyTitle = title;
        dailyText = text;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
        else dailyDone(true);
    }

    private void dailyDone(boolean ok) {
        if (ok) Daily.set(this, dailyHour, dailyTitle, dailyText);
        if (web != null) web.evaluateJavascript("window.dailyResult&&window.dailyResult(" + ok + "," + dailyHour + ")", null);
    }

    private void camDone(boolean ok) {
        if (web != null) web.evaluateJavascript("window.camResult&&window.camResult(" + ok + ")", null);
    }

    private void printBook(String html, String title) {
        if (printing != null) printing.destroy();
        printing = new WebView(this);
        printing.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public void onPageFinished(WebView v, String url) {
                if (v != printing || isFinishing()) return;
                v.setWebViewClient(new WebViewClient());
                PrintManager pm = getSystemService(PrintManager.class);
                if (pm != null) pm.print(title, v.createPrintDocumentAdapter(title),
                        new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape()).build());
            }
        });
        printing.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != 9 || picking == null) return;
        Uri[] got = null;
        if (result == RESULT_OK && data != null) {
            android.content.ClipData c = data.getClipData();
            if (c != null && c.getItemCount() > 0) {
                got = new Uri[c.getItemCount()];
                for (int i = 0; i < got.length; i++) got[i] = c.getItemAt(i).getUri();
            } else if (data.getData() != null) got = new Uri[]{data.getData()};
        }
        picking.onReceiveValue(got);
        picking = null;
    }

    private void nightMode(int mode) {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = mode > 0 ? .12f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(p);
        if (mode == 2) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] got) {
        super.onRequestPermissionsResult(code, names, got);
        boolean ok = got.length > 0 && got[0] == PackageManager.PERMISSION_GRANTED;
        if (code == 10) camDone(ok);
        if (code == 8) dailyDone(ok);
        if (code == 7 && web != null) web.evaluateJavascript("window.micResult&&window.micResult(" + ok + ")", null);
    }

    @Override protected void onPause() {
        endRec(true);
        super.onPause();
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
        if (translator != null) { translator.close(); translator = null; }
        if (store != null) store.close();
        if (tts != null) tts.shutdown();
        if (printing != null) printing.destroy();
        endPlay();
        new File(getCacheDir(), "say.m4a").delete();
        WebView w = web; web = null;
        if (w != null) w.destroy();
        super.onDestroy();
    }
}
