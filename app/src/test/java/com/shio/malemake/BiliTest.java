package com.shio.malemake;

import org.json.JSONArray;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BiliTest {
    private static final String SHORT="https://bili.im/HO9Poi1";
    private static final String PAGE="https://www.bilibili.tv/th/play/2432940";

    @Test public void shareToSeriesAndSameSeasonOnly() throws Exception {
        String page=Bili.resolve(SHORT,url->PAGE+"?s_locale=th_TH&from=GENERIC&jump_type=0");
        assertEquals(PAGE,page);
        assertTrue(Bili.series(page));
        assertEquals(PAGE,Bili.resolve(PAGE.replace("/play/","/media/"),null));
        JSONArray list=Bili.episodes(page,Jsoup.parse("""
            <meta property="og:title" content="Black Clover | bilibili">
            <div class="ep-list">
              <a href="/th/play/2432940/31524599?from=test" title="เปิดศึก" class="ep-item ep-item--active">บทที่1</a>
              <a href="/th/play/2432940/31524599">duplicate</a>
              <a href="https://example.test/th/play/2432940/5678">foreign</a>
              <a href="/th/play/999/5678">suggestion</a>
              <a href="/th/play/2432940/31524678">บทที่2</a>
            </div>""",page)).getJSONArray("items");
        assertEquals(2,list.length());
        assertEquals(PAGE+"/31524599",list.getJSONObject(0).getString("url"));
        assertTrue(list.getJSONObject(0).getBoolean("active"));
        assertEquals("บทที่1 · เปิดศึก",list.getJSONObject(0).getString("label"));
        assertEquals(PAGE+"/31524678",list.getJSONObject(1).getString("url"));
    }
    @Test public void directAndOtherUrlsAreNotSeries() throws Exception {
        String other="https://example.com/file.mp4?arg=test";
        assertEquals(other,Bili.resolve(other,url->{throw new AssertionError();}));
        assertFalse(Bili.series(PAGE+"/31524599"));
        assertEquals(PAGE+"/31524599",Bili.resolve(SHORT,url->PAGE+"/31524599?share=x"));
        assertEquals("https://www.bilibili.tv/en/video/100",Bili.resolve("https://bilibili.tv/en/video/100",null));
    }
    @Test public void refuseUntrustedRedirectsAndEmptyLists() {
        for(String dest:new String[]{null,"http://www.bilibili.tv/th/video/1",PAGE.replace(".tv",".tv.fake.org"),
                "https://user@www.bilibili.tv/th/video/1","https://localhost/play/22","https://www.bilibili.tv:443/play/1"})
            assertThrows(IllegalArgumentException.class,()->Bili.resolve(SHORT,url->dest));
        assertThrows(IllegalArgumentException.class,()->Bili.episodes(PAGE,Jsoup.parse("<a href='/video/1'>Ad</a>",PAGE)));
    }
    @Test public void distinguishRegionFromMembership() {
        assertEquals(R.string.region,Engine.problem(new Exception("This video is not available from your location due to geo restriction")));
        assertEquals(R.string.premium,Engine.problem(new Exception("Premium required")));
        assertEquals(R.string.drm,Engine.problem(new Exception("DRM")));
    }
}
