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
    static final class Source {
        final String page,url,name;
        final Clip verified;
        Source(String page,String url,String name,Clip verified) {
            this.page=page;
            this.url=url;
            this.name=name;
            this.verified=verified;
        }
    }
    private final Map<String,Source> sources=new LinkedHashMap<>();
    final Set<String> frames=new LinkedHashSet<>();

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
                && Aki.episode(url)==null && !"fairyanime.net".equalsIgnoreCase(URI.create(url).getHost())
                && !Fairy.master(url);
    }

    static boolean alphaWatch(String url) {
        if (!remote(url)) return false;
        URI uri=URI.create(url);
        return uri.getHost().matches("(?i)(www\\.)?alpha-hen\\.com")
                && uri.getPath().matches("/watch/[^/]+/?");
    }

    static boolean same(String page,String value) {
        if (!remote(page) || !remote(value)) return false;
        URI a=URI.create(page), b=URI.create(value);
        if (!Objects.equals(a.getRawQuery(),b.getRawQuery())) return false;
        // Android may re-encode a Thai slug with uppercase percent escapes.
        if (alphaWatch(page) && alphaWatch(value))
            return a.getPath().replaceFirst("/$","").equals(b.getPath().replaceFirst("/$",""));
        return a.getHost().equalsIgnoreCase(b.getHost())
                && a.getRawPath().replaceFirst("/$","").equals(b.getRawPath().replaceFirst("/$",""));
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
        if (AdBlock.ad(url)) return;
        String text=label(name);
        if (text.isEmpty()) text=label(path.substring(path.lastIndexOf('/')+1));
        include(new Source(page,url,text,null));
    }

    void include(Source item) {
        if (count()<MAX_CHOICES && !AdBlock.ad(item.url) && !sources.containsKey(item.url)) sources.put(item.url,item);
    }

    int count() { return sources.size(); }
    Source source(int i) { return new ArrayList<>(sources.values()).get(i); }
    String at(int i) { return source(i).url; }

    JSONArray labels() throws JSONException {
        JSONArray result=new JSONArray();
        for (Source e:sources.values()) {
            result.put(new JSONObject().put("name",e.name).put("host",URI.create(e.url).getHost()));
        }
        return result;
    }

    private static final java.util.regex.Pattern HIDDEN=java.util.regex.Pattern.compile(
            "(?:^|;)\\s*(?:display\\s*:\\s*none|visibility\\s*:\\s*hidden|opacity\\s*:\\s*0)\\s*(?:!important\\s*)?(?:;|$)",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static boolean ignore(Element e) {
        for (Element el=e;el!=null;el=el.parent()) {
            if (HIDDEN.matcher(el.attr("style")).find()) return true;
        }
        return e.closest("[hidden],[inert],[aria-hidden=true],template,noscript,aside,[data-ad],"
                +".ad,.ads,.advertisement,.preroll,.preview,.related,.recommendations,[data-drm],"
                +".ad-container,.ad-slot,.sponsor,.trailer,.comments,nav,footer,[data-ad-slot],"
                +".ad-banner,.ads-banner,.ad-wrapper,.ad-box,.ads-overlay,.ad-unit,.banner-ads,"
                +".ad-overlay,.video-ads,.adsbox,.ima-ad-container,.vjs-ad-playing,.jw-flag-ads,"
                +".ad-showing,.midroll,.postroll,[data-ad-playing=true],[data-advertisement]")!=null;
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

    private static String address(Element node,String attribute) {
        String value=node.attr(attribute).trim();
        if (value.isEmpty()) return "";
        // Jsoup may drop embedded credentials during resolution. Check the raw URL first.
        try {
            if (URI.create(value).getRawUserInfo()!=null) return "";
            return node.absUrl(attribute);
        } catch (IllegalArgumentException invalid) { return ""; }
    }

    private static boolean small(String size,int minimum) {
        return size.matches("[0-9]{1,4}(?:px)?") && Integer.parseInt(size.replace("px",""))<minimum;
    }

    // Discover only player embeddings, not arbitrary outgoing links or unlabelled frames.
    private void player(String url,String name,boolean marked) {
        if (!remote(url) || same(page,url) || AdBlock.ad(url) || frames.size()>=PlayerPages.LIMIT) return;
        URI uri=URI.create(url);
        String path=uri.getPath().toLowerCase(Locale.ROOT);
        if (path.matches(".*(?:^|[/._-])(?:ad[s]?|advert|preroll|login|auth|tracking|pixel|banner|widget|chat|share|comments?)(?:[/._-].*)?")
                || uri.getHost().toLowerCase(Locale.ROOT).matches(".*(?:^|\\.)(?:ads?|adserver|doubleclick|googlesyndication|googletagmanager|analytics)\\..*"))
            return;
        if (embed(url)) { add(url,name); return; }
        if (!pageAllowed(url)) return;
        if (marked || path.matches(".*/(?:embed|embedplayer|player|play|playback|video|e)(?:[/._-].*)?")
                || uri.getHost().toLowerCase(Locale.ROOT).matches("(?:player|embed|video)\\..*"))
            frames.add(url.split("#",2)[0]);
    }

    // Only parse a player's own structured source list. Never run inline JavaScript.
    private void setup(Element player,String raw) {
        if (raw.isEmpty() || raw.length()>65536 || !shallow(raw)) return;
        try {
            JSONObject settings=new JSONObject(raw);
            if (settings.has("drm") || settings.has("keySystems") || settings.has("eme")
                    || settings.optBoolean("live") || settings.optBoolean("encrypted")) return;
            JSONArray files=settings.optJSONArray("sources");
            if (files==null) return;
            for (int i=0;i<Math.min(files.length(),MAX_CHOICES);i++) {
                JSONObject item=files.optJSONObject(i);
                if (item==null || item.has("drm") || item.has("keySystems") || item.has("eme")
                        || item.optBoolean("encrypted") || item.optString("type").startsWith("audio/")) continue;
                String src=item.optString("src",item.optString("file",""));
                if (src.isEmpty()) continue;
                String address=URI.create(player.baseUri()).resolve(src).toString();
                if (file(address) || stream(address)) add(address,item.optString("label"));
            }
        } catch (JSONException | IllegalArgumentException invalid) { /* optional player metadata */ }
    }

    static WebVideo fromPage(String page,Document doc) {
        WebVideo list=new WebVideo(page);
        if (!pageAllowed(page) || doc.selectFirst("form input[type=password],dialog[open],[aria-modal=true]")!=null)
            return list;
        for (Element video:doc.select("video")) {
            if (ignore(video)) continue;
            String title=video.attr("title");
            if (title.isEmpty()) title=video.attr("aria-label");
            for (String key:new String[]{"src","data-src","data-hls","data-mp4"}) list.add(address(video,key),title);
            list.setup(video,video.attr("data-setup"));
            for (Element source:video.select("source[src],source[data-src]")) {
                if (ignore(source) || source.attr("type").startsWith("audio/")) continue;
                String name=source.attr("label");
                if (name.isEmpty()) name=title;
                for (String key:new String[]{"src","data-src"}) list.add(address(source,key),name);
            }
        }
        for (Element settings:doc.select("[data-player-config],script[type=application/json]#player-config")) {
            if (!ignore(settings)) list.setup(settings,settings.hasAttr("data-player-config")
                    ? settings.attr("data-player-config") : settings.data());
        }
        for (Element frame:doc.select("iframe[src],iframe[data-src],iframe[data-lazy-src],iframe[data-original],"
                +"[data-embed-url],[data-player-url]")) {
            if (ignore(frame) || frame.hasAttr("srcdoc") || small(frame.attr("width"),160)
                    || small(frame.attr("height"),90)) continue;
            String marker=(frame.id()+" "+frame.className()+" "+frame.attr("title")).toLowerCase(Locale.ROOT);
            if (marker.matches(".*\\b(?:ads?|advertisement|banner|sponsor|tracking|preroll|trailer)\\b.*")) continue;
            boolean marked=frame.closest("#player,#video_player,#video-player,.player,.video-player,.embed-responsive,"
                    +"#player_embed,#dooplay_player_response,.player-embed,.videoWrapper,.wp-video,.embed-container,"
                    +".video-container,.player-wrapper,.video-embed,[data-player-url],[data-embed-url]")!=null
                    || marker.matches(".*\\b(?:video|player|playback|embed)\\b.*");
            for (String key:new String[]{"data-player-url","data-embed-url","data-src","data-lazy-src","data-original","src"}) {
                if (!frame.hasAttr(key) || frame.attr(key).trim().isEmpty()) continue;
                list.player(address(frame,key),frame.attr("title"),marked);
            }
        }
        if (list.count()>0 || !list.frames.isEmpty()) return list;
        for (Element meta:doc.select("meta[property=og:video],meta[property=og:video:url],"
                +"meta[property=og:video:secure_url],meta[name=twitter:player:stream],"
                +"meta[name=twitter:player],meta[itemprop=embedUrl],meta[itemprop=contentUrl],link[as=video]")) {
            String url=address(meta,meta.hasAttr("href")?"href":"content");
            if (embed(url) || meta.attr("name").equals("twitter:player:stream"))
                list.add(url,"");
            else list.player(url,"",meta.attr("name").equals("twitter:player") || meta.attr("itemprop").equals("embedUrl"));
        }
        // Only read structured VideoObject metadata. Embedded HTML and arbitrary JS stay inert.
        for (Element script:doc.select("script[type=application/ld+json]")) {
            String text=script.data().trim();
            if (text.length()>65536 || !text.contains("VideoObject") || !shallow(text)) continue;
            try { list.schema(new JSONTokener(text).nextValue(),doc,0); }
            catch (JSONException | IllegalArgumentException invalid) { /* malformed optional metadata */ }
        }
        if (list.count()==0 && list.frames.isEmpty()) {
            for (Element anchor:doc.select("a[download][href],a[type^=video/][href]")) {
                String url=address(anchor,"href");
                if (!ignore(anchor) && (file(url) || stream(url))) list.add(url,anchor.text());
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
                String embed=obj.optString("embedUrl");
                if (content.isEmpty() && !embed.isEmpty())
                    player(URI.create(doc.baseUri()).resolve(embed).toString(),obj.optString("name"),true);
            }
            for (String key:new String[]{"@graph","video","mainEntity"}) schema(obj.opt(key),doc,depth+1);
        }
    }

    static WebVideo fromFrame(String page,String raw) throws JSONException {
        if (raw==null || raw.length()>SiteVideo.MAX_RESULT || !shallow(raw)) throw new IllegalArgumentException("web");
        JSONObject data=new JSONObject(raw);
        if (!pageAllowed(page) || !same(page,data.optString("page")) || !data.optBoolean("interacted")
                || data.has("url") || data.optBoolean("protected")) throw new IllegalArgumentException("web");
        WebVideo result=new WebVideo(page);
        result.player(data.optString("frame"),"",false);
        if (result.frames.isEmpty() && result.count()==0) throw new IllegalArgumentException("web");
        return result;
    }

    static String fromPlayer(String page,String raw) throws JSONException {
        if (raw==null || raw.length()>SiteVideo.MAX_RESULT || !shallow(raw)) throw new IllegalArgumentException("web");
        JSONObject data=new JSONObject(raw);
        String media=data.optString("url");
        if (!pageAllowed(page) || !same(page,data.optString("page")) || !remote(media) || same(page,media)
                || AdBlock.ad(media) || !data.optBoolean("played") || data.optBoolean("protected",true))
            throw new IllegalArgumentException("web");
        return media;
    }
}
