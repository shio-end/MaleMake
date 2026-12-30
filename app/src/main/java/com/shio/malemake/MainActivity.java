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
    private final ExecutorService updater = Executors.newSingleThreadExecutor();
    private volatile Release available;
    private boolean checking, downloading, resumed;
    private File readyApk;
    private final SharedPreferences.OnSharedPreferenceChangeListener installListener=(prefs,key) -> {
        if (InstallResult.KEY.equals(key)) displayInstallResult();
    };
    private final Set<Long> visibleFiles = ConcurrentHashMap.newKeySet();
    private volatile Clip current;
    private WebView browser;
    private Future<?> pending;
    private static final int SITE_REQUEST=210;
    private String sitePage;
    private WebVideo webChoices;
    private int attempt;
    private boolean loaded;

    // Only app-owned HTML and script can execute. CSP blocks frames, foreign scripts and forms.
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        browser = new WebView(this);
        browser.setBackgroundColor(0xff026f86);
        UpdateJob.schedule(this);
        Updates.prefs(this).registerOnSharedPreferenceChangeListener(installListener);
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
                        if (path.equals("reef.jpg")) return new WebResourceResponse("image/jpeg",null,
                                getResources().openRawResource(R.raw.reef));
                        String type = switch (path) {
                            case "thai.ttf","fredoka.ttf" -> "font/ttf";
                            case "ocean.svg","prawn.svg" -> "image/svg+xml";
                            case "index.html" -> "text/html";
                            case "app.js","strings.js" -> "application/javascript";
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
                if (url.equals(ORIGIN+"index.html")) { loaded=true; receive(getIntent()); checkUpdate(false); }
            }
        });
        browser.addJavascriptInterface(new Bridge(),"Mobile");
        setContentView(root);
        browser.loadUrl(ORIGIN+"index.html");
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Intent.ACTION_SEND.equals(intent.getAction()) || Updates.ACTION.equals(intent.getAction())
                || "com.shio.malemake.TRANSFER".equals(intent.getAction())) {
            setIntent(intent);
            if (loaded) receive(intent);
        }
    }
    private void receive(Intent intent) {
        if (Updates.ACTION.equals(intent.getAction())) send("settings","");
        if ("com.shio.malemake.TRANSFER".equals(intent.getAction())) send("transfer","");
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

    private void sendError(int id) {
        send("localizedError",new JSONArray().put(Lang.localized(this,false,id))
                .put(Lang.localized(this,true,id)).toString());
    }

    private void reset() {
        attempt++;
        if (pending != null) pending.cancel(true);
        current=null;
        sitePage=null;
        webChoices=null;
    }

    private void checkUpdate(boolean manual) {
        if ((!manual && !Updates.auto(this)) || checking || downloading || readyApk!=null) return;
        checking=true;
        if (manual) {
            Updates.prefs(this).edit().remove(InstallResult.KEY).apply();
            send("update","checking");
        }
        updater.submit(() -> {
            try {
                Release r=Updates.check(this,manual);
                runOnUiThread(() -> {
                    checking=false;
                    if (!manual && !Updates.auto(this)) return;
                    available=r;
                    send("update",r==null ? "latest" : r.version);
                    if (r!=null) displayInstallResult();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    checking=false;
                    if (!manual && !Updates.auto(this)) return;
                    available=Updates.cached(this);
                    send("update",available==null ? "offline" : available.version);
                    if (available!=null) displayInstallResult();
                });
            }
        });
    }
    private boolean displayInstallResult() {
        String reason=Updates.prefs(this).getString(InstallResult.KEY,null);
        if (reason==null || !loaded || !resumed || available==null || downloading) return false;
        send("install",reason);
        return true;
    }

    private void install() {
        if (readyApk==null || !resumed) return;
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                send("install","permission");
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:"+getPackageName())));
                return;
            }
            File apk=readyApk;
            Release release=available;
            readyApk=null;
            downloading=true;
            send("install","preparing");
            updater.submit(() -> {
                String outcome="submitted";
                try { Updates.install(this,release,apk); }
                catch (UpdateFile.Rejected e) { outcome=e.getMessage(); }
                catch (SecurityException e) { outcome="blocked"; }
                catch (Exception e) { outcome="installer"; }
                String message=outcome;
                runOnUiThread(() -> {
                    downloading=false;
                    if (!displayInstallResult()) send("install",message);
                });
            });
        } catch (RuntimeException e) {
            readyApk=null;
            send("install","installer");
        }
    }
    private void downloadUpdate() {
        if (downloading || checking) return;
        if (readyApk!=null) { install(); return; }
        Release r=available;
        if (r==null || Transfer.active()) { send("install","busy"); return; }
        Updates.prefs(this).edit().remove(InstallResult.KEY).apply();
        downloading=true;
        send("install","0");
        updater.submit(() -> {
            try {
                File apk=Updates.download(this,r,p -> send("install",String.valueOf(p)));
                runOnUiThread(() -> {
                    downloading=false;
                    readyApk=apk;
                    install();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    downloading=false;
                    send("install",e instanceof UpdateFile.Rejected ? e.getMessage() : "error");
                });
            }
        });
    }

    @Override protected void onActivityResult(int request,int code,Intent data) {
        super.onActivityResult(request,code,data);
        if (request!=SITE_REQUEST || sitePage==null || !loaded) return;
        if (code!=RESULT_OK || data==null) {
            if (data!=null && data.getBooleanExtra("interrupted",false))
                sendError(R.string.site_stopped);
            else send("siteClosed","");
            return;
        }
        try {
            if (WebVideo.pageAllowed(sitePage)) {
                String raw=data.getStringExtra("result");
                if (raw!=null && raw.length()<=SiteVideo.MAX_RESULT && new JSONObject(raw).has("frame"))
                    checkFrame(WebVideo.fromFrame(sitePage,raw));
                else {
                    String media=WebVideo.fromPlayer(sitePage,raw);
                    checkSource(sitePage,new WebVideo.Source(sitePage,media,"",null),true);
                }
                return;
            }
            if (Bili.videoKey(sitePage)!=null) {
                Clip fromPlayer=BiliStreams.parse(sitePage,data.getStringExtra("result"));
                if (current!=null && sitePage.equals(current.link)) {
                    // Keep the existing selection if the player only returned
                    // a lower-quality preview of the same episode.
                    if (highest(fromPlayer)<highest(current)) {
                        sendError(R.string.bili_lower);
                        return;
                    }
                    fromPlayer.view.put("cover",current.view.optString("cover"));
                }
                current=fromPlayer;
                send("clip",current.view.toString());
                return;
            }
            if (Reddit.supported(sitePage)) {
                String source=Reddit.parse(sitePage,data.getStringExtra("result"));
                current=null;
                send("checkingReddit","");
                int token=++attempt;
                pending=work.submit(() -> {
                    try {
                        deliver(token,Engine.inspect(getApplicationContext(),source));
                    } catch (Exception error) {
                        runOnUiThread(() -> { if (attempt==token) sendError(Engine.problem(error)); });
                    }
                });
                return;
            }
            current=SiteVideo.parse(sitePage,data.getStringExtra("result"));
            send("clip",current.view.toString());
            if (BuildConfig.SITE_FIXTURE) {
                // Check the test page's actual rendered controls. No URLs or page content in logs.
                browser.evaluateJavascript("document.getElementById('title').textContent==='Browser fixture'"
                        +" && document.querySelector('#choices .chosen')?.textContent==='720p'"
                        +" && !document.getElementById('reopen').hidden", ok -> {
                    if ("true".equals(ok)) android.util.Log.i("SiteProbe","returned-720p");
                });
            }
        } catch (Exception e) {
            sendError(R.string.site_check_failed);
        }
    }

    private static int highest(Clip clip) {
        JSONArray choices=clip.view.optJSONArray("quality");
        return choices.optJSONObject(choices.length()-1).optInt("height");
    }

    private void deliver(int token,Clip result) {
        runOnUiThread(() -> {
            if (attempt!=token) return;
            if (Bili.videoKey(result.link)!=null || result.view.optBoolean("webPage")) sitePage=result.link;
            current=result;
            send("clip",result.view.toString());
        });
    }

    private void checkFrame(WebVideo list) {
        int token=++attempt;
        send("checkingWeb","");
        pending=work.submit(() -> {
            try {
                PlayerPages.expand(list,(url,origin)->DirectMedia.probe(url,origin,true));
                if (list.count()==0) throw new IllegalArgumentException("web");
                if (list.count()==1) inspectSource(token,list.page,list.source(0),true);
                else showPage(new DirectMedia.Probe(null,list),token);
            } catch (Exception error) {
                runOnUiThread(()->{ if (attempt==token) sendError(Engine.problem(error)); });
            }
        });
    }

    private void checkSource(String page,WebVideo.Source source,boolean fromPlayer) {
        int token=++attempt;
        send("checkingWeb","");
        pending=work.submit(() -> inspectSource(token,page,source,fromPlayer));
    }

    private void inspectSource(int token,String page,WebVideo.Source source,boolean fromPlayer) {
        try {
            Clip result=source.verified!=null ? source.verified :
                    Engine.embedded(getApplicationContext(),source.page,source.url);
            if (!WebVideo.same(page,source.page) || source.verified!=null || fromPlayer)
                result.view.put("embedded",true);
            runOnUiThread(() -> {
                if (token!=attempt) return;
                sitePage=page;
                current=result;
                // A manual player selection may be different from the visible drop-down choice.
                if (fromPlayer && webChoices!=null) {
                    webChoices=null;
                    send("webPlayerClip",result.view.toString());
                } else send("webClip",result.view.toString());
            });
        } catch (Exception error) {
            runOnUiThread(() -> {
                if (token!=attempt) return;
                sitePage=page;
                if (current==null && webChoices==null) send("web",android.net.Uri.parse(page).getHost());
                sendError(Engine.problem(error));
            });
        }
    }

    private DirectMedia.Probe readPage(String link) throws Exception {
        DirectMedia.Probe probe;
        try {
            probe=PlayerPages.inspect(link);
        } catch (RangeDownload.RateLimited e) {
            throw e;
        } catch (IOException error) {
            if ("restricted".equals(error.getMessage()) || !WebVideo.publicHost(link)) throw error;
            probe=new DirectMedia.Probe(null,new WebVideo(link));
        }
        return probe;
    }

    private void showPage(DirectMedia.Probe probe,int token) throws Exception {
        if (probe.clip!=null) { deliver(token,probe.clip); return; }
        if (probe.stream!=null) { deliver(token,Engine.inspect(getApplicationContext(),probe.stream)); return; }
        WebVideo list=probe.page;
        if (list.count()==1) {
            inspectSource(token,list.page,list.source(0),false);
            return;
        }
        String labels=list.labels().toString();
        runOnUiThread(() -> {
            if (token!=attempt) return;
            sitePage=list.page;
            if (list.count()==0) send("web",android.net.Uri.parse(sitePage).getHost());
            else {
                current=null;
                webChoices=list;
                send("webChoices",labels);
            }
        });
    }

    private void inspectPost(String link,int token) throws Exception {
        Reddit.Target target=Reddit.resolve(link,Reddit::read);
        try {
            String source=target.media!=null ? target.media : target.page;
            deliver(token,Engine.inspect(getApplicationContext(),source));
        } catch (Exception error) {
            int reason=Engine.problem(error);
            if (reason!=R.string.restricted && reason!=R.string.no_video &&
                    reason!=R.string.invalid_video && reason!=R.string.one_video && reason!=R.string.network)
                throw error;
            runOnUiThread(() -> {
                if (attempt!=token) return;
                sitePage=target.page;
                send("reddit",android.net.Uri.parse(sitePage).getHost());
            });
        }
    }

    private final class Bridge {
        @JavascriptInterface public String version() { return BuildConfig.VERSION_NAME; }
        @JavascriptInterface public boolean auto() { return Updates.auto(MainActivity.this); }
        @JavascriptInterface public void setAuto(boolean enabled) {
            Updates.prefs(MainActivity.this).edit().putBoolean("auto",enabled).apply();
            runOnUiThread(() -> {
                UpdateJob.schedule(MainActivity.this);
                if (enabled) checkUpdate(true);
            });
        }
        @JavascriptInterface public void check() { runOnUiThread(() -> checkUpdate(true)); }
        @JavascriptInterface public void upgrade() { runOnUiThread(MainActivity.this::downloadUpdate); }
        @JavascriptInterface public void releases() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://github.com/"+Release.REPO+"/releases/latest")));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this,Lang.text(MainActivity.this,R.string.no_browser),Toast.LENGTH_SHORT).show();
                }
            });
        }
        @JavascriptInterface public int parallel() { return prefs().getInt("parallel",RangeDownload.MAX_WORKERS); }
        @JavascriptInterface public void setParallel(int value) {
            if (value==1 || value==4 || value==RangeDownload.MAX_WORKERS)
                prefs().edit().putInt("parallel",value).apply();
        }
        @JavascriptInterface public boolean adBlock() { return prefs().getBoolean("adBlock",true); }
        @JavascriptInterface public void setAdBlock(boolean enabled) { prefs().edit().putBoolean("adBlock",enabled).apply(); }
        @JavascriptInterface public boolean motion() { return prefs().getBoolean("motion",true); }
        @JavascriptInterface public void animate(boolean enabled) { prefs().edit().putBoolean("motion",enabled).apply(); }
        @JavascriptInterface public boolean alerts() {
            return getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
        }
        @JavascriptInterface public void notifications() {
            runOnUiThread(() -> startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())));
        }
        @JavascriptInterface public void paste() {
            runOnUiThread(() -> {
                ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                ClipData data = clipboard.getPrimaryClip();
                CharSequence value = data == null ? null : data.getItemAt(0).getText();
                send("shared",value == null ? "" : Clip.firstLink(value.toString()));
            });
        }
        @JavascriptInterface public void clear() { runOnUiThread(MainActivity.this::reset); }
        @JavascriptInterface public void selectWeb(int index) {
            runOnUiThread(() -> {
                if (webChoices==null || index<0 || index>=webChoices.count()) return;
                current=null;
                checkSource(webChoices.page,webChoices.source(index),false);
            });
        }
        @JavascriptInterface public void openSite() {
            runOnUiThread(() -> {
                if (!resumed || (SiteVideo.id(sitePage)==null && !Reddit.supported(sitePage) && Bili.videoKey(sitePage)==null && !WebVideo.pageAllowed(sitePage))) return;
                try {
                    startActivityForResult(new Intent(MainActivity.this,SiteActivity.class)
                            .putExtra("link",sitePage).putExtra("english",english()).putExtra("adBlock",adBlock()),SITE_REQUEST);
                } catch (ActivityNotFoundException e) {
                    sendError(R.string.no_webview);
                }
            });
        }
        @JavascriptInterface public void inspect(String input) {
            runOnUiThread(() -> {
                reset();
                String link = Reddit.normalize(Clip.firstLink(input));
                if (link.isEmpty()) { sendError(R.string.missing_url); return; }
                if (SiteVideo.id(link)!=null) {
                    sitePage=link;
                    send("site",android.net.Uri.parse(link).getHost());
                    return;
                }
                int token = attempt;
                pending = work.submit(() -> {
                    try {
                        if (Reddit.supported(link)) {
                            inspectPost(link,token);
                            return;
                        }
                        String address=Bili.resolve(link,Bili::redirect);
                        if (Bili.series(address)) {
                            String list=Bili.episodes(address,Aki.read(address)).toString();
                            runOnUiThread(() -> { if (attempt==token) send("episodes",list); });
                            return;
                        }
                        DirectMedia.Probe probe=null;
                        if (PlayerPages.first(address)) {
                            try {
                                probe=readPage(address);
                            } catch (IOException failure) {
                                if (!"restricted".equals(failure.getMessage())) throw failure;
                                // Only the user can open the site. Never retry a denied request with credentials.
                                showPage(new DirectMedia.Probe(null,new WebVideo(address)),token);
                                return;
                            }
                            // Generic extractors can select a pre-roll if the real player loads on a tap.
                            if (probe.page==null || probe.page.count()>0 || WebVideo.alphaWatch(address)) {
                                showPage(probe,token);
                                return;
                            }
                        }
                        try {
                            deliver(token,Engine.inspect(getApplicationContext(),address));
                        } catch (Exception error) {
                            int reason=Engine.problem(error);
                            if (WebVideo.pageAllowed(address) && reason==R.string.restricted) {
                                showPage(new DirectMedia.Probe(null,new WebVideo(address)),token);
                                return;
                            }
                            if (WebVideo.pageAllowed(address) && (reason==R.string.no_video
                                    || reason==R.string.invalid_video || reason==R.string.one_video)) {
                                showPage(probe!=null?probe:readPage(address),token);
                                return;
                            }
                            if (Bili.videoKey(address)==null || (reason!=R.string.restricted && reason!=R.string.premium
                                    && reason!=R.string.no_video && reason!=R.string.invalid_video)) throw error;
                            runOnUiThread(() -> {
                                if (attempt!=token) return;
                                sitePage=address;
                                send("bili","www.bilibili.tv");
                                if (reason==R.string.premium) sendError(reason);
                            });
                        }
                    } catch (Exception e) {
                        runOnUiThread(() -> { if (attempt==token) sendError(Engine.problem(e)); });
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
        @JavascriptInterface public String status() { return Transfer.status(MainActivity.this); }
        @JavascriptInterface public void cancel() { Transfer.cancel(); }
        @JavascriptInterface public void files() {
            work.submit(() -> {
                try {
                    JSONArray list = Library.list(MainActivity.this);
                    visibleFiles.clear();
                    for (int i=0;i<list.length();i++) visibleFiles.add(list.getJSONObject(i).getLong("id"));
                    send("files",list.toString());
                } catch (Exception error) { send("fileError",Lang.text(MainActivity.this,R.string.no_files)); }
            });
        }
        @JavascriptInterface public void magnify(long id) {
            if (!visibleFiles.contains(id)) return;
            runOnUiThread(() -> startActivity(new Intent(MainActivity.this,SubtitleActivity.class)
                    .setData(Library.open(id).getData())));
        }
        @JavascriptInterface public void open(long id) {
            if (!visibleFiles.contains(id)) return;
            runOnUiThread(() -> {
                try { startActivity(Library.open(id)); }
                catch (RuntimeException e) { Toast.makeText(MainActivity.this,Lang.text(MainActivity.this,R.string.open_failed),Toast.LENGTH_SHORT).show(); }
            });
        }
        private SharedPreferences prefs() { return getSharedPreferences("settings",MODE_PRIVATE); }
        @JavascriptInterface public boolean english() { return Lang.english(MainActivity.this); }
        @JavascriptInterface public void setEnglish(boolean enabled) {
            prefs().edit().putBoolean("english",enabled).apply();
        }
        @JavascriptInterface public boolean hidden() { return prefs().getBoolean("hide",false); }
        @JavascriptInterface public void hide(boolean hide) { prefs().edit().putBoolean("hide",hide).apply(); }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        browser.onResume();
        if (loaded) {
            send("refresh","");
            if (readyApk!=null && getPackageManager().canRequestPackageInstalls()) install();
            else if (readyApk!=null) send("install","permission");
            else if (!displayInstallResult()) checkUpdate(false);
        }
    }
    @Override protected void onPause() { resumed=false; browser.onPause(); super.onPause(); }
    @Override protected void onDestroy() {
        reset();
        work.shutdownNow();
        Updates.prefs(this).unregisterOnSharedPreferenceChangeListener(installListener);
        updater.shutdownNow();
        browser.removeJavascriptInterface("Mobile");
        browser.destroy();
        browser=null;
        super.onDestroy();
    }
}
