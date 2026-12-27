package com.shio.malemake;

import java.io.IOException;
import java.net.URI;
import java.util.*;

/** A watch page may point to a player shell and then to a different media host.
 * Read only explicit HTTPS embeds, with one shared request budget for the page. */
final class PlayerPages {
    static final int LIMIT=4;
    static final int DEPTH=2;
    interface Reader {
        DirectMedia.Probe read(String url,String referer) throws Exception;
    }

    // Sites with their own extractors should retain their original quality and audio choices.
    static boolean first(String url) {
        if (!WebVideo.pageAllowed(url)) return false;
        URI uri=URI.create(url);
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if (host.matches("(?:.*\\.)?(?:youtube\\.com|youtu\\.be|tiktok\\.com|facebook\\.com|fb\\.watch|"
                +"instagram\\.com|x\\.com|twitter\\.com|vimeo\\.com|reddit\\.com|redd\\.it|redgifs\\.com|"
                +"twitch\\.tv|bilibili\\.tv|bilibili\\.com|b23\\.tv|dailymotion\\.com|archive\\.org)")) return false;
        return uri.getRawPath().matches("(?i).*/(?:watch|play|embed|player|video|episode|anime|episodes|stream)(?:[./_-].*)?");
    }

    static DirectMedia.Probe inspect(String url) throws Exception {
        DirectMedia.Probe probe=DirectMedia.probe(url,null,true);
        if (probe.page!=null) expand(probe.page,(frame,origin)->DirectMedia.probe(frame,origin,true));
        return probe;
    }

    static void expand(WebVideo root,Reader reader) throws Exception {
        new PlayerPages(root,reader).walk(root,0);
    }

    private final WebVideo root;
    private final Reader reader;
    private final Set<String> visited=new HashSet<>();
    private final long start=System.nanoTime();
    private int requests;

    private PlayerPages(WebVideo root,Reader reader) {
        this.root=root;
        this.reader=reader;
        visited.add(key(root.page));
    }

    private static String key(String page) {
        URI uri=URI.create(page);
        return uri.getHost().toLowerCase(Locale.ROOT)+uri.getRawPath().replaceFirst("/$","")
                +(uri.getRawQuery()==null?"":"?"+uri.getRawQuery());
    }

    private void walk(WebVideo page,int depth) throws Exception {
        if (depth>=DEPTH) return;
        for (String frame:page.frames) {
            if (Thread.interrupted()) throw new InterruptedException();
            if (requests>=LIMIT || root.count()>=WebVideo.MAX_CHOICES || System.nanoTime()-start>14_000_000_000L) return;
            if (!WebVideo.pageAllowed(frame) || !visited.add(key(frame))) continue;
            requests++;
            DirectMedia.Probe result;
            try {
                result=reader.read(frame,DirectMedia.origin(page.page));
            } catch (RangeDownload.RateLimited stop) {
                throw stop;
            } catch (IOException | IllegalArgumentException unavailable) {
                continue; // A missing secondary player should not hide a working one.
            }
            if (result.clip!=null) {
                Clip c=result.clip;
                root.include(new WebVideo.Source(page.page,c.link,c.title,c));
            } else if (result.stream!=null) {
                root.include(new WebVideo.Source(page.page,result.stream,"",null));
            } else {
                WebVideo child=result.page;
                if (!WebVideo.pageAllowed(child.page)) continue;
                if (!key(child.page).equals(key(frame)) && !visited.add(key(child.page))) continue;
                for (int i=0;i<child.count();i++) {
                    WebVideo.Source source=child.source(i);
                    if (!visited.contains(key(source.url))) root.include(source);
                }
                walk(child,depth+1);
            }
        }
    }
}
