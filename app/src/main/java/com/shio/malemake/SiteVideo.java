package com.shio.malemake;

import org.json.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Narrow boundary between the untrusted website and the local download screen. */
final class SiteVideo {
    private static final Pattern SITE=Pattern.compile("(?:(?:www|m|[a-z]{2})\\.)?spankbang\\.com");
    private static final Pattern VIDEO=Pattern.compile("/([0-9a-z]{1,10})/(?:video|play)(?:/[^/]*)?/?");
    private static final Pattern MP4=Pattern.compile("/(?:[0-9]+/){1,4}([0-9]+)-(144|240|320|360|480|540|720|1080|1440|2160)p\\.mp4");
    static final int MAX_RESULT=48_000;

    private static URI https(String value) {
        if (value==null || !Clip.web(value)) return null;
        URI uri=URI.create(value);
        if (uri.getPort()!=-1 || !uri.getRawAuthority().equalsIgnoreCase(uri.getHost())) return null;
        return uri;
    }

    static boolean site(String url) {
        URI uri=https(url);
        return uri!=null && SITE.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches();
    }

    static String id(String link) {
        if (!site(link)) return null;
        Matcher m=VIDEO.matcher(URI.create(link).getRawPath());
        if (!m.matches()) return null;
        return Long.toString(Long.parseLong(m.group(1),36));
    }

    static boolean sameClip(String original,String actual) {
        String expected=id(original);
        return expected!=null && expected.equals(id(actual));
    }

    static boolean resource(String url) {
        URI uri=https(url);
        if (uri==null) return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        return host.equals("spankbang.com") || host.endsWith(".spankbang.com")
                || host.equals("sb-cd.com") || host.endsWith(".sb-cd.com");
    }

    // Only accept a URL actually returned by the current clip's player. Never
    // guess the URL or transfer cookies, headers or site-provided commands.
    static int height(String page,String media) {
        URI uri=https(media);
        if (uri==null || uri.getRawFragment()!=null ||
                !uri.getHost().matches("vdownload-[0-9]{1,5}\\.sb-cd\\.com")) return 0;
        Matcher m=MP4.matcher(uri.getRawPath());
        if (!m.matches() || !m.group(1).equals(id(page))) return 0;
        return Integer.parseInt(m.group(2));
    }

    static Clip parse(String page,String raw) throws JSONException {
        if (raw==null || raw.length()>MAX_RESULT) throw new IllegalArgumentException("site");
        JSONObject data=new JSONObject(raw);
        if (!sameClip(page,data.optString("page")) || !data.optBoolean("played")
                || data.optBoolean("blocked",true) || data.optBoolean("protected",true))
            throw new IllegalArgumentException("site");
        JSONArray sources=data.getJSONArray("sources"), formats=new JSONArray();
        if (sources.length()>16) throw new IllegalArgumentException("site");
        Set<Integer> seen=new HashSet<>();
        for (int i=0;i<sources.length();i++) {
            String url=sources.optString(i);
            int height=height(page,url);
            if (height==0 || !seen.add(height)) continue;
            formats.put(new JSONObject().put("format_id","site-"+height).put("url",url)
                    .put("protocol","https").put("ext","mp4").put("height",height));
        }
        if (formats.length()==0) throw new IllegalArgumentException("site");
        String name=data.optString("title","").trim();
        if (name.isEmpty() || name.length()>180) name="SpankBang "+id(page);
        long duration=data.optLong("duration",0);
        Clip clip=new Clip(page,new JSONObject().put("title",name).put("formats",formats)
                .put("duration",duration>=0 && duration<86400 ? duration : 0));
        // Keep signed media URLs in native memory, away from the app's JS bridge.
        clip.view.put("preview","").put("host","SpankBang").put("source","site");
        return clip;
    }
}
