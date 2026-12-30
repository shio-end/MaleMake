package com.shio.malemake;

import java.io.*;
import java.net.*;
import java.util.Locale;
import org.json.*;
import org.jsoup.Jsoup;

/** Check a bounded prefix before offering standalone files, even without a filename suffix. */
final class DirectMedia {
    static final String PREFIX="mm-file-";
    static final class Probe {
        final Clip clip;
        final WebVideo page;
        final String stream;
        Probe(Clip clip,WebVideo page) { this.clip=clip; this.page=page; this.stream=null; }
        Probe(String stream) { this.clip=null; this.page=null; this.stream=stream; }
    }

    static String origin(String page) {
        return WebVideo.remote(page) ? "https://"+URI.create(page).getHost()+"/" : null;
    }

    private static HttpURLConnection connect(String url,String referer) throws IOException {
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept-Encoding","identity");
        if (referer!=null) connection.setRequestProperty("Referer",referer);
        return connection;
    }

    static String type(byte[] b,String mime,String path) {
        if (b.length<12 || mime.startsWith("audio/")) return null;
        if (b[4]=='f' && b[5]=='t' && b[6]=='y' && b[7]=='p') {
            String brand=new String(b,8,4,java.nio.charset.StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
            if (brand.matches("m4a |m4b |avif|avis|heic|heix|mif1|msf1|hevc")) return null;
            if (path.endsWith(".mov") || brand.equals("qt  ")) return "mov";
            if (path.endsWith(".m4v")) return "m4v";
            return "mp4";
        }
        if (b[0]==0x1a && b[1]==0x45 && b[2]==(byte)0xdf && b[3]==(byte)0xa3)
            return path.endsWith(".mkv") || mime.contains("matroska") ? "mkv" : "webm";
        return null;
    }

    static Clip file(String url,String mime,long size,byte[] header,String referer) throws JSONException {
        URI uri=URI.create(url);
        String path=uri.getPath();
        String ext=type(header,mime.toLowerCase(Locale.ROOT),path.toLowerCase(Locale.ROOT));
        if (ext==null || !WebVideo.remote(url)) return null;
        String name=path.substring(path.lastIndexOf('/')+1).replaceFirst("(?i)\\.(?:mp4|mov|m4v|mkv|webm)$","");
        JSONObject data=new JSONObject().put("title",name.isEmpty()?uri.getHost():name)
                .put("format_id",PREFIX+ext).put("protocol","https").put("url",url).put("ext",ext);
        if (size>0) data.put("filesize",size);
        Clip clip=new Clip(url,data);
        clip.direct.set(0,url);
        clip.referer=referer;
        clip.view.put("source","file");
        return clip;
    }

    static Probe probe(String url,String referer,boolean readPage) throws Exception {
        for (int hop=0;hop<5;hop++) {
            if (Thread.interrupted()) throw new InterruptedException();
            if (AdBlock.ad(url)) throw new IOException("ad");
            if (!WebVideo.publicHost(url)) throw new IOException("invalid media");
            HttpURLConnection connection=connect(url,referer);
            try {
                if (!readPage) connection.setRequestProperty("Range","bytes=0-8191");
                int code=connection.getResponseCode();
                if (code==429 || code==503) throw new RangeDownload.RateLimited();
                if (code==401 || code==403) throw new IOException("restricted");
                if (code==301 || code==302 || code==303 || code==307 || code==308) {
                    String next=connection.getHeaderField("Location");
                    if (next==null) break;
                    url=URI.create(url).resolve(next).toString();
                    continue;
                }
                if (code!=200 && code!=206) break;
                String mime=String.valueOf(connection.getContentType()).toLowerCase(Locale.ROOT);
                long size=connection.getContentLengthLong();
                if (code==206) {
                    String range=String.valueOf(connection.getHeaderField("Content-Range"));
                    if (!range.matches("bytes 0-[0-9]+/[0-9]{1,18}")) break;
                    size=Long.parseLong(range.substring(range.indexOf('/')+1));
                }
                try (BufferedInputStream in=new BufferedInputStream(connection.getInputStream())) {
                    in.mark(32);
                    byte[] header=new byte[12];
                    new DataInputStream(in).readFully(header);
                    Clip clip=file(url,mime,size,header,referer);
                    if (clip!=null) return new Probe(clip,null);
                    String prefix=new String(header,java.nio.charset.StandardCharsets.US_ASCII);
                    if (readPage && (prefix.startsWith("#EXTM3U") || prefix.startsWith("<MPD")
                            || (mime.contains("dash+xml") && prefix.startsWith("<?xml")))) return new Probe(url);
                    if (!readPage || !WebVideo.pageAllowed(url) ||
                            (!mime.contains("html") && !mime.startsWith("text/plain"))) break;
                    in.reset();
                    ByteArrayOutputStream html=new ByteArrayOutputStream();
                    byte[] buffer=new byte[16384];
                    while (html.size()<1024*1024) {
                        if (Thread.interrupted()) throw new InterruptedException();
                        int n=in.read(buffer);
                        if (n<0) break;
                        html.write(buffer,0,n);
                    }
                    return new Probe(null,WebVideo.fromPage(url,
                            Jsoup.parse(new ByteArrayInputStream(html.toByteArray()),null,url)));
                }
            } finally { connection.disconnect(); }
        }
        throw new IOException("invalid media");
    }

    static File save(String url,String selector,String referer,File dir,int parallel,Meter.Listener report)
            throws IOException,InterruptedException {
        if (!selector.matches("mm-file-(mp4|webm|m4v|mov|mkv)") || !WebVideo.publicHost(url)
                || (referer!=null && !referer.equals(origin(referer)))) throw new IOException("invalid media");
        String ext=selector.substring(PREFIX.length());
        if (ext.equals("mp4") && parallel>1) {
            File accelerated=new RangeDownload(() -> connect(url,referer)).download(dir,parallel,report);
            if (accelerated!=null) return accelerated;
        }
        if (Thread.interrupted()) throw new InterruptedException();
        return SiteDownload.single(connect(url,referer),dir,report,ext);
    }
}
