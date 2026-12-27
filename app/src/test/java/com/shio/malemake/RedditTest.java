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
}
