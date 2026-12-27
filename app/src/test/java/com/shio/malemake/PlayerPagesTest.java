package com.shio.malemake;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlayerPagesTest {
    static final String PAGE="https://episode.example.org/watch/42?share=private";
    static final String FRAME="https://player.example.net/embed/42";
    static final String INNER="https://other.example.org/player/42";
    static final String MOVIE="https://cdn.example.net/media/movie.mp4?key=private";
    static WebVideo parse(String url,String html) {
        return WebVideo.fromPage(url,Jsoup.parse(html,url));
    }
    static DirectMedia.Probe page(String url,String html) {
        return new DirectMedia.Probe(null,parse(url,html));
    }
    static WebVideo initial() {
        return parse(PAGE,"<iframe data-src='"+FRAME+"'></iframe>");
    }

    @Test public void followsTwoPlayerLayersUsingOnlyTheirOrigins() throws Exception {
        assertTrue(PlayerPages.first(PAGE));
        assertFalse(PlayerPages.first("https://www.youtube.com/watch?v=123"));
        assertFalse(PlayerPages.first("https://www.bilibili.tv/th/video/12345678"));
        assertFalse(PlayerPages.first("https://fairyanime.net/watch/example/"));
        assertFalse(PlayerPages.first("https://aki-h.com/watch/example/"));
        WebVideo list=parse(PAGE,"""
            <meta property="og:video" content="/teaser.mp4">
            <div class="ad"><iframe src="/player/ad"></iframe></div>
            <section id="video_player"><iframe data-lazy-src="//player.example.net/embed/42"></iframe></section>
            <iframe src="//player.example.net/embed/42#time"></iframe>
            """);
        List<String> calls=new ArrayList<>();
        PlayerPages.expand(list,(url,origin)->{
            calls.add(url);
            if (FRAME.equals(url)) {
                assertEquals("https://episode.example.org/",origin);
                return page(FRAME,"<div data-player-url='"+INNER+"'></div>");
            }
            assertEquals("https://player.example.net/",origin);
            assertEquals(INNER,url);
            return page(INNER,"<video class='preroll' src='ad.mp4'></video>"
                    +"<video src='"+MOVIE+"'></video><video src='hd/master.m3u8'></video>");
        });
        assertEquals(List.of(FRAME,INNER),calls);
        assertEquals(2,list.count());
        assertEquals(MOVIE,list.at(0));
        assertEquals(INNER,list.source(0).page);
        assertEquals("https://other.example.org/player/hd/master.m3u8",list.at(1));
        assertEquals(PAGE,list.page);
        assertFalse(list.labels().toString().contains("private"));
    }

    @Test public void protectsGatesIgnoresAdsAndDoesNotVisitOrdinaryFrames() throws Exception {
        WebVideo list=parse(PAGE,"""
            <iframe src="https://example.org/contact"></iframe>
            <iframe src="/embed/post" style="display: none !important"></iframe>
            <iframe width="1" height="1" src="/embed/tracker"></iframe>
            <iframe src="/player/advert"></iframe>
            <iframe src="https://ads.example.org/player/22"></iframe>
            <iframe src="https://127.0.0.1/player/22"></iframe>
            <iframe src="https://name:pass@other.example.org/embed/22"></iframe>
            <div data-drm><iframe src="/player/drm"></iframe></div>
            <div style="visibility:hidden"><iframe src="/player/hidden"></iframe></div>
            <iframe src="http://stream.example.org/embed/22"></iframe>
            <iframe src="https://appassets.androidplatform.net/player/22"></iframe>
            """);
        assertTrue(list.frames.toString(),list.frames.isEmpty());
        WebVideo gate=initial();
        PlayerPages.expand(gate,(url,origin)->page(url,"<dialog open>Sign in</dialog><video src='secret.mp4'></video>"));
        assertEquals(0,gate.count());
    }

    @Test public void limitsRequestsCyclesAndStalePlayers() throws Exception {
        AtomicInteger calls=new AtomicInteger();
        WebVideo list=initial();
        PlayerPages.expand(list,(url,origin)->{
            calls.incrementAndGet();
            if (url.equals(FRAME)) return page(url,"<iframe src='"+INNER+"'></iframe><iframe src='"+PAGE+"'></iframe>");
            return page(url,"<iframe src='/embed/too-deep'></iframe>");
        });
        assertEquals(2,calls.get());
        StringBuilder html=new StringBuilder();
        for(int i=0;i<30;i++) html.append("<iframe src='/player/").append(i).append("'></iframe>");
        calls.set(0);
        list=parse(PAGE,html.toString());
        PlayerPages.expand(list,(url,origin)->{
            if(calls.incrementAndGet()==1) throw new IOException();
            return page(url,"<video src='"+MOVIE+"'></video>");
        });
        assertEquals(PlayerPages.LIMIT,calls.get());
        assertEquals(1,list.count());
        assertThrows(RangeDownload.RateLimited.class,()->PlayerPages.expand(initial(),(url,origin)->{
            throw new RangeDownload.RateLimited();
        }));
        assertThrows(InterruptedException.class,()->PlayerPages.expand(initial(),(url,origin)->{
            throw new InterruptedException();
        }));
    }

    @Test public void structuredEmbedAndPlayerConfig() throws Exception {
        WebVideo list=parse(PAGE,"""
          <script type="application/ld+json">{"@type":"VideoObject",
             "embedUrl":"https://player.example.net/embed/42"}</script>
          """);
        PlayerPages.expand(list,(url,origin)->page(url,"""
              <video data-setup='{"sources":[{"label":"HD","src":"../hd/part.mp4"},
                  {"file":"/private.mp4","keySystems":{}},{"file":"movie.m3u8"}]}'></video>
              <script type="application/json" id="player-config">{"sources":[{"src":"movie.m3u8"}]}</script>
              <script>var other = {"sources":[{"src":"ad.mp4"}]}</script>
              """));
        assertEquals(2,list.count());
        assertEquals("https://player.example.net/hd/part.mp4",list.at(0));
        assertEquals("HD",list.labels().getJSONObject(0).getString("name"));
        assertEquals("https://player.example.net/embed/movie.m3u8",list.at(1));
    }

    @Test public void redirectsCanReturnMediaWithoutAnotherPage() throws Exception {
        WebVideo list=initial();
        Clip verified=DirectMedia.file(MOVIE,"video/mp4",12000,"0000ftypisom".getBytes(),DirectMedia.origin(PAGE));
        PlayerPages.expand(list,(url,origin)->new DirectMedia.Probe(verified,null));
        assertSame(verified,list.source(0).verified);
        assertEquals(PAGE,list.source(0).page);
        WebVideo stream=initial();
        PlayerPages.expand(stream,(url,origin)->new DirectMedia.Probe("https://video.example.org/hls/42"));
        assertEquals("https://video.example.org/hls/42",stream.at(0));
    }

    @Test public void frameFromBrowserMustBeTheInteractedPublicEmbedOnTheSamePage() throws Exception {
        JSONObject raw=new JSONObject().put("page",PAGE).put("frame",FRAME).put("interacted",true);
        assertEquals(Set.of(FRAME),WebVideo.fromFrame(PAGE,raw.toString()).frames);
        assertThrows(IllegalArgumentException.class,()->WebVideo.fromFrame(PAGE+"2",raw.toString()));
        assertThrows(IllegalArgumentException.class,()->WebVideo.fromFrame(PAGE,raw.put("interacted",false).toString()));
        raw.put("interacted",true);
        for(String link:List.of("file:///system","https://local.test/account/login","https://127.0.0.1/embed/movie",
                "https://example.org/login","https://example.org/regular","https://player.example.org/ads/1"))
            assertThrows(IllegalArgumentException.class,()->WebVideo.fromFrame(PAGE,raw.put("frame",link).toString()));
    }
}
