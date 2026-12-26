package com.shio.malemake;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;
import static org.junit.Assert.*;

public class AkiTest {
    private static final String DRIVE = "https://drive.google.com/file/d/publicVideo12345/preview";

    private static Document page(String url, String source) {
        return Jsoup.parse(switch (url) {
            case "https://aki-h.com/watch/ABC123/" ->
                    "<script src='/not-loaded'></script><script>window.displayvideo(0, 42);</script>";
            case "https://aki-h.com/video/42/" ->
                    "<script>window.VIDEO_APP = {\"iden\":\"ABC123\",\"source\":{\"type\":\"iframe\","+
                    "\"url\":\"https://v.aki-h.com/v2/42\"}};</script>";
            case "https://v.aki-h.com/v2/42" -> "<a href='/e/ABC123' id='play'>Play</a>";
            case "https://v.aki-h.com/e/ABC123" ->
                    "<video src='https://ads.example/movie.mp4'></video><script type='application/json' id='boot'>"+
                    "{\"id\":\"ABC123\",\"source\":{\"type\":\"iframe\",\"url\":\""+source+"\"}}</script>";
            default -> throw new AssertionError("Unexpected request");
        });
    }

    @Test public void onlyWatchPages() {
        assertEquals("ABC123",Aki.episode("https://aki-h.com/watch/ABC123/?from=share"));
        assertNull(Aki.episode("https://aki-h.com/watch/ABC%2f123"));
        assertNull(Aki.episode("https://aki-h.com.example.org/watch/ABC123"));
        assertNull(Aki.episode("https://aki-h.com:8080/watch/ABC123"));
        assertNull(Aki.episode("https://aki-h.com/"));
        assertNull(Aki.episode("https://example.org/movie.mp4"));
    }

    @Test public void onlyPrimaryEmbed() throws Exception {
        assertEquals(DRIVE,Aki.resolve("ABC123",url -> page(url,DRIVE)));
    }

    @Test public void mismatchedEpisodeFails() {
        assertThrows(IllegalArgumentException.class,()->Aki.resolve("ABC123",url ->
            url.contains("/v2/") ? Jsoup.parse("<a id='play' href='/e/unrelated'>") : page(url,DRIVE)));
    }

    @Test public void doNotFollowUntrustedHosts() {
        assertThrows(IllegalArgumentException.class,()->Aki.resolve("ABC123",url ->
                page(url,"https://drive.google.com.attacker.example/file/d/publicVideo12345/preview")));
        assertThrows(IllegalArgumentException.class,()->Aki.checkFile("https://example.org/download"));
        assertThrows(IllegalArgumentException.class,()->Aki.resolve("ABC123",url -> Jsoup.parse("<video src='ad.mp4'>")));
    }
}
