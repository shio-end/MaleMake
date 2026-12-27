package com.shio.malemake;

import java.net.URI;
import java.net.InetAddress;
import java.io.IOException;
import java.util.*;
import org.json.*;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Public links explicitly published by a page. No script evaluation or traffic interception. */
final class WebVideo {
    static final int MAX_CHOICES=24;
    final String page;
    private final Map<String,String> sources=new LinkedHashMap<>();

    WebVideo(String page) { this.page=page; }

    // Keep the isolated browser off local services, custom ports and app assets.
    static boolean remote(String url) {
        if (!Clip.web(url)) return false;
        URI uri=URI.create(url);
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if (uri.getPort()!=-1 || !host.equalsIgnoreCase(uri.getRawAuthority())
                || host.equals("appassets.androidplatform.net") || host.endsWith(".androidplatform.net")) return false;
        return host.contains(".") && host.matches("[a-z0-9.-]+\\.[a-z][a-z0-9-]+")
                && !host.matches(".*\\.(?:local|localhost|internal|lan|home|arpa|onion)");
    }

    static boolean publicHost(String url) {
        if (!remote(url)) return false;
        try {
            for (InetAddress addr:InetAddress.getAllByName(URI.create(url).getHost())) {
                if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()
                        || addr.isAnyLocalAddress() || addr.isMulticastAddress()) return false;
                byte[] ip=addr.getAddress();
                if (ip.length==16 && (ip[0]&254)==252) return false;
                if (ip.length==4 && (ip[0]==0 || (ip[0]==100 && (ip[1]&192)==64))) return false;
            }
            return true;
        } catch (IOException | SecurityException unavailable) { return false; }
    }

    static boolean file(String url) {
        return remote(url) && URI.create(url).getRawPath().matches("(?i).*\\.(mp4|webm|m4v|mov|mkv)");
    }

    static boolean stream(String url) {
        return remote(url) && URI.create(url).getRawPath().matches("(?i).*\\.(m3u8|mpd)");
    }

    static boolean pageAllowed(String url) {
        return remote(url) && !file(url) && !stream(url) && !Clip.landing(url)
                && SiteVideo.id(url)==null && Bili.videoKey(url)==null && !Bili.series(url)
                && !Reddit.supported(url) && Reddit.video(url)==null && Reddit.watch(url)==null
                && Aki.episode(url)==null && Fairy.episode(url)==null && !Fairy.master(url);
    }

    static boolean same(String page,String value) {
        if (!remote(page) || !remote(value)) return false;
        URI a=URI.create(page), b=URI.create(value);
        return a.getHost().equalsIgnoreCase(b.getHost())
                && a.getRawPath().replaceFirst("/$","").equals(b.getRawPath().replaceFirst("/$",""))
                && Objects.equals(a.getRawQuery(),b.getRawQuery());
    }

    private static String label(String value) {
        String text=value.replaceAll("[\\p{Cntrl}\\p{Cf}]+"," ").trim();
        return text.substring(0,text.offsetByCodePoints(0,Math.min(text.codePointCount(0,text.length()),90)));
    }

    private void add(String url,String name) {
        if (!remote(url) || same(page,url) || sources.size()>=MAX_CHOICES) return;
        int hash=url.indexOf('#');
        if (hash>=0) url=url.substring(0,hash);
        String path=URI.create(url).getRawPath();
        if (path.matches("(?i).*\\.(?:srt|vtt|png|jpe?g|gif|svg|webp|ogg|ogv|mp3|m4a|aac|wav|ts|m4s)")) return;
        if (path.matches("(?i).*/(?:ads?|advert|preroll|midroll|postroll|trailer-ad)(?:[._/-].*)?")) return;
        String text=label(name);
        if (text.isEmpty()) text=label(path.substring(path.lastIndexOf('/')+1));
        if (!sources.containsKey(url)) sources.put(url,text);
    }

    int count() { return sources.size(); }
    String at(int i) { return new ArrayList<>(sources.keySet()).get(i); }

    JSONArray labels() throws JSONException {
        JSONArray result=new JSONArray();
        for (Map.Entry<String,String> e:sources.entrySet()) {
            result.put(new JSONObject().put("name",e.getValue()).put("host",URI.create(e.getKey()).getHost()));
        }
        return result;
    }

    private static boolean ignore(Element e) {
        return e.closest("[hidden],[inert],[aria-hidden=true],template,noscript,aside,[data-ad],"
                +".ad,.ads,.advertisement,.preroll,.preview,.related,.recommendations,[data-drm]")!=null;
    }

    // Only explicit video players. Arbitrary frames may be ads, forms or other pages.
    private static boolean embed(String url) {
        if (!remote(url)) return false;
        if (file(url) || stream(url)) return true;
        URI uri=URI.create(url);
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        return (host.matches("(?:www\\.)?youtube(?:-nocookie)?\\.com")
                    && uri.getRawPath().matches("/embed/[a-zA-Z0-9_-]{11}/?"))
                || (host.equals("player.vimeo.com") && uri.getRawPath().matches("/video/[0-9]+/?"));
    }

    static WebVideo fromPage(String page,Document doc) {
        WebVideo list=new WebVideo(page);
        if (!pageAllowed(page) || doc.selectFirst("form input[type=password],dialog[open],[aria-modal=true]")!=null)
            return list;
        for (Element video:doc.select("video")) {
            if (ignore(video)) continue;
            String title=video.attr("title");
            if (title.isEmpty()) title=video.attr("aria-label");
            for (String key:new String[]{"src","data-src"}) list.add(video.absUrl(key),title);
            for (Element source:video.select("source[src],source[data-src]")) {
                if (ignore(source) || source.attr("type").startsWith("audio/")) continue;
                String name=source.attr("label");
                if (name.isEmpty()) name=title;
                for (String key:new String[]{"src","data-src"}) list.add(source.absUrl(key),name);
            }
        }
        for (Element frame:doc.select("iframe[src],iframe[data-src]")) {
            if (ignore(frame)) continue;
            for (String key:new String[]{"src","data-src"}) {
                String url=frame.absUrl(key);
                if (embed(url)) list.add(url,frame.attr("title"));
            }
        }
        if (list.count()>0) return list;
        for (Element meta:doc.select("meta[property=og:video],meta[property=og:video:url],"
                +"meta[property=og:video:secure_url],meta[name=twitter:player:stream],"
                +"meta[itemprop=contentUrl],link[as=video]")) {
            String url=meta.absUrl(meta.hasAttr("href")?"href":"content");
            if (embed(url) || meta.attr("name").equals("twitter:player:stream"))
                list.add(url,"");
        }
        // Only read structured VideoObject metadata. Embedded HTML and arbitrary JS stay inert.
        for (Element script:doc.select("script[type=application/ld+json]")) {
            String text=script.data().trim();
            if (text.length()>65536 || !text.contains("VideoObject") || !shallow(text)) continue;
            try { list.schema(new JSONTokener(text).nextValue(),doc,0); }
            catch (JSONException | IllegalArgumentException invalid) { /* malformed optional metadata */ }
        }
        if (list.count()==0) {
            for (Element anchor:doc.select("a[download][href],a[type^=video/][href]")) {
                if (!ignore(anchor) && (file(anchor.absUrl("href")) || stream(anchor.absUrl("href"))))
                    list.add(anchor.absUrl("href"),anchor.text());
            }
        }
        return list;
    }

    // Bound nesting before Android's recursive JSON parser sees public page metadata.
    private static boolean shallow(String s) {
        int depth=0;
        boolean quoted=false;
        for (int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if (quoted && c=='\\') { i++; continue; }
            if (c=='"') quoted=!quoted;
            else if (!quoted && (c=='{' || c=='[')) { if (++depth>24) return false; }
            else if (!quoted && (c=='}' || c==']')) { if (--depth<0) return false; }
        }
        return !quoted && depth==0;
    }

    private void schema(Object node,Document doc,int depth) {
        if (depth>5 || count()>=MAX_CHOICES) return;
        if (node instanceof JSONArray array) {
            for (int i=0;i<array.length();i++) schema(array.opt(i),doc,depth+1);
        } else if (node instanceof JSONObject obj) {
            if ("VideoObject".equals(obj.optString("@type")) && obj.optBoolean("isAccessibleForFree",true)) {
                String content=obj.optString("contentUrl");
                if (!content.isEmpty()) add(URI.create(doc.baseUri()).resolve(content).toString(),obj.optString("name"));
            }
            for (String key:new String[]{"@graph","video","mainEntity"}) schema(obj.opt(key),doc,depth+1);
        }
    }

    static String fromPlayer(String page,String raw) throws JSONException {
        if (raw==null || raw.length()>SiteVideo.MAX_RESULT || !shallow(raw)) throw new IllegalArgumentException("web");
        JSONObject data=new JSONObject(raw);
        String media=data.optString("url");
        if (!pageAllowed(page) || !same(page,data.optString("page")) || !remote(media) || same(page,media)
                || !data.optBoolean("played") || data.optBoolean("protected",true))
            throw new IllegalArgumentException("web");
        return media;
    }
}
