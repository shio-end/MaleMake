package com.shio.malemake;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import org.json.JSONObject;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** A separate WebView process and storage directory. Never register Mobile here. */
public final class SiteActivity extends Activity {
    private static boolean configured;
    private String link, script;
    private WebView page;
    private TextView domain, message, protection;
    private String adScript;
    private boolean earlyFilter;
    private final AtomicInteger blocked=new AtomicInteger();
    private final AtomicBoolean updatingCount=new AtomicBoolean();
    private Button check;
    private ProgressBar progress;
    private int navigation;
    private boolean failed,reddit,bili,web;
    private volatile String post;

    private String asset(String filename) throws IOException {
        try (InputStream input=getAssets().open(filename);
             BufferedReader reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))) {
            StringBuilder source=new StringBuilder();
            for (String line; (line=reader.readLine())!=null;) source.append(line).append('\n');
            return source.toString();
        }
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        link=getIntent().getStringExtra("link");
        reddit=Reddit.supported(link);
        bili=Bili.videoKey(link)!=null;
        web=WebVideo.pageAllowed(link);
        post=link;
        if ((!web && !reddit && !bili && SiteVideo.id(link)==null) || !android.app.Application.getProcessName().equals(getPackageName()+":site")) {
            finish();
            return;
        }
        if (!configured) {
            WebView.setDataDirectorySuffix("site");
            configured=true;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        try {
            script=asset(web?"web-player.js":bili?"bili-player.js":reddit?"reddit-post.js":"verify-player.js");
            if (getIntent().getBooleanExtra("adBlock",true)) adScript=asset("ad-block.js");
        } catch (IOException e) {
            finish();
            return;
        }
        page=new WebView(this);
        layout();
        WebSettings settings=page.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setSaveFormData(false);
        page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        // Never create a second browser for an unsolicited window.open or target=_blank.
        page.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView view,boolean dialog,boolean gesture,android.os.Message result) {
                return false;
            }
        });
        if (adScript!=null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // This local script runs independently in each frame. No bridge, cookies or page data are returned.
            WebViewCompat.addDocumentStartJavaScript(page,adScript,Collections.singleton("*"));
            earlyFilter=true;
        }
        page.setDownloadListener((url,agent,disposition,mime,size) ->
                hint(Lang.text(SiteActivity.this,web?R.string.web_instructions:bili?R.string.bili_instructions:reddit?R.string.reddit_instructions:R.string.site_choose)));
        page.setWebViewClient(new SiteClient());
        CookieManager cookies=CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(page,false);
        // Also clear a previous session interrupted by Android killing this process.
        WebStorage.getInstance().deleteAllData();
        cookies.removeAllCookies(ignored -> {
            if (page!=null && !isFinishing()) page.loadUrl(post);
        });
    }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private Button button(String title,int color) {
        Button b=new Button(this);
        b.setText(title);
        b.setTextSize(15);
        b.setTextColor(color);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackgroundColor(0x00000000);
        b.setPadding(dp(10),0,dp(10),0);
        return b;
    }
    private void layout() {
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff026f86);
        root.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button close=button(Lang.text(SiteActivity.this,R.string.close),0xffffffff);
        close.setOnClickListener(v -> finish());
        bar.addView(close,dp(72),dp(52));
        domain=new TextView(this);
        domain.setTextSize(15);
        domain.setGravity(Gravity.CENTER);
        domain.setTypeface(Typeface.DEFAULT_BOLD);
        domain.setTextColor(0xffffffff);
        domain.setText(Uri.parse(link).getHost());
        domain.setSingleLine(true);
        domain.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout heading=new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.addView(domain,-1,-2);
        if (adScript!=null) {
            protection=new TextView(this);
            protection.setGravity(Gravity.CENTER);
            protection.setTextColor(0xffb8fbec);
            protection.setTextSize(12);
            protection.setSingleLine(true);
            protection.setText(Lang.text(this,R.string.ad_active));
            heading.addView(protection,-1,-2);
        }
        bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        Button refresh=button(Lang.text(SiteActivity.this,R.string.reload),0xffffffff);
        refresh.setOnClickListener(v -> { if (page!=null) page.loadUrl(post); });
        bar.addView(refresh,-2,dp(52));
        root.addView(bar,-1,-2);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        root.addView(progress,-1,dp(3));
        root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xfff9ffff);
        panel.setPadding(dp(15),dp(10),dp(15),dp(12));
        message=new TextView(this);
        message.setTextColor(0xff103e58);
        message.setTextSize(14);
        message.setGravity(Gravity.CENTER);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setPadding(0,0,0,dp(8));
        panel.addView(message,-1,-2);
        check=button(Lang.text(SiteActivity.this,web?R.string.web_check:bili?R.string.bili_check:reddit?R.string.reddit_check:R.string.check_video),0xffffffff);
        check.setTypeface(Typeface.DEFAULT_BOLD);
        check.setTextSize(17);
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(0xffe74032);
        check.setBackground(bg);
        enable(false);
        check.setOnClickListener(v -> inspect());
        panel.addView(check,-1,dp(50));
        root.addView(panel,-1,-2);
        setContentView(root);
        hint(Lang.text(SiteActivity.this,R.string.site_loading));
    }

    private void enable(boolean active) {
        check.setEnabled(active);
        check.setAlpha(active?1f:.55f);
    }
    private void hint(String text) { message.setText(text); }

    private boolean same(String url) {
        return web?WebVideo.same(link,url):bili?BiliStreams.same(link,url):reddit?Reddit.same(post,url):SiteVideo.sameClip(link,url);
    }
    private boolean navigationAllowed(String url) {
        return same(url) || (reddit && Reddit.login(url)) || (bili && BiliStreams.login(url));
    }
    private boolean resource(String url) {
        return web?WebVideo.remote(url):bili?BiliStreams.resource(url):reddit?Reddit.resource(url):SiteVideo.resource(url);
    }

    private final class SiteClient extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String url=r.getUrl().toString();
            if (!r.isForMainFrame()) return !resource(url);
            if (navigationAllowed(url)) return false;
            hint(Lang.text(SiteActivity.this,R.string.site_changed));
            return true;
        }
        @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r) {
            String url=r.getUrl().toString();
            if (!r.isForMainFrame() && adScript!=null && AdBlock.blockResource(url)) {
                blocked.incrementAndGet();
                if (updatingCount.compareAndSet(false,true)) v.postDelayed(() -> {
                    updatingCount.set(false);
                    if (page==v) protection.setText(Lang.text(SiteActivity.this,R.string.ad_blocked,blocked.get()));
                },200);
                return new WebResourceResponse("text/plain","UTF-8",204,"No Content",
                        Collections.singletonMap("Cache-Control","no-store"),new ByteArrayInputStream(new byte[0]));
            }
            // Compiled out of release builds. Never let a failed test filter reach the network.
            if (BuildConfig.SITE_FIXTURE && url.equals("https://th.spankbang.com/vast/fixture.xml"))
                return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            // Compiled out of release builds. The emulator uses a fully offline test page.
            if (BuildConfig.SITE_FIXTURE && url.equals("https://th.spankbang.com/z/video/malemake-fixture")) {
                try {
                    return new WebResourceResponse("text/html","UTF-8",getAssets().open("fixture.html"));
                } catch (IOException missing) {
                    return new WebResourceResponse("text/plain","UTF-8",null);
                }
            }
            // This callback runs off the UI thread. Resolve public hosts only here.
            if ((r.isForMainFrame()?navigationAllowed(url):resource(url))
                    && (!web || WebVideo.publicHost(url))) return null;
            return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
        }
        @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon) {
            navigation++;
            failed=false;
            enable(false);
            if (!navigationAllowed(url)) {
                v.stopLoading();
                fail(Lang.text(SiteActivity.this,R.string.site_redirect));
                return;
            }
            if (reddit && Reddit.postId(url)!=null) post=url;
            domain.setText(Uri.parse(url).getHost());
            progress.setVisibility(View.VISIBLE);
            hint(Lang.text(SiteActivity.this,R.string.site_loading));
        }
        @Override public void onPageFinished(WebView v,String url) {
            if (failed || !navigationAllowed(url) || !navigationAllowed(v.getUrl())) return;
            if (adScript!=null && !earlyFilter && same(url)) v.evaluateJavascript(adScript,null);
            if ((reddit && Reddit.postId(v.getUrl())==null) || (bili && !same(v.getUrl()))) {
                progress.setVisibility(View.INVISIBLE);
                enable(false);
                hint(Lang.text(SiteActivity.this,bili?R.string.bili_return:R.string.reddit_return));
                return;
            }
            progress.setVisibility(View.INVISIBLE);
            enable(true);
            hint(Lang.text(SiteActivity.this,web?R.string.web_instructions:bili?R.string.bili_instructions:reddit?R.string.reddit_instructions:R.string.site_instructions));
        }
        private void fail(String text) {
            failed=true;
            enable(false);
            progress.setVisibility(View.INVISIBLE);
            hint(text);
        }
        @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail) {
            // A dead renderer must be discarded. Never repeat a user's web actions.
            if (v==page) {
                navigation++;
                ((ViewGroup)v.getParent()).removeView(v);
                v.destroy();
                page=null;
                setResult(RESULT_CANCELED,new Intent().putExtra("interrupted",true));
                finish();
            }
            return true;
        }
        @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e) {
            if (r.isForMainFrame()) fail(Lang.text(SiteActivity.this,R.string.site_open_failed));
        }
        @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse response) {
            if (!r.isForMainFrame()) return;
            int status=response.getStatusCode();
            if (reddit && (status==401 || status==403)) fail(Lang.text(SiteActivity.this,R.string.reddit_denied));
            else fail(Lang.text(SiteActivity.this,R.string.site_http,status));
        }
    }

    private boolean ready(int token) {
        return page!=null && !isFinishing() && token==navigation && !failed && same(page.getUrl())
                && (!reddit || Reddit.postId(page.getUrl())!=null);
    }

    private void inspect() {
        if (!ready(navigation)) return;
        int token=++navigation;
        enable(false);
        if (bili) {
            hint(Lang.text(this,R.string.bili_checking));
            String slot=JSONObject.quote("__mmBili"+token);
            page.evaluateJavascript(script+"("+slot+")",ignored -> pollQuality(token,slot,0));
        } else page.evaluateJavascript(script,raw -> checked(token,raw));
    }

    // evaluateJavascript does not await a Promise. Poll only this one request
    // on the original episode, without installing an Android bridge on the site.
    private void pollQuality(int token,String slot,int attempt) {
        if (!ready(token)) return;
        String read="(()=>{const data=window["+slot+"]; if(data) delete window["+slot+"];return data})()";
        page.evaluateJavascript(read,raw -> {
            if (!ready(token)) return;
            if ((raw==null || raw.equals("null")) && attempt<60)
                page.postDelayed(() -> pollQuality(token,slot,attempt+1),250);
            else checked(token,raw);
        });
    }

    private void checked(int token,String raw) {
        if (!ready(token)) return;
        enable(true);
        try {
            if (raw==null || raw.length()>SiteVideo.MAX_RESULT) throw new IllegalArgumentException();
            String error=new JSONObject(raw).optString("error");
            if (web) {
                int problem=switch (error) {
                    case "protected" -> R.string.drm;
                    case "play" -> R.string.web_instructions;
                    case "ad" -> R.string.ad_playing;
                    case "multiple" -> R.string.web_multiple;
                    case "live" -> R.string.one_video;
                    case "" -> 0;
                    default -> R.string.web_missing;
                };
                if (problem!=0) { hint(Lang.text(this,problem)); return; }
                JSONObject selected=new JSONObject(raw);
                if (AdBlock.ad(selected.optString("url")) || AdBlock.ad(selected.optString("frame"))) {
                    hint(Lang.text(this,R.string.ad_playing));
                    return;
                }
                if (selected.has("frame")) {
                    try { WebVideo.fromFrame(link,raw); }
                    catch (IllegalArgumentException invalid) { hint(Lang.text(this,R.string.web_missing)); return; }
                } else WebVideo.fromPlayer(link,raw);
            } else if (bili) {
                int problem=switch (error) {
                    case "protected" -> R.string.drm;
                    case "region" -> R.string.region;
                    case "login" -> R.string.bili_login;
                    case "preview" -> R.string.premium;
                    case "play" -> R.string.bili_instructions;
                    case "" -> 0;
                    default -> R.string.bili_quality_missing;
                };
                if (problem!=0) { hint(Lang.text(this,problem)); return; }
                BiliStreams.parse(link,raw);
            } else if (reddit) {
                if ("gate".equals(error)) { hint(Lang.text(this,R.string.reddit_gate)); return; }
                Reddit.parse(post,raw);
            } else {
                switch (error) {
                    case "gate" -> { hint(Lang.text(this,R.string.site_gate)); return; }
                    case "play" -> { hint(Lang.text(this,R.string.site_play)); return; }
                    case "protected" -> { hint(Lang.text(this,R.string.drm)); return; }
                }
                SiteVideo.parse(link,raw);
            }
            setResult(RESULT_OK,new Intent().putExtra("result",raw));
            finish();
        } catch (Exception invalid) {
            hint(Lang.text(this,web?R.string.web_missing:bili?R.string.bili_quality_missing:reddit?R.string.reddit_missing:R.string.site_no_mp4));
        }
    }
    @Override protected void onPause() {
        if (page!=null) page.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (page!=null) page.onResume();
    }
    @Override protected void onDestroy() {
        if (page!=null) {
            page.stopLoading();
            page.setWebViewClient(null);
            page.setWebChromeClient(null);
            page.clearHistory();
            page.clearCache(true);
            ((ViewGroup)page.getParent()).removeView(page);
            page.destroy();
            page=null;
        }
        if (configured) {
            WebStorage.getInstance().deleteAllData();
            CookieManager.getInstance().removeAllCookies(null);
        }
        super.onDestroy();
    }
}
