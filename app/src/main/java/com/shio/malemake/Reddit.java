package com.shio.malemake;

import org.json.JSONObject;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolve only the media attached to the requested post, never the feed or replies. */
final class Reddit {
    private static final Pattern HOST=Pattern.compile("(?:(?:www|m|old|new|np|sh|i|nm)\\.)?reddit\\.com");
    private static final String OWNER="(?:((?:r|user|u)/[A-Za-z0-9_-]{1,32})/)?";
    private static final Pattern POST=Pattern.compile("/"+OWNER+"comments/([a-zA-Z0-9]{3,14})(?:/[^/]*){0,2}/?");
    private static final Pattern SHARE=Pattern.compile("/"+OWNER+"s/([a-zA-Z0-9_-]{4,64})/?");
    private static final Pattern VIDEO=Pattern.compile(
            "/([a-zA-Z0-9]{6,32})(?:/(?:DASHPlaylist\\.mpd|HLSPlaylist\\.m3u8|DASH_[0-9]+(?:_[0-9]+)?(?:_[KM]|\\.mp4)|HLS_[0-9]+(?:_[0-9]+)?(?:_[KM]_v[0-9]+)?\\.m3u8))?/?");
    private static final Pattern PLAYER=Pattern.compile("/link/([a-zA-Z0-9]{3,14})/video/([a-zA-Z0-9]{6,32})/player/?");
    private static final Pattern GIF=Pattern.compile("/(?:watch|ifr)/([A-Za-z0-9]{3,100})/?");

    private static URI https(String url) {
        if (!Clip.web(url)) return null;
        URI uri=URI.create(url);
        if (uri.getPort()!=-1 || !uri.getHost().equalsIgnoreCase(uri.getRawAuthority())
                || !uri.getRawPath().equals(uri.normalize().getRawPath())) return null;
        return uri;
    }

    static String postId(String url) {
        URI uri=https(url);
        if (uri==null) return null;
        if ("redd.it".equalsIgnoreCase(uri.getHost()) && uri.getRawPath().matches("/[a-zA-Z0-9]{3,14}/?"))
            return uri.getRawPath().replace("/","").toLowerCase(Locale.ROOT);
        if (!HOST.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches()) return null;
        Matcher m=POST.matcher(uri.getRawPath());
        return m.matches()?m.group(2).toLowerCase(Locale.ROOT):null;
    }

    private static Matcher share(String url) {
        URI uri=https(url);
        if (uri==null || !HOST.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches()) return null;
        Matcher m=SHARE.matcher(uri.getRawPath());
        return m.matches()?m:null;
    }

    static boolean supported(String url) { return postId(url)!=null || share(url)!=null; }

    private static String owner(Matcher path) {
        String scope=path.group(1);
        if (scope==null) return "";
        // Reddit serves profile posts under /u/name, /user/name and /r/u_name.
        return scope.toLowerCase(Locale.ROOT).replaceFirst("^(?:user/|r/u_)", "u/");
    }

    static boolean same(String original,String actual) {
        String id=postId(original);
        if (id!=null) return id.equals(postId(actual));
        Matcher source=share(original);
        if (source==null) return false;
        Matcher other=share(actual);
        if (other!=null) return source.group(2).equals(other.group(2)) && owner(source).equals(owner(other));
        if (postId(actual)==null) return false;
        if (owner(source).isEmpty()) return true;
        Matcher post=POST.matcher(URI.create(actual).getRawPath());
        return post.matches() && owner(source).equals(owner(post));
    }

    // Only unwrap Reddit media viewers for known video hosts. Do not turn this
    // into an arbitrary redirect or pass a viewer's share parameters on.
    static String normalize(String link) {
        URI uri=https(link);
        if (uri==null) return link;
        String path=uri.getRawPath(), host=uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("redd.it") && postId(link)!=null)
            return "https://www.reddit.com/comments/"+postId(link)+"/";
        if (host.matches("(?:www\\.)?redditmedia\\.com") && POST.matcher(path).matches())
            return "https://www.reddit.com"+path;
        if (!HOST.matcher(host).matches()) return link;
        if (path.startsWith("/u/") && postId(link)!=null)
            return "https://www.reddit.com/user/"+path.substring(3);
        if (path.matches("/gallery/[a-zA-Z0-9]{3,14}/?"))
            return "https://www.reddit.com/comments/"+path.substring(9);
        if (path.matches("/media/?") && uri.getRawQuery()!=null) {
            for (String param:uri.getRawQuery().split("&")) {
                if (!param.startsWith("url=")) continue;
                try {
                    String media=source(URLDecoder.decode(param.substring(4),"UTF-8"),null);
                    if (media!=null) return media;
                } catch (IOException | IllegalArgumentException invalid) { return link; }
            }
        }
        return link;
    }

    static boolean login(String url) {
        URI uri=https(url);
        return uri!=null && HOST.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches()
                && uri.getRawPath().matches("/(?:(?:account/)?login|over18|verify|maturecontent)(?:/.*)?");
    }

    static boolean resource(String url) {
        URI uri=https(url);
        if (uri==null) return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        for (String parent:new String[]{"reddit.com","redditstatic.com","redditmedia.com","redd.it","redgifs.com"})
            if (host.equals(parent) || host.endsWith("."+parent)) return true;
        return false;
    }

    // Rebuild the public watch URL from the identifier. Discard trackers, fragments
    // and embed parameters. The downloader receives no Reddit session data.
    static String watch(String url) {
        URI uri=https(url);
        if (uri==null || !uri.getHost().toLowerCase(Locale.ROOT).matches("(?:www\\.)?redgifs\\.com")) return null;
        Matcher m=GIF.matcher(uri.getRawPath());
        return m.matches()?"https://www.redgifs.com/watch/"+m.group(1).toLowerCase(Locale.ROOT):null;
    }

    // All bitrate variants of a Reddit video share the same media ID. Use
    // the master playlist so a video-only MP4 can be paired with its audio.
    static String video(String url) { return video(url,null); }

    private static String video(String url,String post) {
        URI uri=https(url);
        if (uri==null) return null;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("v.redd.it")) {
            Matcher path=VIDEO.matcher(uri.getRawPath());
            return path.matches()?"https://v.redd.it/"+path.group(1):null;
        }
        if (!HOST.matcher(host).matches()) return null;
        Matcher player=PLAYER.matcher(uri.getRawPath());
        if (!player.matches() || (post!=null && !post.equalsIgnoreCase(player.group(1)))) return null;
        return "https://v.redd.it/"+player.group(2);
    }

    private static String source(String url,String post) {
        String watch=watch(url);
        return watch!=null ? watch : video(url,post);
    }

    static String parse(String original,String raw) throws Exception {
        if (raw==null || raw.length()>8192) throw new IllegalArgumentException("reddit");
        JSONObject response=new JSONObject(raw);
        String page=response.getString("page");
        String link=source(response.getString("url"),postId(page));
        if (!same(original,page) || postId(page)==null || !postId(page).equals(response.getString("id"))
                || link==null) throw new IllegalArgumentException("reddit");
        return link;
    }

    static String media(String page,Document doc) {
        String id=postId(page);
        if (id==null || doc.selectFirst("form[action*=over18], shreddit-age-gate, "
                +"shreddit-content-gate, shreddit-blurred-container, [aria-modal=true]")!=null) return null;
        Set<String> urls=new HashSet<>();
        String fullname="t3_"+id;
        for (Element post:doc.select("shreddit-post, .thing.link[data-fullname]")) {
            if (!fullname.equalsIgnoreCase(post.id()) && !fullname.equalsIgnoreCase(post.attr("data-fullname"))
                    && !fullname.equalsIgnoreCase(post.attr("post-id"))
                    && !id.equals(postId(post.absUrl("permalink")))) continue;
            if (post.hasAttr("hidden") || post.hasAttr("blurred") || post.hasAttr("nsfw") || post.hasClass("over18")
                    || post.hasAttr("spoiler") || post.hasAttr("promoted") || post.hasClass("promoted")) return null;
            for (String key:new String[]{"content-href","data-url","outbound-link"}) {
                String link=source(post.absUrl(key),id);
                if (link!=null) urls.add(link);
            }
            for (Element frame:post.select("iframe[src], shreddit-embed, video, "
                    +"video source[src], shreddit-player, shreddit-player-2")) {
                if (frame.closest("shreddit-post, .thing.link")!=post ||
                        frame.closest("shreddit-comment, [slot=comments], .comment, [hidden], "
                        +"shreddit-ad-post, .promoted, [promoted], [aria-hidden=true]")!=null) continue;
                for (String key:new String[]{"src","data-src","dash-url","hls-url","fallback-url"}) {
                    String link=source(frame.absUrl(key),id);
                    if (link!=null) urls.add(link);
                }
            }
        }
        // A public embed explicitly identifies both the post and its video.
        // A generic og:video URL without the post ID cannot establish ownership.
        if (urls.isEmpty() && doc.selectFirst("shreddit-post,[data-fullname],form input[type=password],dialog[open]")==null) {
            for (Element meta:doc.select("meta[property=og:video],meta[property=og:video:url],meta[name=twitter:player]")) {
                String url=meta.absUrl("content");
                if (https(url)!=null && PLAYER.matcher(URI.create(url).getRawPath()).matches()) {
                    String link=video(url,id);
                    if (link!=null) urls.add(link);
                }
            }
        }
        return urls.size()==1?urls.iterator().next():null;
    }

    static final class Target {
        final String page, media;
        Target(String page,String media) { this.page=page; this.media=media; }
    }

    interface Fetch { Connection.Response get(String url) throws IOException; }

    static Target resolve(String link,Fetch fetch) throws InterruptedException {
        if (!supported(link)) throw new IllegalArgumentException("reddit");
        String page=link;
        for (int i=0;i<4;i++) {
            if (Thread.interrupted()) throw new InterruptedException();
            try {
                Connection.Response response=fetch.get(page);
                if (response.statusCode()==200 && postId(page)!=null
                        && response.contentType()!=null && response.contentType().startsWith("text/html"))
                    return new Target(page,media(page,response.parse()));
                String location=response.header("Location");
                if (response.statusCode()/100!=3 || location==null) break;
                String next=URI.create(page).resolve(location).toString();
                if (!same(page,next)) break;
                page=next;
            } catch (IOException | IllegalArgumentException e) {
                break; // Preserve the existing extractor for ordinary Reddit posts.
            }
        }
        return new Target(page,null);
    }

    static Connection.Response read(String url) throws IOException {
        return Jsoup.connect(url).followRedirects(false).timeout(9000).ignoreHttpErrors(true)
                .ignoreContentType(true).maxBodySize(2*1024*1024).execute();
    }
}
