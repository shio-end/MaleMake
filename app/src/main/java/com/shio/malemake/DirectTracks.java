package com.shio.malemake;

import java.net.URI;
import org.json.*;

/** One pair of public, complete ISO media files already selected by the extractor.
 * Carry only URLs internally. Rebuild the download options from trusted constants. */
final class DirectTracks {
    private static boolean accepted(String page,String url,boolean audio) {
        if (!WebVideo.remote(url)) return false;
        if (Bili.videoKey(page)!=null) return BiliStreams.media(url);
        String root=Reddit.video(page);
        if (root==null || !page.equals(root+"/DASHPlaylist.mpd")) return false;
        URI uri=URI.create(url);
        String path=uri.getRawPath();
        return "v.redd.it".equalsIgnoreCase(uri.getHost()) && uri.getRawFragment()==null
            && path.startsWith(URI.create(root).getRawPath()+"/")
            && path.substring(URI.create(root).getRawPath().length()).matches(audio
                ? "/DASH_AUDIO(?:_[0-9]+)?(?:\\.mp4)?" : "/DASH_[0-9]+(?:_[0-9]+)?(?:_[KM]|\\.mp4)");
    }

    private static String link(String page,JSONObject track,boolean audio) {
        if (track==null || !"https".equals(track.optString("protocol"))
                || !track.isNull("fragments") || track.optBoolean("has_drm")
                || "maybe".equals(track.optString("has_drm"))
                || !track.optString("ext").matches(audio?"m4a|mp4":"mp4")
                || !"none".equals(track.optString(audio?"vcodec":"acodec"))
                || "none".equals(track.optString(audio?"acodec":"vcodec"))) return null;
        String url=track.optString("url");
        return accepted(page,url,audio)?url:null;
    }

    static String pair(String page,JSONObject video,JSONObject audio) {
        if (audio==null || (Bili.videoKey(page)==null && Reddit.video(page)==null)) return null;
        String v=link(page,video,false), a=link(page,audio,true);
        if (v==null || a==null || v.equals(a)) return null;
        return new JSONArray().put(v).put(a).toString();
    }

    static JSONObject manifest(String page,String pair,String selected) throws JSONException {
        if (pair==null || pair.length()>SiteVideo.MAX_RESULT || !selected.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}\\+[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))
            throw new IllegalArgumentException("tracks");
        String[] ids=selected.split("\\+");
        JSONArray urls=new JSONArray(pair), formats=new JSONArray();
        if (ids[0].equals(ids[1]) || urls.length()!=2 || urls.getString(0).equals(urls.getString(1)))
            throw new IllegalArgumentException("tracks");
        boolean bili=Bili.videoKey(page)!=null;
        for (int i=0;i<2;i++) {
            String url=urls.getString(i);
            if (!accepted(page,url,i==1)) throw new IllegalArgumentException("tracks");
            JSONObject track=new JSONObject().put("format_id",ids[i]).put("url",url).put("protocol","https")
                    .put("ext",i==0?"mp4":"m4a").put(i==0?"acodec":"vcodec","none");
            if (bili) track.put("http_headers",new JSONObject().put("Referer","https://www.bilibili.tv/"));
            formats.put(track);
        }
        return new JSONObject().put("id","selected").put("title",bili?"BiliBili":"Reddit").put("formats",formats);
    }
}
