package com.thennarasu.pdfreadaloud;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * PDF Read Aloud for Android.
 * The reader UI is the same web app as the desktop builds (assets = ../../web), served from
 * https://appassets.androidplatform.net so its ES modules load. Android's WebView has no
 * speechSynthesis of its own, so speech goes through Android's TextToSpeech via the
 * "AndroidTTS" bridge; the page wraps it in a speechSynthesis-compatible shim.
 */
public class MainActivity extends ComponentActivity {
    private static final String START_URL = "https://appassets.androidplatform.net/assets/index.html";

    private WebView web;
    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private final List<Voice> voiceCache = new ArrayList<>();
    private ValueCallback<Uri[]> fileCallback;
    private final AtomicReference<String> pendingFile = new AtomicReference<>(null);
    private ActivityResultLauncher<String[]> picker;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        picker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(uri != null ? new Uri[]{uri} : null);
                fileCallback = null;
            }
        });

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    picker.launch(new String[]{"application/pdf"});
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
            }
        });

        web.addJavascriptInterface(new TtsBridge(), "AndroidTTS");
        web.addJavascriptInterface(new AppBridge(), "AndroidApp");

        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            refreshVoices();
            runJs("window.__ttsVoices && window.__ttsVoices()");
        });
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { event(id, "end", 0); }
            @Override @SuppressWarnings("deprecation") public void onError(String id) { event(id, "error", 0); }
            @Override public void onError(String id, int errorCode) { event(id, "error", 0); }
            @Override public void onRangeStart(String id, int start, int end, int frame) { event(id, "word", start); }
        });

        handleIntent(getIntent());
        web.loadUrl(START_URL);
    }

    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    public void onDestroy() {
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private void runJs(String js) {
        if (web == null) return;
        web.post(() -> { if (web != null) web.evaluateJavascript(js, null); });
    }

    private void event(String id, String type, int index) {
        String safe = id == null ? "" : id.replaceAll("[^0-9A-Za-z_-]", "");
        runJs("window.__ttsEvent && window.__ttsEvent('" + safe + "','" + type + "'," + index + ")");
    }

    private synchronized void refreshVoices() {
        voiceCache.clear();
        if (!ttsReady) return;
        try {
            Set<Voice> all = tts.getVoices();
            if (all == null) return;
            for (Voice v : all) {
                Set<String> f = v.getFeatures();
                if (f != null && f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                voiceCache.add(v);
            }
            voiceCache.sort((a, b) -> {
                int c = a.getLocale().toLanguageTag().compareTo(b.getLocale().toLanguageTag());
                return c != 0 ? c : a.getName().compareTo(b.getName());
            });
        } catch (Exception ignored) { }
    }

    /* ---------- opening PDFs shared to the app ---------- */

    @SuppressWarnings("deprecation")
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) uri = intent.getData();
        else if (Intent.ACTION_SEND.equals(intent.getAction())) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) return;
        final Uri u = uri;
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in == null) return;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                JSONObject o = new JSONObject();
                o.put("name", displayName(u));
                o.put("b64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP));
                pendingFile.set(o.toString());
                runJs("window.__pendingFile && window.__pendingFile()");
            } catch (Exception ignored) { }
        }).start();
    }

    private String displayName(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Exception ignored) { }
        String last = u.getLastPathSegment();
        return last != null ? last : "document.pdf";
    }

    /* ---------- JavaScript bridges ---------- */

    class AppBridge {
        @JavascriptInterface
        public String takeFile() {
            String s = pendingFile.getAndSet(null);
            return s == null ? "" : s;
        }
    }

    class TtsBridge {
        @JavascriptInterface
        public String voices() {
            JSONArray arr = new JSONArray();
            synchronized (MainActivity.this) {
                if (voiceCache.isEmpty()) refreshVoices();
                Voice def = null;
                try { def = tts.getDefaultVoice(); } catch (Exception ignored) { }
                for (Voice v : voiceCache) {
                    try {
                        JSONObject o = new JSONObject();
                        Locale l = v.getLocale();
                        o.put("name", l.getDisplayName(Locale.ENGLISH) + " · " + v.getName());
                        o.put("voiceURI", v.getName());
                        o.put("lang", l.toLanguageTag());
                        o.put("localService", !v.isNetworkConnectionRequired());
                        o.put("default", def != null && def.getName().equals(v.getName()));
                        arr.put(o);
                    } catch (Exception ignored) { }
                }
            }
            return arr.toString();
        }

        @JavascriptInterface
        public void speak(String id, String text, String voiceName, String lang, double rate, double pitch, double volume) {
            if (!ttsReady) { event(id, "error", 0); return; }
            boolean set = false;
            if (voiceName != null && !voiceName.isEmpty()) {
                synchronized (MainActivity.this) {
                    for (Voice v : voiceCache) if (v.getName().equals(voiceName)) { tts.setVoice(v); set = true; break; }
                }
            }
            if (!set && lang != null && !lang.isEmpty()) tts.setLanguage(Locale.forLanguageTag(lang));
            tts.setSpeechRate((float) rate);
            tts.setPitch((float) pitch);
            Bundle p = new Bundle();
            p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, (float) Math.max(0, Math.min(1, volume)));
            if (tts.speak(text, TextToSpeech.QUEUE_ADD, p, id) == TextToSpeech.ERROR) event(id, "error", 0);
        }

        @JavascriptInterface
        public void stop() {
            if (tts != null) tts.stop();
        }
    }
}
