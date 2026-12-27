package com.shio.malemake;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipTest {
    private static final String LINK = "https://examples.test/watch?v=test";
    private static JSONObject format(String id, String ext, int h) throws Exception {
        return new JSONObject().put("format_id",id).put("ext",ext).put("height",h)
            .put("protocol","https").put("url","https://media.test/"+id).put("filesize",1000);
    }
    private static Clip parse(JSONObject... formats) throws Exception {
        return new Clip(LINK,new JSONObject().put("title","Test").put("formats",new JSONArray(formats)));
    }
    @Test public void shareAndCredentials() {
        assertEquals(LINK,Clip.firstLink("ลองดู "+LINK+" #video"));
        assertEquals("",Clip.firstLink("https://username:password@example.org"));
        assertEquals("",Clip.firstLink("file:///system"));
        assertEquals("",Clip.firstLink("javascript:alert(1)"));
        assertEquals("",Clip.firstLink("http://example.org"));
    }
    @Test public void indexIsNotAVideo() {
        assertTrue(Clip.landing("https://m.youtube.com/"));
        assertTrue(Clip.landing("https://www.tiktok.com/th-TH/"));
        assertTrue(Clip.landing("https://www.bilibili.tv/th/"));
        assertFalse(Clip.landing("https://www.bilibili.tv/th/video/123"));
        assertFalse(Clip.landing("https://example.org/test.mp4"));
    }
    @Test public void directMp4WithoutHeight() throws Exception {
        Clip c=parse(format("mp4","mp4",0).put("vcodec",JSONObject.NULL));
        assertEquals("mp4",c.selectors.get(0));
        assertEquals("https://media.test/mp4",c.view.getString("preview"));
        assertEquals(0,c.view.getJSONArray("quality").getJSONObject(0).getInt("height"));
    }
    @Test public void sortMergeAndDeduplicate() throws Exception {
        Clip c=parse(format("v","mp4",1080).put("acodec","none"),
          format("w","webm",1080),format("b","mp4",720),format("a","m4a",0).put("vcodec","none"));
        assertEquals(2,c.selectors.size());
        assertEquals("b",c.selectors.get(0));
        assertEquals("v+a",c.selectors.get(1));
        assertEquals(2000,c.view.getJSONArray("quality").getJSONObject(1).getLong("size"));
    }
    @Test public void filterNonVideoAndProtected() throws Exception {
        assertThrows(IllegalArgumentException.class,()->parse(format("1","mp4",1080).put("has_drm",true),
                format("2","m4a",0).put("vcodec","none"),format("3","mhtml",0),
                format("bad/selector","mp4",720),format("4","mp4",720).put("url","file:///private")));
    }
    @Test public void mergeBiliMp4AudioAndVideo() throws Exception {
        Clip c=parse(format("v","mp4",720).put("acodec","none"),format("a","mp4",0).put("vcodec","none"));
        assertEquals("v+a",c.selectors.get(0));
        assertEquals("mp4",c.view.getJSONArray("quality").getJSONObject(0).getString("ext"));
        assertFalse(c.view.getJSONArray("quality").getJSONObject(0).getBoolean("muted"));
        assertNull(c.direct.get(0));
    }
    @Test public void rejectBroadcastAndList() {
        assertThrows(IllegalArgumentException.class,()->new Clip(LINK,new JSONObject().put("is_live",true)));
        assertThrows(IllegalArgumentException.class,()->new Clip(LINK,new JSONObject().put("entries",new JSONArray())));
    }
    @Test public void filenameDoesNotEscapeDownloads() {
        assertEquals("MaleMake",Clip.safeName("..."));
        assertFalse(Clip.safeName("../a/b").contains("/"));
        assertTrue(Clip.safeName("A".repeat(100)).length()<=60);
    }
    @Test public void hlsDoesNotPromiseAStreamingPreview() throws Exception {
        Clip c=parse(format("stream-12","mp4",720).put("protocol","m3u8_native"));
        assertEquals("", c.view.getString("preview"));
        assertEquals("stream-12",c.selectors.get(0));
    }
}
