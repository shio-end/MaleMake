package com.shio.malemake;

import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class RedditTest {
    private static final String SHARE="https://www.reddit.com/r/demo/s/aBcD012345";
    private static final String PAGE="https://www.reddit.com/r/demo/comments/ab1234/clip/";
    private static final String WATCH="https://www.redgifs.com/watch/exampleclip";
    private static final String FRAME="https://redgifs.com/ifr/ExampleClip?embed=1";

    @Test public void pinThePostAfterFollowingShare() {
        assertTrue(Reddit.supported(SHARE+"?share_id=a"));
        assertTrue(Reddit.same(SHARE,PAGE+"?share_id=b"));
        assertFalse(Reddit.same(SHARE,PAGE.replace("/demo/","/other/")));
        assertFalse(Reddit.same(SHARE,SHARE.toLowerCase()));
        assertEquals("ab1234",Reddit.postId(PAGE));
        assertTrue(Reddit.same(PAGE,"https://old.reddit.com/comments/ab1234"));
        assertTrue(Reddit.same("https://redd.it/ab1234",PAGE));
        assertFalse(Reddit.same(PAGE,PAGE.replace("ab1234","ab12345")));
        assertFalse(Reddit.same(PAGE,SHARE));
        assertFalse(Reddit.supported("https://www.reddit.com/r/demo/"));
        assertFalse(Reddit.supported("https://v.redd.it/ab1234"));
        assertFalse(Reddit.supported("https://www.reddit.com/r/demo/comments/ab1234/../xyz"));
    }
    @Test public void limitExternalNavigation() {
        assertTrue(Reddit.login("https://www.reddit.com/login/?dest=test"));
        assertFalse(Reddit.login(PAGE));
        assertTrue(Reddit.resource("https://www.redditstatic.com/page.js"));
        assertTrue(Reddit.resource(FRAME));
        for(String s:List.of(PAGE.replace("www.reddit.com","www.reddit.com.example.org"),
                PAGE.replace("https:","http:"),PAGE.replace("www.","user@www."),
                "https://www.reddit.com:8443/r/demo/comments/ab1234/",
                "https://appassets.androidplatform.net/index.html","javascript:alert(1)")) {
            assertFalse(Reddit.supported(s));
            assertFalse(Reddit.resource(s));
        }
    }
    @Test public void stripTrackingAndRejectLookalikes() {
        assertEquals(WATCH,Reddit.watch(FRAME));
        assertEquals(WATCH,Reddit.watch(WATCH+"#share"));
        for (String s:List.of("https://redgifs.com/users/test","https://redgifs.com/watch/test/extra",
                "https://www.redgifs.com.evil.test/watch/abc","https://a@www.redgifs.com/watch/abc",
                "https://redgifs.com/watch/aaa%2fbbb","http://www.redgifs.com/watch/abc",
                "https://redgifs.com:999/ifr/exampleclip","https://thumbs.example.org/example.mp4")) {
            assertNull(Reddit.watch(s));
        }
    }
    private String media(String markup) {
        return Reddit.media(PAGE,Jsoup.parse(markup,PAGE));
    }
    @Test public void useOnlyTheOriginalPost() {
        String related="<shreddit-post id='t3_xyz012' content-href='https://redgifs.com/watch/different'></shreddit-post>";
        String player="<iframe src='"+FRAME+"'></iframe>";
        assertEquals(WATCH,media(related+"<shreddit-post id='t3_ab1234' content-href='"+WATCH+"'></shreddit-post>"));
        assertEquals(WATCH,media("<shreddit-post permalink='/r/demo/comments/ab1234/clip/'>"+player+"</shreddit-post>"));
        assertEquals(WATCH,media("<div class='thing link' data-fullname='t3_ab1234' data-url='"+FRAME+"'></div>"));
        assertNull(media(related));
        for (String attr:List.of("class='comment'","class='promoted'","slot='comments'","hidden","aria-hidden='true'"))
            assertNull(media("<shreddit-post id='t3_ab1234'><div "+attr+">"+player+"</div></shreddit-post>"));
        assertNull(media("<shreddit-post id='t3_ab1234'><shreddit-comment>"+player+"</shreddit-comment></shreddit-post>"));
        assertNull(media("<shreddit-post id='t3_ab1234' content-href='https://redgifs.com/watch/other'>"+player+"</shreddit-post>"));
        for (String attr:List.of("hidden","nsfw","spoiler","promoted","blurred"))
            assertNull(media("<shreddit-post id='t3_ab1234' "+attr+">"+player+"</shreddit-post>"));
        assertNull(media("<shreddit-age-gate></shreddit-age-gate><shreddit-post id='t3_ab1234'>"+player+"</shreddit-post>"));
    }
    @Test public void validateBrowserResultAgainInNativeCode() throws Exception {
        JSONObject r=new JSONObject().put("page",PAGE).put("id","ab1234").put("url",FRAME);
        assertEquals(WATCH,Reddit.parse(PAGE,r.toString()));
        assertThrows(IllegalArgumentException.class,()->Reddit.parse(PAGE,r.put("id","other").toString()));
        r.put("id","ab1234").put("url","https://evil.test/watch/sample");
        assertThrows(IllegalArgumentException.class,()->Reddit.parse(PAGE,r.toString()));
        assertThrows(IllegalArgumentException.class,()->Reddit.parse(PAGE,"x".repeat(8193)));
        assertEquals(R.string.restricted,Engine.problem(new Exception("Account authentication is required.")));
    }

    private static final String PROFILE="https://www.reddit.com/u/Sample-Name_12/s/xyZab089Dc";
    private static final String VIDEO="https://v.redd.it/example123456";

    @Test public void profileShareRedirectsStayOnTheSelectedProfile() {
        for (String prefix:List.of("u/Sample-Name_12","user/sample-name_12","r/u_Sample-name_12")) {
            String share="https://m.reddit.com/"+prefix+"/s/xyZab089Dc?share=1";
            String page="https://www.reddit.com/"+prefix+"/comments/ab1234/story/xyz0987/?context=1";
            assertTrue(Reddit.supported(share));
            assertTrue(Reddit.same(PROFILE,share));
            assertTrue(Reddit.same(share,page));
            assertEquals("ab1234",Reddit.postId(page));
            assertTrue(Reddit.same(page,PAGE));
            assertFalse(Reddit.same(share,page.replace("_12/","_123/")));
        }
        assertFalse(Reddit.same(PROFILE,PROFILE.toLowerCase()));
        assertFalse(Reddit.same(PROFILE,PAGE));
        assertFalse(Reddit.same(PROFILE,"https://www.reddit.com/r/Sample-Name_12/comments/ab1234/"));
        assertFalse(Reddit.same(PROFILE,"https://www.reddit.com/user/example/comments/ab1234/"));
        assertFalse(Reddit.supported("https://www.reddit.com/u/sample/"));
        assertTrue(Reddit.same("https://www.reddit.com/s/aBcD012345",PAGE));
    }

    @Test public void normalizeOnlySpecificRedditWrappers() {
        assertEquals("https://www.reddit.com/comments/ab1234/",Reddit.normalize("https://redd.it/ab1234?shareId=1"));
        assertEquals("https://www.reddit.com/comments/ab1234/",Reddit.normalize("https://www.reddit.com/gallery/ab1234/"));
        assertEquals(PAGE,Reddit.normalize(PAGE.replace("reddit.com","redditmedia.com")));
        assertEquals(PAGE.replace("/r/","/user/"),Reddit.normalize(PAGE.replace("/r/","/u/")));
        assertEquals(PROFILE,Reddit.normalize(PROFILE));
        String viewer="https://www.reddit.com/media?ref=share&url=";
        assertEquals(VIDEO,Reddit.normalize(viewer+"https%3A%2F%2Fv.redd.it%2Fexample123456%2FDASH_720.mp4"));
        assertEquals(WATCH,Reddit.normalize(viewer+"https%3A%2F%2Fredgifs.com%2Fifr%2Fexampleclip"));
        String bad=viewer+"https%3A%2F%2Fexample.net%2Fvideo.mp4";
        assertEquals(bad,Reddit.normalize(bad));
    }

    @Test public void canonicalVideoIdOnlyForTrustedMedia() {
        for (String path:List.of("","/","/DASHPlaylist.mpd","/HLSPlaylist.m3u8","/DASH_720.mp4?source=fallback","/HLS_720.m3u8"))
            assertEquals(VIDEO,Reddit.video(VIDEO+path));
        assertEquals(VIDEO,Reddit.video("https://www.reddit.com/link/ab1234/video/example123456/player"));
        for (String invalid:List.of(VIDEO+"/DASH_AUDIO_128.mp4",VIDEO+"/../../other",VIDEO+"%2Fbad",
                VIDEO.replace("v.redd.it","v.redd.it.example"),VIDEO.replace("v.","user@v."),
                VIDEO.replace("https","http"),VIDEO.replace("v.","preview."),VIDEO+"/other.mp4"))
            assertNull(Reddit.video(invalid));
    }

    @Test public void nativePlayerScopedToPost() throws Exception {
        String player="<shreddit-player-2 src='"+VIDEO+"/HLSPlaylist.m3u8?ref=1'></shreddit-player-2>";
        String video="<video><source src='"+VIDEO+"/DASH_720.mp4'></video>";
        String post="<shreddit-post id='t3_ab1234'>";
        String embed="<iframe src='https://www.reddit.com/link/ab1234/video/example123456/player'></iframe>";
        assertNull(media(post+embed.replace("ab1234","xyz123")+"</shreddit-post>"));
        assertEquals(VIDEO,media(post+embed+"</shreddit-post>"));
        assertEquals(VIDEO,media(post+player+video+"</shreddit-post>"));
        assertEquals(VIDEO,media(post+video+"</shreddit-post>"));
        assertEquals(VIDEO,media(post+player+"</shreddit-post>"));
        assertNull(media(post+"<shreddit-comment>"+video+"</shreddit-comment></shreddit-post>"));
        assertNull(media(post+player+video.replace("example123456","other9876")+"</shreddit-post>"));
        String page="https://www.reddit.com/user/sample-name_12/comments/ab1234/story/";
        JSONObject result=new JSONObject().put("page",page).put("id","ab1234").put("url",VIDEO+"/DASH_720.mp4");
        assertEquals(VIDEO,Reddit.parse(PROFILE,result.toString()));
        assertThrows(IllegalArgumentException.class,()->Reddit.parse(PROFILE,result.put("page",PAGE).toString()));
    }

    @Test public void publicPlayerMetadataAndOlderRenditionsIdentifyOnePost() {
        assertEquals(VIDEO,Reddit.video(VIDEO+"/DASH_9_6_M"));
        assertEquals(VIDEO,Reddit.video(VIDEO+"/HLS_400_K_v4.m3u8"));
        assertEquals(VIDEO,media("<shreddit-post id='t3_ab1234'><shreddit-player-2 dash-url='"
                +VIDEO+"/DASHPlaylist.mpd' hls-url='"+VIDEO+"/HLSPlaylist.m3u8'></shreddit-player-2></shreddit-post>"));
        String meta="<meta name='twitter:player' content='https://www.reddit.com/link/ab1234/video/example123456/player'>";
        assertEquals(VIDEO,media(meta));
        assertNull(media(meta.replace("ab1234","other567")));
        assertNull(media(meta+"<shreddit-age-gate></shreddit-age-gate>"));
        assertNull(media(meta+"<shreddit-post id='t3_ab1234' nsfw></shreddit-post>"));
        assertNull(media("<meta property='og:video' content='"+VIDEO+"'>"));
    }

    @Test public void pairNativeAudioAndUseTheSamePlaylistForSaving() throws Exception {
        JSONObject video=new JSONObject().put("url",VIDEO+"/DASH_720.mp4").put("protocol","https")
                .put("format_id","4").put("acodec","none").put("ext","mp4").put("height",720);
        JSONObject audio=new JSONObject().put("url",VIDEO+"/DASH_AUDIO_128.mp4").put("protocol","https")
                .put("format_id","7").put("vcodec","none").put("ext","m4a");
        Clip clip=Engine.redditVideo(VIDEO,url->new JSONObject().put("formats",new org.json.JSONArray().put(audio).put(video)));
        assertEquals(VIDEO+"/DASHPlaylist.mpd",clip.link);
        assertEquals(List.of("4+7"),clip.selectors);
        assertNull(clip.direct.get(0));
        assertFalse(clip.view.getJSONArray("quality").getJSONObject(0).getBoolean("muted"));
        Clip fallback=Engine.redditVideo(VIDEO,url->{
            if (url.endsWith(".mpd")) throw new java.io.IOException("not found");
            return video.put("protocol","m3u8_native").put("format_id","hls-720");
        });
        assertEquals(VIDEO+"/HLSPlaylist.m3u8",fallback.link);
        assertEquals(List.of("hls-720"),fallback.selectors);
        assertTrue(fallback.view.getJSONArray("quality").getJSONObject(0).getBoolean("muted"));
        assertThrows(IllegalArgumentException.class,()->Engine.redditVideo(VIDEO,url->{
            assertTrue(url.endsWith(".mpd"));
            return new JSONObject().put("has_drm",true);
        }));
    }
}
