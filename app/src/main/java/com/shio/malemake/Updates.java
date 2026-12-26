package com.shio.malemake;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import androidx.core.content.FileProvider;
import org.jsoup.Jsoup;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;

final class Updates {
    static final String ACTION="com.shio.malemake.UPDATE";
    static final int ID=72;
    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("updates",Context.MODE_PRIVATE);
    }
    static boolean auto(Context ctx) { return prefs(ctx).getBoolean("auto",true); }
    static Release cached(Context ctx) {
        try {
            Release r=Release.parse(prefs(ctx).getString("release",""));
            if (Release.newer(r.version,BuildConfig.VERSION_NAME)) return r;
        } catch (Exception ignored) { }
        return null;
    }
    static synchronized Release check(Context ctx,boolean force) throws Exception {
        SharedPreferences p=prefs(ctx);
        long now=System.currentTimeMillis(), age=now-p.getLong("last",0);
        if (!force && age>=0 && age<TimeUnit.HOURS.toMillis(6)) return cached(ctx);
        String raw=Jsoup.connect(Release.API).followRedirects(false).ignoreContentType(true)
            .userAgent("MaleMake/"+BuildConfig.VERSION_NAME).header("Accept","application/vnd.github+json")
            .timeout(15000).maxBodySize(256*1024).execute().body();
        Release r=Release.parse(raw);
        p.edit().putLong("last",now).putString("release",raw).apply();
        return Release.newer(r.version,BuildConfig.VERSION_NAME) ? r : null;
    }

    @android.annotation.SuppressLint("MissingPermission")
    static void notifyAvailable(Context ctx,Release r) {
        NotificationManager nm=ctx.getSystemService(NotificationManager.class);
        if (r==null || !auto(ctx) || !nm.areNotificationsEnabled()
                || prefs(ctx).getString("notified","").equals(r.version)) return;
        nm.createNotificationChannel(new NotificationChannel("updates","อัปเดตแอป",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent tap=PendingIntent.getActivity(ctx,ID,new Intent(ctx,MainActivity.class)
                .setAction(ACTION),PendingIntent.FLAG_IMMUTABLE);
        nm.notify(ID,new Notification.Builder(ctx,"updates")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("MaleMake "+r.version+" พร้อมให้อัปเดต")
                .setContentText("แตะเพื่อดูและติดตั้งรุ่นใหม่จาก GitHub").setContentIntent(tap).setAutoCancel(true).build());
        prefs(ctx).edit().putString("notified",r.version).apply();
    }

    // The API supplies a digest. Android signing identity must also match the installed package.
    static synchronized File download(Context ctx,Release r,IntConsumer report) throws Exception {
        File dir=new File(ctx.getCacheDir(),"updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
        File file=new File(dir,"release.apk");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        HttpsURLConnection conn=(HttpsURLConnection)new URL(r.url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("Accept-Encoding","identity");
        boolean ok=false;
        try {
            if (conn.getResponseCode()!=200) throw new IOException();
            long n=0;
            int last=-1;
            try (InputStream in=conn.getInputStream(); FileOutputStream out=new FileOutputStream(file)) {
                byte[] buf=new byte[65536];
                for (int len; (len=in.read(buf))!=-1;) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    n+=len;
                    if (n>r.size) throw new IOException();
                    out.write(buf,0,len);
                    md.update(buf,0,len);
                    int percent=(int)(n*100/r.size);
                    if (percent!=last) report.accept(last=percent);
                }
            }
            String hash=new java.math.BigInteger(1,md.digest()).toString(16);
            if (n!=r.size || !String.format(java.util.Locale.ROOT,"%64s",hash).replace(' ','0').equals(r.sha))
                throw new SecurityException();
            PackageManager pm=ctx.getPackageManager();
            PackageInfo apk=pm.getPackageArchiveInfo(file.getPath(),PackageManager.GET_SIGNING_CERTIFICATES);
            PackageInfo installed=pm.getPackageInfo(ctx.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
            if (apk==null || !ctx.getPackageName().equals(apk.packageName) || !r.version.equals(apk.versionName)
                    || apk.getLongVersionCode()<=installed.getLongVersionCode() || apk.signingInfo==null
                    || !Arrays.equals(apk.signingInfo.getApkContentsSigners(),installed.signingInfo.getApkContentsSigners()))
                throw new SecurityException();
            ok=true;
            return file;
        } finally {
            conn.disconnect();
            if (!ok) file.delete();
        }
    }

    static Intent installer(Context ctx,File file) {
        Uri uri=FileProvider.getUriForFile(ctx,ctx.getPackageName()+".updates",file);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
