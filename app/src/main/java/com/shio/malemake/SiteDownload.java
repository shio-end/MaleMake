package com.shio.malemake;

import java.io.*;
import java.net.*;

/** Use only the approved player URL. Re-extracting the page would lose the user's web session. */
final class SiteDownload {
    static File save(String page,String selector,String url,File dir,int parallel,Meter.Listener report)
            throws IOException,InterruptedException {
        int height=SiteVideo.height(page,url);
        if (height==0 || !selector.equals("site-"+height)) throw new IOException("siteMedia");
        File accelerated=RangeDownload.tryMp4(url,dir,parallel,report);
        if (accelerated!=null) return accelerated;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return single((HttpURLConnection)new URL(url).openConnection(),dir,report);
    }

    static File single(HttpURLConnection conn,File dir,Meter.Listener report)
            throws IOException,InterruptedException {
        return single(conn,dir,report,"mp4");
    }

    static File single(HttpURLConnection conn,File dir,Meter.Listener report,String ext)
            throws IOException,InterruptedException {
        File part=new File(dir,"site.part");
        File result=new File(dir,"clip."+ext);
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(18000);
            conn.setRequestProperty("Accept-Encoding","identity");
            int code=conn.getResponseCode();
            if (code==429 || code==503) throw new RangeDownload.RateLimited();
            if (code==401 || code==403 || code==404 || code==410 || (code>=300 && code<400))
                throw new IOException("siteDenied");
            if (code!=200) throw new IOException("siteMedia");
            long size=conn.getContentLengthLong();
            try (DataInputStream in=new DataInputStream(conn.getInputStream());
                 OutputStream out=new FileOutputStream(part)) {
                byte[] buffer=new byte[128*1024];
                in.readFully(buffer,0,12);
                if (!ext.equals(DirectMedia.type(buffer,String.valueOf(conn.getContentType()),"clip."+ext)))
                    throw new IOException("siteMedia");
                out.write(buffer,0,12);
                long n=12, last=0, before=System.nanoTime();
                while (true) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    int count=in.read(buffer);
                    if (count==-1) break;
                    out.write(buffer,0,count);
                    n+=count;
                    long now=System.nanoTime();
                    if (now-before>=400000000L) {
                        report.onProgress(size>0?(int)Math.min(99,n*100/size):-1,
                                Meter.speed((n-last)*1e9/(now-before)));
                        before=now;
                        last=n;
                    }
                }
                if (n<=12 || (size>=0 && size!=n)) throw new IOException("siteMedia");
            }
            if (!part.renameTo(result)) throw new IOException();
            return result;
        } finally {
            conn.disconnect();
            if (part.exists()) part.delete();
        }
    }
}
