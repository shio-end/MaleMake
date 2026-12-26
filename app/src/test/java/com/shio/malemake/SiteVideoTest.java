package com.shio.malemake;

import org.json.*;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.List;

public class SiteVideoTest {
    private static final String PAGE="https://th.spankbang.com/z/video/test+title";
    private static final String SOURCE="https://vdownload-42.sb-cd.com/8/9/35-720p.mp4?test=ok";
    @Rule public TemporaryFolder folder=new TemporaryFolder();

    private JSONObject info() throws Exception {
        return new JSONObject().put("page",PAGE).put("title","Test clip").put("duration",15)
                .put("played",true).put("blocked",false).put("protected",false)
                .put("sources",new JSONArray().put(SOURCE));
    }

    @Test public void exactHttpsPage() {
        assertEquals("35",SiteVideo.id(PAGE));
        assertTrue(SiteVideo.sameClip(PAGE,"https://spankbang.com/z/video/test?lang=en"));
        assertFalse(SiteVideo.sameClip(PAGE,"https://th.spankbang.com/x/video/test"));
        for (String bad:List.of("http://th.spankbang.com/z/video/title","https://th.spankbang.com/",
                "https://spankbang.com:8080/z/video/test","https://spankbang.com.attacker.test/z/video/test",
                "https://spankbang.com@attacker.test/z/video/title","https://appassets.androidplatform.net/z/video/x",
                "https://spankbang.com/z/video/%2e%2e/x","file:///z/video/x","intent://spankbang.com/z/video/x")) {
            assertNull(bad,SiteVideo.id(bad));
        }
        assertTrue(SiteVideo.resource(SOURCE));
        assertFalse(SiteVideo.resource("https://fake-sb-cd.com/script"));
        assertFalse(SiteVideo.resource("https://sb-cd.com.invalid/script"));
        assertFalse(SiteVideo.resource("content://com.shio.malemake/internal"));
    }

    @Test public void refusesUnconfirmedOrDifferentPlayer() throws Exception {
        for (String key:List.of("blocked","protected","played")) {
            JSONObject state=info().put(key,!key.equals("played"));
            assertThrows(IllegalArgumentException.class,()->SiteVideo.parse(PAGE,state.toString()));
            state.remove(key);
            assertThrows(IllegalArgumentException.class,()->SiteVideo.parse(PAGE,state.toString()));
        }
        assertThrows(IllegalArgumentException.class,()->SiteVideo.parse(PAGE,
                info().put("page","https://spankbang.com/q/video/test").toString()));
        assertThrows(IllegalArgumentException.class,()->SiteVideo.parse(PAGE,"x".repeat(50000)));
    }

    @Test public void rejectsAdsOtherIdsAndUntrustedHosts() {
        for (String url:List.of(SOURCE.replace("35-","36-"),SOURCE.replace("42.","42.not-"),
                SOURCE.replace("42.","42.attacker."),SOURCE.replace("https","http"),
                SOURCE.replace("vdownload-42","tbv"),SOURCE.replace(".mp4",".m3u8"),
                SOURCE.replace("/8/","/../"),SOURCE.replace(".com/",".com:91/"),
                SOURCE.replace(".com/",".com@attacker.test/"),SOURCE+"#fake")) {
            assertEquals(url,0,SiteVideo.height(PAGE,url));
        }
    }

    @Test public void choicesBelongToOriginalWithoutLeakingMediaURLs() throws Exception {
        JSONObject data=info();
        data.getJSONArray("sources").put(SOURCE).put(SOURCE.replace("720p","240p"))
                .put(SOURCE.replace("35-","36-")).put("https://ads.invalid/clip.mp4");
        Clip result=SiteVideo.parse(PAGE,data.toString());
        assertEquals(List.of("site-240","site-720"),result.selectors);
        assertEquals(SOURCE,result.direct.get(1));
        assertFalse(result.view.toString().contains("sb-cd"));
        assertEquals(15,result.view.getInt("duration"));
        assertThrows(IOException.class,()->SiteDownload.save(PAGE,"site-480",SOURCE,folder.getRoot(),8,(p,s)->{}));
    }

    private HttpURLConnection connection(int status,byte[] bytes,int length) throws Exception {
        return new HttpURLConnection(new URL(SOURCE)) {
            public void connect() {}
            public void disconnect() {}
            public boolean usingProxy() {return false;}
            public long getContentLengthLong() {return length;}
            public int getResponseCode() {return status;}
            public InputStream getInputStream() {
                assertFalse(getInstanceFollowRedirects());
                return new ByteArrayInputStream(bytes);
            }
        };
    }

    @Test public void singleWorkerUsesReceivedMp4() throws Exception {
        byte[] mp4="0000ftypisom0000".getBytes();
        File file=SiteDownload.single(connection(200,mp4,mp4.length),folder.getRoot(),(p,s)->{});
        assertArrayEquals(mp4,Files.readAllBytes(file.toPath()));
        assertEquals("clip.mp4",file.getName());
    }

    @Test public void neverSaveLoginPagesRedirectsOrPartialFiles() {
        byte[] html="<html>unavailable</html>".getBytes();
        for (int status:List.of(200,302,401,403,410,429)) {
            assertThrows(IOException.class,()->SiteDownload.single(connection(status,html,html.length),
                    folder.getRoot(),(p,s)->{}));
        }
        assertThrows(IOException.class,()->SiteDownload.single(connection(200,"0000ftypisom...".getBytes(),100),
                folder.getRoot(),(p,s)->{}));
        assertEquals(0,folder.getRoot().list().length);
    }
}
