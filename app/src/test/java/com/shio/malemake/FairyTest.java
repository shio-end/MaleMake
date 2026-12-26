package com.shio.malemake;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class FairyTest {
    private static final String VIDEO = "https://anime.tonytonychopper.net/";
    private static final String MASTER = VIDEO+"file2/demo/";
    private static final String VARIANT = VIDEO+"quality2/demo/1080/";
    private static final String ROOT = "https://fa-new1-a.top/v1/segment/testMedia12/1080p/1080p";
    private static final String LIST = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n"
            + "#EXTINF:5.005,\n"+ROOT+"0.webp\n#EXTINF:5.2,\n"+ROOT+"1.webp\n#EXT-X-ENDLIST\n";
    private static final String SOURCE = "var webmainapp = 'https://streaming.tonytonychopper.com/';"
            + "function switch_play(v) { if (v == 0) { var url = webmainapp + \"playback/f/episode/\";}"
            + " else {var url = webmainapp + \"playback/v/episode/\";} }";
    private static final String AD = "https://ads.example/preroll.mp4";

    private static String get(String url) {
        return switch (url) {
            case "https://fairyanime.net/watch/show/" -> "<meta property='og:title' content='Demo'>"
                    + "<video src='"+AD+"'></video><div id='main'><div id='video_player'></div></div>"
                    + "<script src='/base/show/'></script>";
            case "https://fairyanime.net/base/show/" -> "var ad='"+AD+"';"+SOURCE;
            case "https://streaming.tonytonychopper.com/playback/v/episode/" ->
                    "<iframe src='"+AD+"'></iframe><div class='embed-responsive'>"
                    + "<iframe class='embed-responsive-item' src='"+VIDEO+"v2/demo'></iframe></div>";
            case MASTER -> "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080\n"+VARIANT;
            case VARIANT -> LIST;
            default -> throw new AssertionError("Unexpected request: "+url);
        };
    }

    @Test public void ignoresAdsAndFollowsMain() throws Exception {
        Clip c = Fairy.inspect(Fairy.episode("https://fairyanime.net/watch/show/?a=1"),FairyTest::get);
        assertEquals("Demo",c.title);
        assertEquals(MASTER,c.link);
        assertEquals("1080",c.selectors.get(0));
        assertEquals(10,c.view.getInt("duration"));
        assertFalse(c.view.toString().contains(AD));
    }

    @Test public void handleOnlyFairyWatchLinks() {
        assertNull(Fairy.episode("https://fairyanime.net.example.org/watch/show/"));
        assertThrows(IllegalArgumentException.class,()->Fairy.episode("https://fairyanime.net/watch/a%2Fb/"));
        assertThrows(IllegalArgumentException.class,()->Fairy.episode("https://fairyanime.net/"));
    }

    @Test public void noGuessingOnMissingOrConflictingMain() {
        for (String broken : new String[]{AD, SOURCE+SOURCE, SOURCE.replace("/v/episode","/v/other")}) {
            assertThrows(IllegalArgumentException.class,()->Fairy.inspect("show",url ->
                    url.contains("/base/") ? broken : get(url)));
        }
    }

    @Test public void bindVariantToFilmAndSelectedHeight() {
        assertThrows(IllegalArgumentException.class,()->Fairy.manifest(MASTER,FairyTest::get,"720"));
        assertThrows(IllegalArgumentException.class,()->Fairy.manifest(MASTER,
                url -> get(url).replace("quality2/demo","quality2/another"),null));
    }

    @Test public void refuseInvalidOrProtectedSegments() {
        for (String invalid : new String[]{LIST.replace(ROOT+"1.webp", AD),
                LIST.replace(ROOT+"1", ROOT.replace("testMedia12","otherVideo12")+"1"),
                LIST.replace("#EXT-X-ENDLIST",""),LIST.replace("https:","http:"),
                LIST.replace("#EXT-X-VERSION:3","#EXT-X-KEY:METHOD=AES-128"),
                LIST.replace("#EXT-X-VERSION:3","#EXT-X-MAP:URI=\"file:///x\"")}) {
            assertThrows(IllegalArgumentException.class,()->Fairy.duration(invalid,"1080"));
        }
    }

    @Test public void provideValidatedManifestToDownloader() throws Exception {
        JSONObject data = Fairy.manifest(MASTER,FairyTest::get,"1080");
        JSONObject f = data.getJSONArray("formats").getJSONObject(0);
        assertEquals(LIST,f.getString("hls_media_playlist_data"));
        assertEquals("m3u8_native",f.getString("protocol"));
        assertEquals(VARIANT,f.getString("url"));
    }
}
