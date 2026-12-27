package com.shio.malemake;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolve only the public Main player. Never evaluate website code or scan for arbitrary media links. */
final class Fairy {
    private static final String SITE = "https://fairyanime.net";
    private static final String PLAYER = "https://streaming.tonytonychopper.com/";
    private static final String MEDIA = "https://anime.tonytonychopper.net/";
    private static final String ID = "[A-Za-z0-9_-]{1,96}";
    private static final Pattern WATCH = Pattern.compile("/watch/(" + ID + ")/?");
    private static final Pattern MAIN = Pattern.compile(
        "function\\s+switch_play\\s*\\(v\\)\\s*\\{\\s*if\\s*\\(v\\s*==\\s*0\\)\\s*\\{\\s*"
        + "var\\s+url\\s*=\\s*webmainapp\\s*\\+\\s*['\"]playback/f/(" + ID + ")/['\"];?\\s*"
        + "\\}\\s*else\\s*\\{\\s*var\\s+url\\s*=\\s*webmainapp\\s*\\+\\s*['\"]playback/v/\\1/['\"]");
    private static final Pattern EMBED = Pattern.compile(Pattern.quote(MEDIA) + "v2/(" + ID + ")/?");
    private static final Pattern MASTER = Pattern.compile(Pattern.quote(MEDIA) + "file2/(" + ID + ")/");
    private static final Pattern RESOLUTION = Pattern.compile("\\bRESOLUTION=(\\d{2,4})x(\\d{2,4})\\b");
    private static final Pattern SEGMENT = Pattern.compile(
        "(https://fa-new\\d{1,4}-[a-z]\\.top/v\\d+/segment/[a-zA-Z0-9_-]{8,96}/(\\d{2,4})p/\\2p)\\d+\\.(?:webp|ts)");
    private static final Pattern LENGTH = Pattern.compile("#EXTINF:(\\d{1,4}(?:\\.\\d{1,10})?),.*");

    interface Pages { String get(String url) throws Exception; }

    static String read(String url) throws Exception {
        if (Thread.interrupted()) throw new InterruptedException();
        return Jsoup.connect(url).followRedirects(false).ignoreContentType(true)
                .header("Accept","*/*").timeout(15000).maxBodySize(2*1024*1024).execute().body();
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("fairy");
    }

    static String episode(String link) {
        if (!Clip.web(link)) return null;
        URI uri = URI.create(link);
        if (!"fairyanime.net".equalsIgnoreCase(uri.getHost())) return null;
        Matcher watch = WATCH.matcher(uri.getRawPath());
        if (!watch.matches() || uri.getPort()!=-1) throw new IllegalArgumentException("single");
        return watch.group(1);
    }

    static boolean master(String url) { return MASTER.matcher(url).matches(); }

    static Clip inspect(String id, Pages pages) throws Exception {
        require(id.matches(ID));
        String watch = SITE + "/watch/" + id + "/";
        Document page = Jsoup.parse(pages.get(watch),watch);
        String script = SITE + "/base/" + id + "/";
        require(page.selectFirst("#main #video_player")!=null &&
                page.select("script[src]").stream().anyMatch(s -> script.equals(s.absUrl("src"))));
        String config = pages.get(script);
        Matcher main = MAIN.matcher(config);
        require(config.contains(PLAYER) && main.find());
        String playback = PLAYER + "playback/v/" + main.group(1) + "/";
        require(!main.find());
        Document player = Jsoup.parse(pages.get(playback), playback);
        var frames = player.select("div.embed-responsive > iframe.embed-responsive-item[src]");
        require(frames.size()==1);
        Matcher embed = EMBED.matcher(frames.get(0).absUrl("src"));
        require(embed.matches());
        String video = embed.group(1);
        String master = MEDIA+"file2/"+video+"/";
        String name = meta(page,"og:title");
        String poster = meta(page,"og:image");
        JSONObject info = manifest(master,pages,null);
        info.put("title",name.isEmpty() ? page.title() : name);
        if (poster.startsWith(SITE+"/uploads/")) info.put("thumbnail",poster);
        Clip clip = new Clip(master,info);
        clip.view.put("host","FairyAnime").put("source","fairy");
        return clip;
    }

    private static String meta(Document page, String key) {
        Element e = page.selectFirst("meta[property="+key+"]");
        return e==null ? "" : e.attr("content").trim();
    }

    private static String[] lines(String text) {
        if (text.contains("#EXT-X-KEY") || text.contains("#EXT-X-SESSION-KEY"))
            throw new IllegalArgumentException("drm");
        String[] lines = text.trim().split("\\r?\\n");
        require(lines.length>1 && lines[0].equals("#EXTM3U"));
        return lines;
    }

    // Recheck the selected playlist at save time. Only pass app-created metadata to yt-dlp.
    static JSONObject manifest(String url, Pages pages, String selected) throws Exception {
        Matcher match = MASTER.matcher(url);
        require(match.matches());
        String video = match.group(1);
        String[] master = lines(pages.get(url));
        JSONArray formats = new JSONArray();
        double duration = 0;
        for (int i=1; i<master.length; i++) {
            if (!master[i].startsWith("#EXT-X-STREAM-INF:")) continue;
            Matcher dimensions = RESOLUTION.matcher(master[i]);
            require(dimensions.find() && ++i<master.length);
            String height = dimensions.group(2);
            String variant = MEDIA+"quality2/"+video+"/"+height+"/";
            require(variant.equals(master[i].trim()));
            if (selected!=null && !selected.equals(height)) continue;
            require(formats.length()<8);
            String list = pages.get(variant);
            double seconds = duration(list,height);
            require(duration==0 || Math.abs(seconds-duration)<10);
            duration = seconds;
            JSONObject format = new JSONObject().put("format_id",height).put("height",Integer.parseInt(height))
                    .put("width",Integer.parseInt(dimensions.group(1))).put("url",variant)
                    .put("protocol","m3u8_native").put("ext","mp4");
            if (selected!=null) format.put("hls_media_playlist_data",list);
            formats.put(format);
        }
        require(formats.length()>0 && (selected==null || formats.length()==1));
        return new JSONObject().put("id",video).put("title","FairyAnime").put("duration",(long)duration)
                .put("formats",formats);
    }

    static double duration(String playlist, String height) {
        String[] lines = lines(playlist);
        require(lines[lines.length-1].equals("#EXT-X-ENDLIST"));
        double total = 0;
        String prefix = null;
        for (int i=1; i<lines.length-1; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#EXT-X-VERSION:") || line.startsWith("#EXT-X-TARGETDURATION:")
                    || line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) continue;
            Matcher length = LENGTH.matcher(line);
            require(length.matches() && ++i<lines.length);
            Matcher segment = SEGMENT.matcher(lines[i].trim());
            require(segment.matches() && segment.group(2).equals(height));
            if (prefix==null) prefix = segment.group(1);
            require(prefix.equals(segment.group(1)));
            total += Double.parseDouble(length.group(1));
        }
        require(total>0);
        return total;
    }
}
