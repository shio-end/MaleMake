package com.shio.malemake;

import org.json.JSONObject;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolve only the media attached to the requested post, never the feed or replies. */
final class Reddit {
    private static final Pattern HOST=Pattern.compile("(?:(?:www|m|old|new|np|sh)\\.)?reddit\\.com");
    private static final Pattern POST=Pattern.compile(
            "/(?:(?:r|user)/[A-Za-z0-9_-]{1,32}/)?comments/([a-zA-Z0-9]{3,14})(?:/[^/]*){0,2}/?");
    private static final Pattern SHARE=Pattern.compile("/(?:r/([a-zA-Z0-9_]{1,32})/)?s/([a-zA-Z0-9_-]{4,64})/?");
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
        return m.matches()?m.group(1).toLowerCase(Locale.ROOT):null;
    }

    private static Matcher share(String url) {
        URI uri=https(url);
        if (uri==null || !HOST.matcher(uri.getHost().toLowerCase(Locale.ROOT)).matches()) return null;
        Matcher m=SHARE.matcher(uri.getRawPath());
        return m.matches()?m:null;
    }

    static boolean supported(String url) { return postId(url)!=null || share(url)!=null; }

    static boolean same(String original,String actual) {
        String id=postId(original);
        if (id!=null) return id.equals(postId(actual));
        Matcher source=share(original);
        if (source==null) return false;
        Matcher other=share(actual);
        if (other!=null) return source.group(2).equals(other.group(2))
                && (source.group(1)==null ? other.group(1)==null : source.group(1).equalsIgnoreCase(other.group(1)));
        return postId(actual)!=null && (source.group(1)==null ||
                URI.create(actual).getRawPath().toLowerCase(Locale.ROOT)
                        .startsWith("/r/"+source.group(1).toLowerCase(Locale.ROOT)+"/comments/"));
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

    static String parse(String original,String raw) throws Exception {
        if (raw==null || raw.length()>8192) throw new IllegalArgumentException("reddit");
        JSONObject response=new JSONObject(raw);
        String page=response.getString("page");
        String link=watch(response.getString("url"));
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
            if (post.hasAttr("hidden") || post.hasAttr("blurred") || post.hasAttr("nsfw")
                    || post.hasAttr("spoiler") || post.hasAttr("promoted") || post.hasClass("promoted")) return null;
            for (String key:new String[]{"content-href","data-url","outbound-link"}) {
                String link=watch(post.absUrl(key));
                if (link!=null) urls.add(link);
            }
            for (Element frame:post.select("iframe[src], shreddit-embed[src]")) {
                if (frame.closest("shreddit-post, .thing.link")!=post ||
                        frame.closest("shreddit-comment, [slot=comments], .comment, [hidden], "
                        +"shreddit-ad-post, .promoted, [promoted], [aria-hidden=true]")!=null) continue;
                String link=watch(frame.absUrl("src"));
                if (link!=null) urls.add(link);
            }
        }
        return urls.size()==1?urls.iterator().next():null;
    }

    static final class Target {
        final String page, watch;
        Target(String page,String watch) { this.page=page; this.watch=watch; }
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
