package com.shio.malemake;

import java.util.List;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BiliStreamsTest {
    static final String PAGE="https://www.bilibili.tv/th/play/123456/789123";
    static final String CDN="https://upos-test.bilivideo.com/video/";
    private JSONObject track(int height) throws JSONException {
        return new JSONObject().put("url",CDN+height+".m4s?expires=123")
                .put("width",height*16/9).put("height",height).put("protected",false).put("size",height+100);
    }
    private JSONObject result(int... heights) throws JSONException {
        JSONArray formats=new JSONArray();
        for (int height:heights) formats.put(track(height));
        return new JSONObject().put("page",PAGE).put("played",true).put("protected",false)
                .put("title","Example").put("hasAudio",true).put("audio",track(0)).put("videos",formats);
    }

    @Test public void pageValidation() {
        assertTrue(BiliStreams.same(PAGE,PAGE.replace("/th/","/en/")+"?share=x"));
        assertFalse(BiliStreams.same(PAGE,PAGE.replace("789123","789124")));
        assertFalse(BiliStreams.same(PAGE,PAGE.replace("123456","789000")));
        assertFalse(BiliStreams.same(PAGE,"https://www.bilibili.tv/video/789123"));
        assertFalse(BiliStreams.same(PAGE,"https://www.bilibili.tv/th/play/123456"));
        assertFalse(BiliStreams.same(PAGE,PAGE.replace(".tv",".tv.example.org")));
        assertTrue(BiliStreams.login("https://www.bilibili.tv/th/login?to=abc"));
        assertFalse(BiliStreams.login(PAGE));
        assertTrue(BiliStreams.resource("https://api.bilibili.tv/intl/gateway/web/playurl"));
        assertFalse(BiliStreams.resource("https://bilivideo.com.example.org/clip.m4s"));
    }

    @Test public void noUpscalingOrArbitrary1080pCeiling() throws Exception {
        Clip sd=BiliStreams.parse(PAGE,result(480,360,480).toString());
        assertEquals(List.of("bili-v360+bili-a","bili-v480+bili-a"),sd.selectors);
        Clip hd=BiliStreams.parse(PAGE,result(1080,720,480,2160,1440).toString());
        assertEquals(List.of("bili-v480+bili-a","bili-v720+bili-a","bili-v1080+bili-a",
                "bili-v1440+bili-a","bili-v2160+bili-a"),hd.selectors);
        assertTrue(hd.view.getBoolean("fromPlayer"));
        assertFalse(hd.view.toString().contains("expires="));
        assertFalse(hd.view.getJSONArray("quality").getJSONObject(2).getBoolean("muted"));
        assertNull(hd.direct.get(2));
    }

    @Test public void selectedPairIsPinnedAndUntrustedOptionsAreDropped() throws Exception {
        JSONObject data=result(480,720,1080).put("http_headers",new JSONObject().put("Unexpected","secret"));
        JSONArray formats=BiliStreams.manifest(PAGE,data.toString(),"bili-v1080+bili-a").getJSONArray("formats");
        assertEquals(2,formats.length());
        assertEquals(CDN+"1080.m4s?expires=123",formats.getJSONObject(0).getString("url"));
        assertEquals("m4a",formats.getJSONObject(1).getString("ext"));
        assertEquals("none",formats.getJSONObject(1).getString("vcodec"));
        assertFalse(formats.toString().contains("secret"));
        assertThrows(IllegalArgumentException.class,()->BiliStreams.manifest(PAGE,data.toString(),"bili-v2160+bili-a"));
        assertThrows(IllegalArgumentException.class,()->BiliStreams.manifest(PAGE,data.toString(),"bili-v1080"));
        Clip silent=BiliStreams.parse(PAGE,result(720).put("hasAudio",false).put("audio",JSONObject.NULL).toString());
        assertEquals(List.of("bili-v720"),silent.selectors);
        assertTrue(silent.view.getJSONArray("quality").getJSONObject(0).getBoolean("muted"));
    }

    @Test public void excludeUnavailableAndProtectedFiles() throws Exception {
        JSONObject data=result(480);
        JSONArray tracks=data.getJSONArray("videos");
        tracks.put(track(1080).put("url","")).put(track(720).put("protected",true));
        tracks.put(track(1440).put("height",0).put("label","4K"));
        tracks.put(track(2160).put("url","https://evil.test/2160.mp4"));
        assertEquals(List.of("bili-v480+bili-a"),BiliStreams.parse(PAGE,data.toString()).selectors);
        for (String invalid:List.of("http://example.bilivideo.com/file.mp4","https://user@bstarstatic.com/clip.mp4",
                "https://bstarstatic.com:9000/clip.mp4","https://127.0.0.1/video.m4s",CDN+"index.m3u8")) {
            JSONObject response=result(720).put("audio",track(0).put("url",invalid));
            assertThrows(IllegalArgumentException.class,()->BiliStreams.parse(PAGE,response.toString()));
        }
        for (JSONObject invalid:List.of(result(1080).put("protected",true),result(720).put("played",false),
                result(720).put("page",PAGE+"0"),result(720).put("audio",JSONObject.NULL)))
            assertThrows(IllegalArgumentException.class,()->BiliStreams.parse(PAGE,invalid.toString()));
        assertThrows(IllegalArgumentException.class,()->BiliStreams.parse(PAGE,"x".repeat(SiteVideo.MAX_RESULT+1)));
    }

    @Test public void guestExtractorRetainsDashVideoAndAudio() throws Exception {
        JSONObject audio=track(0).put("ext","m4s").put("vcodec","none").put("format_id","3").put("protocol","https");
        JSONObject video=track(1080).put("ext","m4s").put("acodec","none").put("format_id","1").put("protocol","https");
        JSONObject low=track(480).put("ext","mp4").put("acodec","none").put("format_id","2").put("protocol","https");
        Clip clip=BiliStreams.inspect(PAGE,new JSONObject().put("formats",new JSONArray().put(audio).put(low).put(video)));
        assertEquals(List.of("2+3","1+3"),clip.selectors);
        assertEquals("bili",clip.view.getString("source"));
        assertFalse(clip.view.optBoolean("fromPlayer"));
        assertEquals(R.string.region,Engine.problem(new Exception("BiliIntl said: 版权地区受限")));
    }
}
