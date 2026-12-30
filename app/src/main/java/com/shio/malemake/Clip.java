package com.shio.malemake;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Only data needed by the local view leaves the engine. Format selectors stay native. */
final class Clip {
    final String link, title;
    final JSONObject view;
    // Kept in memory for the native service only. Never part of view.
    String biliResult;
    String referer;
    final List<String> pairs = new ArrayList<>();
    final List<String> direct = new ArrayList<>();
    final List<String> selectors = new ArrayList<>();

    static String firstLink(String text) {
        Matcher m = Pattern.compile("https://[^\\s<>\"“”]+", Pattern.CASE_INSENSITIVE).matcher(text);
        String candidate;
        if (m.find()) candidate=m.group();
        else {
            String plain=text.trim();
            if (!plain.matches("(?i)(?:http://)?[a-z0-9.-]+[.][a-z]{2,}/[^\\s<>]+")) return "";
            candidate="https://"+plain.replaceFirst("(?i)^http://","");
        }
        String value = candidate.replaceFirst("[.,!。]+$", "");
        if (value.endsWith(")") && !value.contains("(")) value = value.substring(0, value.length()-1);
        return web(value) ? "https://"+value.substring(8) : "";
    }

    static boolean web(String value) {
        if (value==null) return false;
        try {
            URI uri = URI.create(value);
            return value.length() <= 8192 && "https".equalsIgnoreCase(uri.getScheme())
                && uri.getHost() != null && uri.getRawUserInfo() == null && !value.contains("\\");
        } catch (IllegalArgumentException bad) { return false; }
    }

    static boolean landing(String link) {
        URI uri = URI.create(link);
        String host = uri.getHost().toLowerCase(Locale.ROOT).replaceFirst("^(www|m)\\.", "");
        return Arrays.asList("youtube.com","tiktok.com","bilibili.tv","reddit.com","xvideos.com",
                "pornhub.org","pornhub.com","anifume.com","alpha-hen.com","aki-h.com").contains(host)
            && uri.getPath().matches("(?i)/?([a-z]{2}(-[a-z]{2})?/?)?");
    }

    static String safeName(String title) {
        String s = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}\\p{Cf}]", "_")
                .replaceFirst("^[. ]+", "").trim();
        if (s.isEmpty()) return "MaleMake";
        return s.substring(0, s.offsetByCodePoints(0, Math.min(60,s.codePointCount(0,s.length()))));
    }

    private static boolean usable(JSONObject f) {
        return !f.optBoolean("has_drm") && !"maybe".equals(f.optString("has_drm"))
            && f.optString("format_id").matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,99}")
            && web(f.optString("url")) && !AdBlock.ad(f.optString("url"))
            && f.optString("protocol").matches("https|m3u8(_native)?|http_dash_segments|dash");
    }

    private static long size(JSONObject f) {
        return f.optLong("filesize", f.optLong("filesize_approx", 0));
    }

    Clip(String link, JSONObject data) throws JSONException {
        this.link = link;
        if (data.optBoolean("has_drm")) throw new IllegalArgumentException("drm");
        if (data.has("entries") || data.optBoolean("is_live")) throw new IllegalArgumentException("single");
        String name = data.optString("title", "").trim();
        title = name.isEmpty() ? URI.create(link).getHost() : name;
        JSONArray formats = data.optJSONArray("formats");
        if (formats == null) formats = new JSONArray().put(data);
        // yt-dlp orders formats worst to best. Prefer an MP4 at each resolution.
        Map<Integer, JSONObject> choices = new TreeMap<>();
        Map<String, JSONObject> audio = new HashMap<>();
        String preview = "";
        for (int i=0; i<formats.length(); i++) {
            JSONObject f = formats.getJSONObject(i);
            if (!usable(f)) continue;
            String ext = f.optString("ext");
            if ("none".equals(f.optString("vcodec"))) {
                if (!"none".equals(f.optString("acodec"))) audio.put(ext, f);
                continue;
            }
            if (!ext.matches("mp4|webm|mkv|mov|m4v")) continue;
            int height = f.optInt("height",0);
            if (height > 0 && f.optInt("width",0) > 0) height = Math.min(height, f.optInt("width"));
            JSONObject prev = choices.get(height);
            if (prev == null || !"mp4".equals(prev.optString("ext")) || "mp4".equals(ext))
                choices.put(height,f);
            if ("https".equals(f.optString("protocol")) && "mp4".equals(ext)
                && !"none".equals(f.optString("acodec")) && (preview.isEmpty() || height <= 720))
                preview = f.optString("url");
        }
        JSONArray quality = new JSONArray();
        for (Map.Entry<Integer,JSONObject> item : choices.entrySet()) {
            JSONObject f = item.getValue();
            String ext = f.getString("ext");
            String selector = f.getString("format_id");
            long bytes = size(f);
            boolean estimate = f.isNull("filesize");
            boolean muted = "none".equals(f.optString("acodec"));
            String pair=null;
            if (muted && !audio.isEmpty()) {
                JSONObject track = audio.get(ext.equals("mp4") ? "m4a" : ext);
                if (track==null && ext.equals("mp4")) track=audio.get("mp4");
                if (track == null) {
                    track = audio.values().iterator().next();
                    ext = "mkv";
                }
                selector += "+" + track.getString("format_id");
                pair=DirectTracks.pair(link,f,track);
                bytes = bytes > 0 && size(track)>0 ? bytes + size(track) : 0;
                estimate = true;
                muted = false;
            }
            pairs.add(pair);
            selectors.add(selector);
            // Keep the selected download URL separate from the optional preview.
            boolean mp4=ext.equals("mp4") && "https".equals(f.optString("protocol"))
                    && !selector.contains("+") && f.isNull("fragments") && f.isNull("manifest_url")
                    && (estimate || bytes>=RangeDownload.MIN_SIZE);
            direct.add(mp4 ? f.getString("url") : null);
            quality.put(new JSONObject().put("height",item.getKey()).put("ext",ext)
                    .put("size",bytes).put("estimate",estimate).put("muted",muted).put("paired",pair!=null));
        }
        if (selectors.isEmpty()) throw new IllegalArgumentException("unavailable");
        String cover = data.optString("thumbnail");
        view = new JSONObject().put("title",title).put("host", URI.create(link).getHost())
            .put("quality",quality).put("duration",data.optLong("duration",0))
            .put("preview",preview).put("cover",web(cover) ? cover : "");
    }
}
