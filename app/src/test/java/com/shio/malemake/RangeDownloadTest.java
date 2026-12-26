package com.shio.malemake;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class RangeDownloadTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private static final int SIZE = 16*1024*1024+513;
    private static final byte[] data = new byte[SIZE];
    static {
        new Random(29).nextBytes(data);
        System.arraycopy(new byte[]{'f','t','y','p'},0,data,4,4);
    }
    private final CountDownLatch workers = new CountDownLatch(2);
    private final AtomicBoolean overlapped = new AtomicBoolean();
    private final AtomicInteger requests = new AtomicInteger();

    private class Response extends HttpURLConnection {
        private final String mode;
        private int start,end;
        Response(String mode) throws IOException {
            super(new URL("https://media.example/video.mp4"));
            this.mode=mode;
        }
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() {}
        @Override public int getResponseCode() throws IOException {
            requests.incrementAndGet();
            String[] pair=getRequestProperty("Range").substring(6).split("-");
            start=Integer.parseInt(pair[0]);
            end=Integer.parseInt(pair[1]);
            if (!"identity".equals(getRequestProperty("Accept-Encoding"))) throw new IOException();
            if (start==0) return mode.equals("ignore") ? 200 : 206;
            if (!"\"v1\"".equals(getRequestProperty("If-Range"))) throw new IOException();
            if (mode.equals("limited")) return 429;
            if (mode.equals("ok") || mode.equals("cancel")) {
                workers.countDown();
                try {
                    if (mode.equals("cancel")) Thread.sleep(10000);
                    if (workers.await(2,TimeUnit.SECONDS)) overlapped.set(true);
                } catch (InterruptedException e) { throw new InterruptedIOException(); }
            }
            return 206;
        }
        @Override public String getHeaderField(String key) {
            if (key.equals("Content-Range")) {
                long offset=mode.equals("offset") && start>0 ? start-1 : start;
                return "bytes "+offset+"-"+end+"/"+SIZE;
            }
            if (!key.equals("ETag")) return null;
            if (mode.equals("weak")) return "W/\"v1\"";
            if (mode.equals("missing")) return null;
            return start>0 && mode.equals("changed") ? "\"v2\"" : "\"v1\"";
        }
        @Override public long getContentLengthLong() { return end-start+1; }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream(data,start,end-start+1-(start>0 && mode.equals("short") ? 1 : 0));
        }
    }

    private File run(String mode) throws Exception {
        return new RangeDownload(()->new Response(mode)).download(tmp.getRoot(),8,(p,s)->{
            assertTrue(p>=0 && p<=99);
        });
    }
    @Test public void capsAndScalesByFileSize() {
        assertEquals(1,RangeDownload.workerCount(6_000_000,8));
        assertEquals(2,RangeDownload.workerCount(20_967_026,8));
        assertEquals(4,RangeDownload.workerCount(500_000_000,4));
        assertEquals(8,RangeDownload.workerCount(8_000_000_000L,99));
    }
    @Test public void parallelWritesAreByteExact() throws Exception {
        File result=run("ok");
        assertNotNull(result);
        assertTrue(overlapped.get());
        assertEquals(3,requests.get());
        assertArrayEquals(data,Files.readAllBytes(result.toPath()));
    }
    @Test public void refusesIncompleteOrInconsistentRanges() throws Exception {
        for(String mode:new String[]{"ignore","weak","missing","short","changed","offset"}) {
            assertNull(mode,run(mode));
            assertEquals(0,tmp.getRoot().list().length);
        }
    }
    @Test public void respectsServerBackoff() {
        assertThrows(RangeDownload.RateLimited.class,()->run("limited"));
        assertEquals(0,tmp.getRoot().list().length);
    }
    @Test public void cancelStopsWorkersAndRemovesPartialFile() throws Exception {
        AtomicReference<Throwable> result=new AtomicReference<>();
        Thread thread=new Thread(()->{
            try { run("cancel"); } catch (Throwable e) { result.set(e); }
        });
        thread.start();
        assertTrue(workers.await(5,TimeUnit.SECONDS));
        thread.interrupt();
        thread.join(3000);
        assertTrue(result.get() instanceof InterruptedException);
        assertEquals(0,tmp.getRoot().list().length);
    }
}
