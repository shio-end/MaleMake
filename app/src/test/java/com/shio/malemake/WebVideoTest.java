package com.shio.malemake;

import java.nio.charset.StandardCharsets;
import org.json.*;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class WebVideoTest {
    static final String PAGE="https://example.org/v/42?lang=th";
    static final String MEDIA="https://media.example.org/movie.mp4?key=keep-private";
    static WebVideo page(String html) {
        return WebVideo.fromPage(PAGE,Jsoup.parse(html,PAGE));
    }

    @Test public void pastedAndSharedLinks() {
        assertEquals(PAGE,Clip.firstLink(" example.org/v/42?lang=th "));
        assertEquals(PAGE,Clip.firstLink("http://example.org/v/42?lang=th"));
        assertEquals(PAGE,Clip.firstLink("แชร์ ("+PAGE+")."));
        assertTrue(WebVideo.file(MEDIA));
        assertTrue(WebVideo.file("https://example.org/TEST.MOV?download=1"));
        assertTrue(WebVideo.stream("https://media.example.org/main.m3u8?q=123"));
        assertFalse(WebVideo.pageAllowed(MEDIA));
        assertFalse(WebVideo.pageAllowed("https://media.example.org/movie.mpd"));
        assertFalse(WebVideo.pageAllowed("https://www.bilibili.tv/th/video/1234567891234567"));
        assertFalse(WebVideo.pageAllowed("https://www.reddit.com/r/demo/comments/abc123/test"));
        assertTrue(WebVideo.pageAllowed(PAGE));
    }

    @Test public void localCredentialsAndCustomPortsAreNotPublic() {
        for (String url:new String[]{null,"file:///data/x","http://example.org/","https://127.0.0.1/",
                "https://[::1]/","https://printer.local/","https://localhost/","https://admin.home.arpa/",
                "https://mylab.internal/","https://example.org:8443/","https://x@example.org/video.mp4",
                "https://appassets.androidplatform.net/index.html"}) assertFalse(url,WebVideo.remote(url));
        assertEquals("https://example.org/",DirectMedia.origin(PAGE));
        assertNull(DirectMedia.origin("file:///tmp/file"));
    }

    @Test public void visiblePlayersPreferTheirSourcesAndKeepQueryPrivate() throws Exception {
        WebVideo list=page("""
            <meta property="og:video" content="/teaser.mp4">
            <video hidden src="/hidden.mp4"></video>
            <div class="ad"><video src="/sponsor.mp4"></video></div>
            <video data-drm src="/paid.mp4"></video>
            <video title="Movie" src="//media.example.org/movie.mp4?key=keep-private#t=5">
              <source src="//media.example.org/movie.mp4?key=keep-private">
              <source type="audio/aac" src="sound">
              <source src="clip.ogv"><source src="cover.jpg">
              <source src="https://127.0.0.1/untrusted">
              <source label="HD" data-src="../movie.webm">
            </video>
            <video src="/ads/campaign.mp4"></video>
            <video data-src="/stream/index.m3u8"></video>
            """);
        assertEquals(3,list.count());
        assertEquals(MEDIA,list.at(0));
        assertEquals("https://example.org/movie.webm",list.at(1));
        assertEquals("HD",list.labels().getJSONObject(1).getString("name"));
        assertEquals("https://example.org/stream/index.m3u8",list.at(2));
        assertFalse(list.labels().toString().contains("keep-private"));
    }

    @Test public void explicitPlayerFramesOnly() {
        WebVideo list=page("""
            <iframe src="/form/subscribe"></iframe>
            <iframe src="/feature.mp4"></iframe>
            <iframe data-src="https://www.youtube-nocookie.com/embed/0123456789A"></iframe>
            <iframe src="https://www.youtube.com.untrusted.example/embed/0123456789A"></iframe>
            <iframe class="ad" src="https://player.vimeo.com/video/1234"></iframe>
            <iframe src="https://player.vimeo.com/video/5678"></iframe>
            """);
        assertEquals(3,list.count());
        assertEquals("https://example.org/feature.mp4",list.at(0));
        assertEquals("https://player.vimeo.com/video/5678",list.at(2));
    }

    @Test public void structuredMetadataAndDownloadLinks() {
        WebVideo list=page("""
            <meta property="og:video:secure_url" content="/og.mp4">
            <meta name="twitter:player:stream" content="//cdn.example.org/episode">
            <script type="application/ld+json">
            {"@graph":[{"@type":"VideoObject","contentUrl":"/og.mp4"},
            {"@type":"VideoObject","isAccessibleForFree":false,"contentUrl":"/private.mp4"},
            {"@type":"VideoObject","name":"Part 2","contentUrl":"./next.mpd"}]}
            </script><script>const value='https://example.org/tracking.mp4'</script>
            """);
        assertEquals(3,list.count());
        assertEquals("https://example.org/og.mp4",list.at(0));
        assertEquals("https://cdn.example.org/episode",list.at(1));
        assertEquals("https://example.org/v/next.mpd",list.at(2));
        assertEquals(2,page("<a download href='/a.mp4'>A</a><a type='video/webm' href='/b.webm'>B</a>").count());
        assertEquals(0,page("<a href='/other.mp4'>unrelated content</a>").count());
    }

    @Test public void boundedResultsAndClosedGates() {
        String movie="<video src='/v.mp4'></video>";
        assertEquals(0,page("<form><input type=password></form>"+movie).count());
        assertEquals(0,page("<dialog open>Sign in</dialog>"+movie).count());
        StringBuilder many=new StringBuilder();
        for(int i=0;i<100;i++) many.append("<video src='/").append(i).append(".mp4'></video>");
        assertEquals(WebVideo.MAX_CHOICES,page(many.toString()).count());
        assertEquals(0,page("<script type='application/ld+json'>"+"[".repeat(90)
                +"{\"@type\":\"VideoObject\"}"+"]".repeat(90)+"</script>").count());
    }

    @Test public void playerMustStayOnTheSharedPage() throws Exception {
        JSONObject p=new JSONObject().put("page",PAGE+"#t=20").put("url",MEDIA)
            .put("played",true).put("protected",false);
        assertEquals(MEDIA,WebVideo.fromPlayer(PAGE,p.toString()));
        for (String value:new String[]{PAGE,"javascript:alert(1)","blob:https://example.org/abc","https://localhost/private"})
            assertThrows(IllegalArgumentException.class,()->WebVideo.fromPlayer(PAGE,p.put("url",value).toString()));
        p.put("url",MEDIA);
        for (String value:new String[]{PAGE+"2","https://other.org/v/42?lang=th",PAGE.replace("/42","/43")})
            assertThrows(IllegalArgumentException.class,()->WebVideo.fromPlayer(PAGE,p.put("page",value).toString()));
        p.put("page",PAGE).put("played",false);
        assertThrows(IllegalArgumentException.class,()->WebVideo.fromPlayer(PAGE,p.toString()));
        p.put("played",true).put("protected",true);
        assertThrows(IllegalArgumentException.class,()->WebVideo.fromPlayer(PAGE,p.toString()));
    }

    @Test public void containerNotJustExtension() throws Exception {
        byte[] iso="0000ftypisom".getBytes(StandardCharsets.US_ASCII);
        Clip c=DirectMedia.file("https://cdn.example.org/fetch?get=123","application/octet-stream",98765,iso,DirectMedia.origin(PAGE));
        assertEquals("fetch",c.title);
        assertEquals("mm-file-mp4",c.selectors.get(0));
        assertEquals(c.link,c.direct.get(0));
        assertEquals("https://example.org/",c.referer);
        assertEquals(98765,c.view.getJSONArray("quality").getJSONObject(0).getLong("size"));
        assertEquals("m4v",DirectMedia.type(iso,"video/mp4","movie.m4v"));
        assertEquals("mov",DirectMedia.type(iso,"video/quicktime","movie.mov"));
        assertNull(DirectMedia.file(MEDIA,"text/html",15,"<html>404</html>".getBytes(),null));
        assertNull(DirectMedia.type(iso,"audio/mp4","audio.mp4"));
        assertNull(DirectMedia.type("0000ftypavif".getBytes(),"image/avif","file.mp4"));
        assertNull(DirectMedia.type(new byte[5],"video/mp4","file.mp4"));
        byte[] ebml={0x1a,0x45,(byte)0xdf,(byte)0xa3,0,0,0,0,0,0,0,0};
        assertEquals("webm",DirectMedia.type(ebml,"video/webm","file"));
        assertEquals("mkv",DirectMedia.type(ebml,"video/x-matroska","file"));
    }
}
