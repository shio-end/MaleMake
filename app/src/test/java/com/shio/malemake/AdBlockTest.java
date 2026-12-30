package com.shio.malemake;

import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdBlockTest {
    private static final String PAGE="https://www.alpha-hen.com/watch/demo-th-%e0%b8%95-01/";
    private static final String MAIN="https://cdn.example.org/movie.mp4?next=/vast/ad.mp4";
    private static final String AD="https://cdn.example.org/pre-roll/file.mp4";

    @Test public void filterDomainAndPathButNeverSignedQuery() {
        for (String url:new String[]{AD,"https://sub.doubleclick.net/play","https://ADS3.example.org/s",
                "https://example.org/%76ast/tag.xml","https://cdn.example.org/movie/MidRoll.m3u8",
                "https://example.org/adsbygoogle.js","https://example.org/vmap.xml"}) {
            assertTrue(url,AdBlock.ad(url));
            assertTrue(url,AdBlock.blockResource(url));
        }
        for (String url:new String[]{MAIN,PAGE,"https://notdoubleclick.net/play","https://doubleclick.net.example.org/v",
                "https://address.example.org/video/adventure.mp4#ads","https://example.org/vastness.mp4",
                "https://example.org/advertising101.mp4","blob:https://example.org/id","",null})
            assertFalse(url,AdBlock.blockResource(url));
    }

    @Test public void analyticsAreNotClassifiedAsPreRolls() {
        assertTrue(AdBlock.blockResource("https://www.google-analytics.com/collect"));
        assertTrue(AdBlock.blockResource("https://www.facebook.com/tr/?id=10"));
        assertFalse(AdBlock.ad("https://www.facebook.com/tr/?id=10"));
        assertFalse(AdBlock.blockResource("https://www.facebook.com/watch/"));
        assertFalse(AdBlock.blockResource("https://media.example.org/collect/movie.mp4"));
    }

    @Test public void keepThaiEpisodeAcrossBrowserUrlEncoding() {
        assertTrue(WebVideo.same(PAGE,"https://alpha-hen.com/watch/demo-th-%E0%B8%95-01#play"));
        assertTrue(WebVideo.same(PAGE,"https://www.alpha-hen.com/watch/demo-th-ต-01/"));
        assertFalse(WebVideo.same(PAGE,PAGE.replace("01/","02/")));
        assertFalse(WebVideo.same(PAGE,PAGE+"?login=1"));
        assertFalse(WebVideo.same(PAGE,PAGE.replace(".com/",".com.example.org/")));
        assertFalse(WebVideo.alphaWatch(PAGE+"login/"));
        assertFalse(WebVideo.alphaWatch(PAGE.replace("www.","user@")));
    }

    @Test public void onlyExpandMainPlayerAndKeepOriginalUrl() throws Exception {
        String html="""
                <div class="ad-banner"><video src="https://cdn.example.org/promo.mp4"></video></div>
                <div class="ad-overlay"><iframe src="/player/x"></iframe></div>
                <iframe src="https://ads.example.org/embed/one"></iframe>
                <div id="dooplay_player_response"><iframe data-src="https://clip.example.org/shell"></iframe></div>
                """;
        WebVideo list=WebVideo.fromPage(PAGE,Jsoup.parse(html,PAGE));
        assertEquals(0,list.count());
        assertEquals(1,list.frames.size());
        PlayerPages.expand(list,(url,origin)->{
            assertEquals("https://clip.example.org/shell",url);
            String inner="<video src='"+AD+"'></video><video src='"+MAIN+"'></video>";
            return new DirectMedia.Probe(null,WebVideo.fromPage(url,Jsoup.parse(inner,url)));
        });
        assertEquals(1,list.count());
        assertEquals(MAIN,list.at(0));
    }

    @Test public void preRollOnlyNeverBecomesDownload() throws Exception {
        String html="<div class='vjs-ad-playing'><video src='/promo.mp4'></video></div>"
                +"<meta property='og:video' content='"+AD+"'>";
        assertEquals(0,WebVideo.fromPage(PAGE,Jsoup.parse(html,PAGE)).count());
        JSONObject candidate=new JSONObject().put("page",PAGE).put("url",AD).put("played",true).put("protected",false);
        assertThrows(IllegalArgumentException.class,()->WebVideo.fromPlayer(PAGE,candidate.toString()));
        assertEquals(MAIN,WebVideo.fromPlayer(PAGE,candidate.put("url",MAIN).toString()));
        JSONObject format=new JSONObject().put("format_id","media").put("protocol","https").put("ext","mp4").put("url",AD);
        assertThrows(IllegalArgumentException.class,()->new Clip(PAGE,format));
        new Clip(PAGE,format.put("url",MAIN));
    }
}
