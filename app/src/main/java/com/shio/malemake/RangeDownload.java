package com.shio.malemake;

import java.io.*;
import java.net.*;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Download a public progressive MP4 only if all responses identify the same revision. */
final class RangeDownload {
    static final int MAX_WORKERS = 8;
    static final int PROBE = 65536;
    static final int MIN_SIZE = 4 * 1024 * 1024;
    private static final Pattern HEADER = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d{1,18})");
    private final Set<HttpURLConnection> connections = ConcurrentHashMap.newKeySet();
    private final AtomicLong received = new AtomicLong();
    private final Source source;
    private long total;
    private String validator;
    private volatile boolean stopped;

    interface Source { HttpURLConnection open() throws IOException; }
    RangeDownload(Source source) { this.source = source; }

    static File tryMp4(String url, File dir, int workers, Meter.Listener progress)
            throws IOException, InterruptedException {
        if (url==null || workers<=1 || !Clip.web(url)) return null;
        URL media = new URL(url);
        return new RangeDownload(() -> (HttpURLConnection) media.openConnection())
                .download(dir,workers,progress);
    }

    private static String validator(HttpURLConnection c) {
        String etag = c.getHeaderField("ETag");
        if (etag != null) return etag.matches("\"[^\"\\r\\n]*\"") ? etag : null;
        // If-Range permits a date only when it can act as a strong validator.
        long modified=c.getLastModified();
        return modified>0 && c.getDate()-modified>=60000 ? c.getHeaderField("Last-Modified") : null;
    }

    private static void checkRunning() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private void fetch(RandomAccessFile out, long start, long end) throws IOException, InterruptedException {
        checkRunning();
        HttpURLConnection conn=source.open();
        connections.add(conn);
        try {
            checkRunning();
            if (stopped) throw new InterruptedException();
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(18000);
            conn.setRequestProperty("Range","bytes="+start+"-"+end);
            conn.setRequestProperty("Accept-Encoding","identity");
            if (start>0) conn.setRequestProperty("If-Range",validator);
            int status=conn.getResponseCode();
            if (status==429 || (status==503 && conn.getHeaderField("Retry-After")!=null))
                throw new RateLimited();
            String encoding=conn.getContentEncoding();
            if (status!=206 || (encoding!=null && !"identity".equalsIgnoreCase(encoding)))
                throw new IOException("range");
            Matcher range=HEADER.matcher(String.valueOf(conn.getHeaderField("Content-Range")));
            long length=conn.getContentLengthLong();
            if (!range.matches() || !Long.toString(start).equals(range.group(1))
                    || !Long.toString(end).equals(range.group(2)) || (length>=0 && length!=end-start+1))
                throw new IOException("range");
            long size=Long.parseLong(range.group(3));
            if (start==0) {
                total=size;
                validator=validator(conn);
                if (validator==null || total<MIN_SIZE) throw new IOException("range");
            } else if (size!=total || !validator.equals(validator(conn))) {
                throw new IOException("changed");
            }
            out.seek(start);
            try (InputStream input=conn.getInputStream()) {
                byte[] buffer=new byte[128*1024];
                for (long left=end-start+1; left>0;) {
                    checkRunning();
                    int n=input.read(buffer,0,(int)Math.min(left,buffer.length));
                    if (n<0) throw new EOFException();
                    out.write(buffer,0,n);
                    received.addAndGet(n);
                    left-=n;
                }
                if (input.read()!=-1) throw new IOException("overflow");
            }
        } finally {
            connections.remove(conn);
            conn.disconnect();
        }
    }

    static final class RateLimited extends IOException { }

    static int workerCount(long size,int limit) {
        return (int)Math.max(1,Math.min(Math.min(MAX_WORKERS,limit),size/(8*1024*1024)));
    }

    // Conservative upper bound for speculative writes. Never reclaim another app's cache.
    @SuppressWarnings("UsableSpace")
    File download(File dir,int workers,Meter.Listener progress) throws InterruptedException, IOException {
        File part=new File(dir,"range.part");
        boolean success=false;
        long before=System.nanoTime();
        try {
            try (RandomAccessFile probe=new RandomAccessFile(part,"rw")) {
                probe.setLength(0);
                fetch(probe,0,PROBE-1);
                probe.seek(4);
                if (probe.readInt()!=0x66747970 || total>dir.getUsableSpace()) return null;
            }
            int count=workerCount(total,workers);
            transfer(part,count,before,progress);
            checkRunning();
            if (received.get()!=total || part.length()!=total) return null;
            File result=new File(dir,"clip.mp4");
            if (!part.renameTo(result)) return null;
            success=true;
            return result;
        } catch (RateLimited rate) {
            throw rate;
        } catch (IOException unsupported) {
            checkRunning();
            return null; // A fresh yt-dlp request will handle redirects, credentials or non-range servers.
        } finally {
            if (!success) part.delete();
        }
    }

    private void transfer(File file,int count,long before,Meter.Listener progress)
            throws InterruptedException, IOException {
        long span=Math.min(32L*1024*1024,(total-PROBE+count-1)/count);
        AtomicLong next=new AtomicLong(PROBE);
        ExecutorService pool=Executors.newFixedThreadPool(count);
        CompletionService<Void> completed=new ExecutorCompletionService<>(pool);
        try {
            for (int i=0;i<count;i++) completed.submit(() -> {
                try (RandomAccessFile out=new RandomAccessFile(file,"rw")) {
                    for (long offset; (offset=next.getAndAdd(span))<total;)
                        fetch(out,offset,Math.min(total,offset+span)-1);
                }
                return null;
            });
            long last=0;
            for (int remaining=count; remaining>0;) {
                Future<Void> done=completed.poll(400,TimeUnit.MILLISECONDS);
                if (done!=null) {
                    done.get();
                    remaining--;
                }
                long now=System.nanoTime(), bytes=received.get();
                if (now-before>=400000000L || (remaining==0 && bytes>last)) {
                    double speed=(bytes-last)*1e9/Math.max(1,now-before);
                    progress.onProgress(Math.min(99,(int)(bytes*100.0/total)), Meter.speed(speed));
                    before=now;
                    last=bytes;
                }
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RateLimited rate) throw rate;
            throw new IOException(e.getCause());
        } finally {
            stopped=true;
            pool.shutdownNow();
            for (HttpURLConnection conn:connections) conn.disconnect();
            if (!pool.awaitTermination(20,TimeUnit.SECONDS)) throw new InterruptedException();
        }
    }
}
