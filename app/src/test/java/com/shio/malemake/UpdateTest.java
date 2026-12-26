package com.shio.malemake;

import org.json.*;
import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public class UpdateTest {
    private JSONObject metadata() throws JSONException {
        return new JSONObject().put("tag_name","v0.10.0").put("draft",false).put("prerelease",false)
            .put("assets",new JSONArray().put(new JSONObject().put("name","MaleMake-0.10.0.apk")
            .put("size",100).put("digest","sha256:"+"b".repeat(64))
            .put("browser_download_url","https://github.com/shio-end/MaleMake/releases/download/v0.10.0/MaleMake-0.10.0.apk")));
    }
    @Test public void comparesNumerically() {
        assertTrue(Release.newer("0.10.0","0.2.9"));
        assertFalse(Release.newer("0.2.0","0.2.0"));
        assertFalse(Release.newer("0.1.99","0.2.0"));
        assertFalse(Release.newer("0.3.0-rc1","0.2.0"));
    }
    @Test public void readsStableAsset() throws Exception {
        Release r=Release.parse(metadata().toString());
        assertEquals("0.10.0",r.version);
        assertEquals(100,r.size);
    }
    @Test public void ignoresUnpublishedBuilds() {
        for (String flag:new String[]{"draft","prerelease"})
            assertThrows(IOException.class,()->Release.parse(metadata().put(flag,true).toString()));
    }
    @Test public void requiresOfficialApkAndHash() throws JSONException {
        for (String key:new String[]{"name","digest","browser_download_url","size"}) {
            JSONObject r=metadata();
            r.getJSONArray("assets").getJSONObject(0).put(key,key.equals("size")?0:"https://other.invalid/app.apk");
            assertThrows(IOException.class,()->Release.parse(r.toString()));
        }
    }
    @Test public void metersBytesAndSpeed() {
        Meter meter=new Meter("720");
        meter.read("MM|250|1000|NA|4500000|NA|NA|downloading",(p,s)->{
            assertEquals(25,p);
            assertEquals("4.5 MB/s",s);
        });
        meter.read("MM|1000|1000|NA|NA|NA|NA|finished",(p,s)->assertEquals(99,p));
    }
    @Test public void metersHlsAndMultipleTracks() {
        Meter meter=new Meter("720+140");
        StringBuilder values=new StringBuilder();
        Meter.Listener collect=(p,s)->values.append(p).append('/');
        meter.read("MM|10|NA|NA|NA|NA|NA|downloading",collect);
        meter.read("MM|12|NA|160|32000|5|10|downloading",collect);
        meter.read("[download] garbage",collect);
        meter.read("MM|50|NA|NA|NA|10|10|finished",collect);
        meter.read("MM|10|20|NA|NA|NA|NA|downloading",collect);
        assertEquals("-1/25/50/75/",values.toString());
    }
}
