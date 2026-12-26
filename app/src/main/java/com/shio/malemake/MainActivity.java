package com.shio.malemake;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net/";
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Set<Long> visibleFiles = ConcurrentHashMap.newKeySet();
    private volatile Clip current;
    private WebView browser;
    private Future<?> pending;
    private int attempt;
    private boolean loaded;

    // Only app-owned HTML and script can execute. CSP blocks frames, foreign scripts and forms.
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        browser = new WebView(this);
        browser.setBackgroundColor(0xff101115);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(browser);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        WebSettings settings = browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(false);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String url = r.getUrl().toString();
                if (url.startsWith(ORIGIN)) {
                    String path = url.substring(ORIGIN.length());
                    try {
                        if (path.equals("girl.png")) return new WebResourceResponse("image/png",null,
                                getResources().openRawResource(R.raw.profile));
                        String type = switch (path) {
                            case "alpine.jpg" -> "image/jpeg";
                            case "index.html" -> "text/html";
                            case "app.js" -> "application/javascript";
                            case "style.css" -> "text/css";
                            default -> null;
                        };
                        if (type != null) return new WebResourceResponse(type,"UTF-8",getAssets().open(path));
                    } catch (IOException ignored) { }
                } else if (!r.isForMainFrame() && Clip.web(url)) {
                    // The page's CSP allows only images and video from other hosts.
                    return null;
                }
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
            @Override public void onPageFinished(WebView v,String url) {
                if (url.equals(ORIGIN+"index.html")) { loaded=true; receive(getIntent()); }
            }
        });
        browser.addJavascriptInterface(new Bridge(),"Mobile");
        setContentView(root);
        browser.loadUrl(ORIGIN+"index.html");
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            setIntent(intent);
            if (loaded) receive(intent);
        }
    }
    private void receive(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        CharSequence share = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (share != null) send("shared",Clip.firstLink(share.toString()));
    }
    private void send(String event,String payload) {
        runOnUiThread(() -> {
            if (browser != null) browser.evaluateJavascript("receive("+JSONObject.quote(event)+","
                +JSONObject.quote(payload).replace("\u2028","\\u2028").replace("\u2029","\\u2029")+")",null);
        });
    }

    private void reset() {
        attempt++;
        if (pending != null) pending.cancel(true);
        current=null;
    }

    private final class Bridge {
        @JavascriptInterface public void paste() {
            runOnUiThread(() -> {
                ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                ClipData data = clipboard.getPrimaryClip();
                CharSequence value = data == null ? null : data.getItemAt(0).getText();
                send("shared",value == null ? "" : Clip.firstLink(value.toString()));
            });
        }
        @JavascriptInterface public void clear() { runOnUiThread(MainActivity.this::reset); }
        @JavascriptInterface public void inspect(String input) {
            runOnUiThread(() -> {
                reset();
                String link = Clip.firstLink(input);
                if (link.isEmpty()) { send("error","กรุณาวางลิงก์ https:// ของคลิป"); return; }
                int token = attempt;
                pending = work.submit(() -> {
                    try {
                        Clip result = Engine.inspect(getApplicationContext(),link);
                        runOnUiThread(() -> {
                            if (attempt != token) return;
                            current=result;
                            send("clip",result.view.toString());
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> { if (attempt==token) send("error",Engine.problem(e)); });
                    }
                });
            });
        }
        @JavascriptInterface public void download(int index) {
            runOnUiThread(() -> {
                if (current==null) return;
                Transfer.start(MainActivity.this,current,index);
                if (Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        !=PackageManager.PERMISSION_GRANTED && !prefs().getBoolean("asked",false)) {
                    prefs().edit().putBoolean("asked",true).apply();
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
                }
            });
        }
        @JavascriptInterface public String status() { return Transfer.status(); }
        @JavascriptInterface public void cancel() { Transfer.cancel(); }
        @JavascriptInterface public void files() {
            work.submit(() -> {
                try {
                    JSONArray list = Library.list(MainActivity.this);
                    visibleFiles.clear();
                    for (int i=0;i<list.length();i++) visibleFiles.add(list.getJSONObject(i).getLong("id"));
                    send("files",list.toString());
                } catch (Exception error) { send("fileError","อ่านรายการไฟล์ไม่ได้"); }
            });
        }
        @JavascriptInterface public void open(long id) {
            if (!visibleFiles.contains(id)) return;
            runOnUiThread(() -> {
                try { startActivity(Library.open(id)); }
                catch (RuntimeException e) { Toast.makeText(MainActivity.this,"เปิดไฟล์ไม่ได้",Toast.LENGTH_SHORT).show(); }
            });
        }
        private SharedPreferences prefs() { return getSharedPreferences("settings",MODE_PRIVATE); }
        @JavascriptInterface public boolean hidden() { return prefs().getBoolean("hide",false); }
        @JavascriptInterface public void hide(boolean hide) { prefs().edit().putBoolean("hide",hide).apply(); }
    }

    @Override protected void onResume() { super.onResume(); browser.onResume(); if (loaded) send("refresh",""); }
    @Override protected void onPause() { browser.onPause(); super.onPause(); }
    @Override protected void onDestroy() {
        reset();
        work.shutdownNow();
        browser.removeJavascriptInterface("Mobile");
        browser.destroy();
        browser=null;
        super.onDestroy();
    }
}
