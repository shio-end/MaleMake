package com.shio.malemake;

import org.json.*;
import java.io.IOException;
import java.util.regex.Pattern;

final class Release {
    static final String REPO="shio-end/MaleMake";
    static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    static final Pattern VERSION=Pattern.compile("[0-9]{1,7}\\.[0-9]{1,7}\\.[0-9]{1,7}");
    final String version, url, sha;
    final long size;

    private Release(String version, String url, String sha, long size) {
        this.version=version;
        this.url=url;
        this.sha=sha;
        this.size=size;
    }

    static boolean newer(String version, String installed) {
        if (!VERSION.matcher(version).matches() || !VERSION.matcher(installed).matches()) return false;
        String[] a=version.split("[.]"), b=installed.split("[.]");
        for (int i=0; i<3; i++) {
            int diff=Integer.parseInt(a[i])-Integer.parseInt(b[i]);
            if (diff!=0) return diff>0;
        }
        return false;
    }

    static String filename(String version) { return "MaleMake-"+version+".apk"; }

    static Release parse(String raw) throws JSONException, IOException {
        JSONObject r = new JSONObject(raw);
        String tag = r.getString("tag_name");
        if (r.getBoolean("draft") || r.getBoolean("prerelease") || !tag.startsWith("v")
                || !VERSION.matcher(tag.substring(1)).matches()) throw new IOException();
        String version=tag.substring(1);
        String apk=filename(version);
        String url="https://github.com/"+REPO+"/releases/download/"+tag+"/"+apk;
        JSONArray assets=r.getJSONArray("assets");
        for (int i=0;i<assets.length();i++) {
            JSONObject asset=assets.getJSONObject(i);
            if (!apk.equals(asset.getString("name")) || !url.equals(asset.getString("browser_download_url"))) continue;
            long size=asset.getLong("size");
            String hash=asset.optString("digest");
            if (hash.matches("sha256:[0-9a-f]{64}") && size>0 && size<=512L*1024*1024)
                return new Release(version,url,hash.substring(7),size);
        }
        throw new IOException();
    }
}
