package com.shio.malemake;

import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Public BiliBili International share URLs. Only a chosen episode reaches the extractor. */
final class Bili {
    private static final Pattern PATH = Pattern.compile(
        "/(?:[a-zA-Z]{2}/)?(play|media|video)/([0-9]{1,24})(?:/([0-9]{1,24}))?/?");
    private static final Set<String> HOSTS = new HashSet<>(java.util.Arrays.asList("bilibili.tv","www.bilibili.tv",
            "m.bilibili.tv","biliintl.com","www.biliintl.com"));

    interface Redirect { String location(String url) throws Exception; }

    static String redirect(String url) throws Exception {
        Connection.Response response=Jsoup.connect(url).followRedirects(false).ignoreContentType(true)
                .maxBodySize(16384).timeout(12000).execute();
        if (response.statusCode()/100!=3) throw new IllegalArgumentException("bili");
        return response.header("Location");
    }

    private static Matcher path(String address) {
        if (!Clip.web(address)) return null;
        URI uri=URI.create(address);
        if (uri.getPort()!=-1 || !HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))) return null;
        Matcher m=PATH.matcher(uri.getRawPath());
        if (!m.matches() || (m.group(3)!=null && !m.group(1).equals("play"))) return null;
        return m;
    }

    static String resolve(String link, Redirect redirect) throws Exception {
        URI uri=URI.create(link);
        boolean shortUrl="bili.im".equalsIgnoreCase(uri.getHost());
        if (shortUrl) {
            if (!Clip.web(link) || uri.getPort()!=-1 || !uri.getRawPath().matches("/[a-zA-Z0-9_-]{1,96}/?"))
                throw new IllegalArgumentException("bili");
            link=redirect.location(link);
        }
        if (path(link)==null) {
            if (shortUrl) throw new IllegalArgumentException("bili");
            return link;
        }
        return "https://www.bilibili.tv"+URI.create(link).getRawPath().replace("/media/","/play/").replaceFirst("/$","");
    }

    static String videoKey(String link) {
        Matcher m=path(link);
        if (m==null) return null;
        if ("video".equals(m.group(1))) return "video/"+m.group(2);
        return m.group(3)==null ? null : "play/"+m.group(2)+"/"+m.group(3);
    }

    static boolean series(String link) {
        Matcher m=path(link);
        return m!=null && !m.group(1).equals("video") && m.group(3)==null;
    }

    static JSONObject episodes(String link, Document doc) throws Exception {
        Matcher series=path(link);
        if (series==null || !series(link)) throw new IllegalArgumentException("bili");
        Set<String> ids=new HashSet<>();
        JSONArray list=new JSONArray();
        for (Element item:doc.select(".ep-list a[href], a.ep-item[href]")) {
            String url=item.absUrl("href");
            Matcher ep=path(url);
            if (ep==null || ep.group(3)==null || !series.group(2).equals(ep.group(2))
                    || !ids.add(ep.group(3))) continue;
            String label=item.text().trim();
            if (label.isEmpty()) label=ep.group(3);
            String name=item.attr("title").trim();
            if (!name.isEmpty() && !name.equals(label)) label+=" · "+name;
            String address="https://www.bilibili.tv"+URI.create(url).getRawPath();
            list.put(new JSONObject().put("label",label).put("url",address)
                    .put("active",item.hasClass("ep-item--active")));
            if (list.length()>=1000) break;
        }
        if (list.length()==0) throw new IllegalArgumentException("biliepisode");
        Element title=doc.selectFirst("meta[property=og:title]");
        String name=title==null?doc.title():title.attr("content");
        return new JSONObject().put("title",name.replaceFirst("(?i) *[|] *bilibili$","")).put("items",list);
    }
}
