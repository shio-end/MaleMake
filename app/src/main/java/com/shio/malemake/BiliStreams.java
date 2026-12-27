package com.shio.malemake;

import java.net.URI;
import java.util.*;
import org.json.*;

/** Quality choices for one BiliBili International video, including split MP4 tracks. */
final class BiliStreams {
    static boolean same(String expected,String actual) {
        String id=Bili.videoKey(expected);
        return id!=null && id.equals(Bili.videoKey(actual));
    }

    private static String host(String value) {
        if (!Clip.web(value)) return "";
        URI uri=URI.create(value);
        if (uri.getPort()!=-1 || !uri.getHost().equalsIgnoreCase(uri.getRawAuthority())) return "";
        return uri.getHost().toLowerCase(Locale.ROOT);
    }

    private static boolean under(String host,String domain) {
        return host.equals(domain) || host.endsWith("."+domain);
    }

    static boolean login(String url) {
        String host=host(url);
        return host.equals("passport.bilibili.tv") || ((host.equals("www.bilibili.tv") || host.equals("bilibili.tv"))
                && URI.create(url).getRawPath().matches("/(?:[a-zA-Z]{2}/)?(?:login|passport|account)(?:/.*)?"));
    }

    private static boolean cdn(String host) {
        return under(host,"bstarstatic.com") || under(host,"bilivideo.com") || under(host,"bilivideo.cn")
                || under(host,"bilivideo.net") || under(host,"biliintl.com") || under(host,"bilibili.tv")
                || host.matches("upos-[a-z0-9-]+\\.akamaized\\.net");
    }

    static boolean resource(String url) {
        String host=host(url);
        return cdn(host) || under(host,"hdslb.com") || under(host,"biliimg.com")
                || under(host,"bilibili.com") || under(host,"geetest.com") || under(host,"geevisit.com");
    }

    private static boolean media(String url) {
        if (!cdn(host(url))) return false;
        URI uri=URI.create(url);
        String path=uri.getRawPath();
        return uri.getRawFragment()==null && uri.normalize().getRawPath().equals(path)
                && path.matches("(?i)/[a-z0-9_./%+=~-]+\\.(?:mp4|m4s|m4a|m4v)");
    }

    static Clip inspect(String page,JSONObject data) throws JSONException {
        // yt-dlp may use the .m4s suffix for an ISO BMFF audio or video track.
        JSONArray formats=data.optJSONArray("formats");
        for (int i=0;formats!=null && i<formats.length();i++) {
            JSONObject f=formats.optJSONObject(i);
            if (f==null || !"m4s".equals(f.optString("ext"))) continue;
            f.put("ext","none".equals(f.optString("vcodec"))?"m4a":"mp4");
        }
        Clip clip=new Clip(page,data);
        clip.view.put("source","bili").put("host","BiliBili");
        return clip;
    }

    // Rebuild formats from a small set of fields. Never trust format selectors,
    // headers, commands or playlists from a page in the external WebView.
    private static JSONObject format(JSONObject track,boolean audio) throws JSONException {
        if (track==null || !media(track.optString("url")) || track.optBoolean("protected",true)) return null;
        int w=track.optInt("width"),h=track.optInt("height");
        if (!audio && (h<=0 || w<=0 || h>32768 || w>32768)) return null;
        String id=audio?"bili-a":"bili-v"+Math.min(w,h);
        JSONObject f=new JSONObject().put("url",track.getString("url")).put("protocol","https")
                .put("ext",audio?"m4a":"mp4").put("format_id",id)
                .put("http_headers",new JSONObject().put("Referer","https://www.bilibili.tv/"));
        if (audio) f.put("vcodec","none");
        else f.put("width",w).put("height",h).put("acodec","none");
        long size=track.optLong("size");
        if (size>0 && size<1L<<40) f.put("filesize",size);
        return f;
    }

    static JSONObject manifest(String page,String raw,String selected) throws JSONException {
        if (raw==null || raw.length()>SiteVideo.MAX_RESULT) throw new IllegalArgumentException("biliquality");
        JSONObject result=new JSONObject(raw);
        if (!same(page,result.optString("page")) || !result.optBoolean("played")
                || result.optBoolean("protected",true)) throw new IllegalArgumentException("biliquality");
        JSONArray videos=result.getJSONArray("videos");
        if (videos.length()>24) throw new IllegalArgumentException("biliquality");
        JSONObject audio=format(result.optJSONObject("audio"),true);
        if (result.optBoolean("hasAudio") && audio==null) throw new IllegalArgumentException("biliquality");
        JSONArray formats=new JSONArray();
        Set<String> seen=new HashSet<>();
        for (int i=0;i<videos.length();i++) {
            JSONObject f=format(videos.optJSONObject(i),false);
            if (f==null) continue;
            String id=f.getString("format_id");
            if (!seen.add(id)) continue;
            if (selected==null || selected.equals(id+(audio!=null?"+bili-a":""))) formats.put(f);
        }
        if (formats.length()==0) throw new IllegalArgumentException("biliquality");
        if (audio!=null) formats.put(audio);
        String title=result.optString("title","").trim();
        if (title.isEmpty() || title.length()>300) title="BiliBili";
        return new JSONObject().put("id",Bili.videoKey(page).replace('/','-')).put("title",title)
                .put("duration",Math.max(0,result.optLong("duration"))).put("formats",formats);
    }

    static Clip parse(String page,String raw) throws JSONException {
        Clip clip=inspect(page,manifest(page,raw,null));
        clip.biliResult=raw;
        clip.view.put("fromPlayer",true);
        return clip;
    }
}
