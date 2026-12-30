package com.shio.malemake;

import org.json.*;
import org.junit.Test;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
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
    private Release file(byte[] bytes) throws Exception {
        JSONObject r=metadata();
        byte[] sha=MessageDigest.getInstance("SHA-256").digest(bytes);
        r.getJSONArray("assets").getJSONObject(0).put("size",bytes.length)
                .put("digest","sha256:"+HexFormat.of().formatHex(sha));
        return Release.parse(r.toString());
    }

    @Test public void preservesExactlyTheVerifiedBytes() throws Exception {
        byte[] data=new byte[196609];
        new Random(42).nextBytes(data);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        List<Integer> progress=new ArrayList<>();
        UpdateFile.check(file(data),new ByteArrayInputStream(data),out,progress::add);
        assertEquals(List.of(33,66,99,100),progress);
        assertArrayEquals(data,out.toByteArray());
        UpdateFile.check(file(data),new ByteArrayInputStream(data),null,p -> {});
    }

    @Test public void rejectsTruncatedAndOversizeFilesSeparatelyFromCorruption() throws Exception {
        Release r=file(new byte[]{1,2,3});
        for (byte[] data:new byte[][]{{1,2},{1,2,3,4},{1,2,0}}) {
            UpdateFile.Rejected e=assertThrows(UpdateFile.Rejected.class,() ->
                UpdateFile.check(r,new ByteArrayInputStream(data),null,p -> assertTrue(p<100)));
            assertEquals(data.length==3?"digest":"size",e.getMessage());
        }
    }

    @Test public void requiresSamePackageNewCodeAndAnnouncedVersion() throws Exception {
        Release r=Release.parse(metadata().toString());
        String pkg="com.shio.malemake.preview";
        UpdateFile.verifyIdentity(r,pkg,"0.10.0",7,6);
        assertEquals("package",assertThrows(UpdateFile.Rejected.class,() ->
            UpdateFile.verifyIdentity(r,"other.package","0.10.0",7,6)).getMessage());
        assertEquals("version",assertThrows(UpdateFile.Rejected.class,() ->
            UpdateFile.verifyIdentity(r,pkg,"0.11.0",7,6)).getMessage());
        for (long code:new long[]{5,6})
            assertEquals("version",assertThrows(UpdateFile.Rejected.class,() ->
                UpdateFile.verifyIdentity(r,pkg,"0.10.0",code,6)).getMessage());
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
