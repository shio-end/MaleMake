package com.shio.malemake;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the primary public embed. No script execution, account cookies, ads or fallback mirrors. */
final class Aki {
    private static final Pattern WATCH = Pattern.compile("/watch/([A-Za-z0-9_-]{1,100})/?");
    private static final Pattern PLAYER = Pattern.compile(
            "window\\.displayvideo\\(\\s*0\\s*,\\s*([0-9]{1,12})\\s*\\)");
    private static final Pattern DRIVE = Pattern.compile(
            "https://drive\\.google\\.com/file/d/[a-zA-Z0-9_-]{10,128}/(?:view|preview)");

    static String episode(String link) {
        if (!Clip.web(link)) return null;
        URI uri = URI.create(link);
        if (uri.getPort() != -1 || !"aki-h.com".equalsIgnoreCase(uri.getHost())) return null;
        Matcher m = WATCH.matcher(uri.getRawPath());
        return m.matches() ? m.group(1) : null;
    }

    interface Pages { Document get(String url) throws Exception; }

    static Document read(String url) throws Exception {
        if (Thread.interrupted()) throw new InterruptedException();
        return Jsoup.connect(url).followRedirects(false).timeout(12000)
                .maxBodySize(1024 * 1024).get();
    }

    private static String embed(JSONObject data) throws JSONException {
        JSONObject source = data.getJSONObject("source");
        if (!"iframe".equals(source.getString("type"))) throw new IllegalArgumentException("aki");
        return source.getString("url");
    }

    static String resolve(String id, Pages pages) throws Exception {
        if (!id.matches("[A-Za-z0-9_-]{1,100}")) throw new IllegalArgumentException("aki");
        Document watch = pages.get("https://aki-h.com/watch/"+id+"/");
        Matcher player = PLAYER.matcher(watch.select("script:not([src])").stream()
                .map(Element::data).collect(java.util.stream.Collectors.joining("\n")));
        if (!player.find()) throw new IllegalArgumentException("aki");
        String number = player.group(1);
        Document page = pages.get("https://aki-h.com/video/"+number+"/");
        String url = null;
        for (Element script : page.select("script:not([src])")) {
            String js = script.data().trim();
            if (!js.startsWith("window.VIDEO_APP")) continue;
            Object value = new JSONTokener(js.substring(js.indexOf('=')+1)).nextValue();
            if (value instanceof JSONObject config && id.equals(config.optString("iden"))) {
                url = embed(config);
                break;
            }
        }
        if (!("https://v.aki-h.com/v2/"+number).equals(url)) throw new IllegalArgumentException("aki");
        Element play = pages.get(url).selectFirst("a#play[href]");
        if (play == null || !("/e/"+id).equals(play.attr("href"))) throw new IllegalArgumentException("aki");
        Element boot = pages.get("https://v.aki-h.com/e/"+id).selectFirst("script#boot[type=application/json]");
        if (boot == null) throw new IllegalArgumentException("aki");
        JSONObject config = new JSONObject(boot.data());
        if (!id.equals(config.optString("id"))) throw new IllegalArgumentException("aki");
        String drive = embed(config);
        if (!DRIVE.matcher(drive).matches()) throw new IllegalArgumentException("aki");
        return drive;
    }

    static long checkFile(String address) throws IOException {
        if (!Clip.web(address) || !"drive.usercontent.google.com".equals(URI.create(address).getRawAuthority())
                || !"/download".equals(URI.create(address).getRawPath()))
            throw new IllegalArgumentException("aki");
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("Range","bytes=0-31");
            conn.setRequestProperty("Accept-Encoding","identity");
            int status = conn.getResponseCode();
            if (status != 206 && status != 200) throw new IOException("HTTP "+status);
            try (DataInputStream in = new DataInputStream(conn.getInputStream())) {
                in.readInt();
                if (in.readInt() != 0x66747970) throw new IllegalArgumentException("aki");
            }
            if (status == 200) return Math.max(0,conn.getContentLengthLong());
            String range = conn.getHeaderField("Content-Range");
            return range != null && range.matches("bytes 0-[0-9]+/[0-9]{1,18}") ?
                    Long.parseLong(range.substring(range.indexOf('/')+1)) : 0;
        } finally { conn.disconnect(); }
    }

    static Clip original(String drive, JSONObject data) throws Exception {
        JSONArray all = data.getJSONArray("formats");
        for (int i=0; i<all.length(); i++) {
            JSONObject f = all.getJSONObject(i);
            if (!"source".equals(f.optString("format_id")) || !"mp4".equals(f.optString("ext"))
                    || f.optBoolean("has_drm") || data.optBoolean("has_drm")) continue;
            long length = checkFile(f.getString("url"));
            if (length>0) f.put("filesize",length);
            data.put("formats",new JSONArray().put(f));
            Clip result = new Clip(drive,data);
            result.view.put("host","Aki-H · Google Drive");
            return result;
        }
        throw new IllegalArgumentException("aki");
    }
}
