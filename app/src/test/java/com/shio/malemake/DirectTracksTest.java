package com.shio.malemake;

import java.util.List;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DirectTracksTest {
    static final String ROOT="https://v.redd.it/example12345";
    static final String POST=ROOT+"/DASHPlaylist.mpd";
    static final String BILI="https://www.bilibili.tv/th/video/123456";
    static final String CDN="https://upos-test.bilivideo.com/media/";
    static JSONObject track(String file,String id,boolean audio) throws JSONException {
        return new JSONObject().put("format_id",id).put("url",file).put("protocol","https")
            .put("ext",audio?"m4a":"mp4").put(audio?"vcodec":"acodec","none")
            .put("http_headers",new JSONObject().put("Cookie","discard"));
    }
    @Test public void selectedBiliPairUsesReceivedUrlsAndTrustedOptionsOnly() throws Exception {
        JSONObject audio=track(CDN+"audio.m4s?token=aa","3",true).put("ext","m4s");
        JSONObject hd=track(CDN+"video.m4s?token=bb","2",false).put("height",1080).put("ext","m4s");
        JSONObject sd=track(CDN+"small.mp4","1",false).put("height",480);
        Clip clip=BiliStreams.inspect(BILI,new JSONObject().put("formats",new JSONArray().put(audio).put(hd).put(sd)));
        assertEquals(List.of("1+3","2+3"),clip.selectors);
        assertFalse(clip.view.toString().contains("token="));
        JSONObject pair=DirectTracks.manifest(BILI,clip.pairs.get(1),clip.selectors.get(1));
        JSONArray formats=pair.getJSONArray("formats");
        assertEquals(2,formats.length());
        assertEquals(hd.getString("url"),formats.getJSONObject(0).getString("url"));
        assertEquals(audio.getString("url"),formats.getJSONObject(1).getString("url"));
        assertEquals("https://www.bilibili.tv/",formats.getJSONObject(0).getJSONObject("http_headers").getString("Referer"));
        assertFalse(pair.toString().contains("Cookie"));
        assertFalse(pair.toString().contains("small"));
    }

    @Test public void redditTracksMustBelongToTheSameVideo() throws Exception {
        JSONObject video=track(ROOT+"/DASH_720.mp4","1",false), audio=track(ROOT+"/DASH_AUDIO_128.mp4","7",true);
        String pair=DirectTracks.pair(POST,video,audio);
        assertNotNull(pair);
        assertEquals(2,DirectTracks.manifest(POST,pair,"1+7").getJSONArray("formats").length());
        assertNull(DirectTracks.pair(POST,video,audio.put("url","https://v.redd.it/other12345/DASH_AUDIO_128.mp4")));
        assertThrows(IllegalArgumentException.class,()->DirectTracks.manifest(BILI,pair,"1+7"));
        assertThrows(IllegalArgumentException.class,()->DirectTracks.manifest(POST,pair,"1+1"));
    }

    @Test public void adaptiveAndUntrustedTracksKeepRegularExtractor() throws Exception {
        JSONObject video=track(CDN+"video.m4s","1",false), audio=track(CDN+"audio.m4s","3",true);
        for (JSONObject bad:List.of(track("https://bilivideo.com.other.org/v.m4s","1",false),
                track(CDN+"fake.m3u8","1",false),track(CDN+"v.m4s","1",false).put("has_drm",true),
                track(CDN+"v.m4s","1",false).put("fragments",new JSONArray()),
                track(CDN+"v.m4s","1",false).put("protocol","http_dash_segments")))
            assertNull(DirectTracks.pair(BILI,bad,audio));
        assertNull(DirectTracks.pair(BILI,video,null));
        assertNull(DirectTracks.pair(POST,video,audio));
    }
}
