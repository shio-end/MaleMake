package com.shio.malemake;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.IntConsumer;

/** Checks are independent: a short response must never be reported as a bad signer. */
final class UpdateFile {
    static final class Rejected extends IOException {
        Rejected(String reason) { super(reason); }
    }

    // Omit the destination when rechecking a previously downloaded file.
    static void check(Release release, InputStream in, OutputStream out, IntConsumer report)
            throws IOException, InterruptedException {
        MessageDigest md;
        try { md=MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        long n=0;
        int last=-1;
        byte[] buf=new byte[65536];
        for (int len; (len=in.read(buf))!=-1;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            n+=len;
            if (n>release.size) throw new Rejected("size");
            if (out!=null) out.write(buf,0,len);
            md.update(buf,0,len);
            int percent=(int)(n*100/release.size);
            if (percent!=last && percent<100) report.accept(last=percent);
        }
        if (n!=release.size) throw new Rejected("size");
        byte[] expected=new byte[32];
        for (int i=0;i<expected.length;i++)
            expected[i]=(byte)Integer.parseInt(release.sha.substring(i*2,i*2+2),16);
        if (!MessageDigest.isEqual(md.digest(),expected)) throw new Rejected("digest");
        report.accept(100);
    }

    static void verifyIdentity(Release release, String pkg, String name, long code, long installedCode)
            throws Rejected {
        if (!BuildConfig.APPLICATION_ID.equals(pkg)) throw new Rejected("package");
        if (!release.version.equals(name) || code<=installedCode) throw new Rejected("version");
    }
}
