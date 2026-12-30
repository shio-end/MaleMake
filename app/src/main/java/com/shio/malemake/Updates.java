package com.shio.malemake;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.os.storage.StorageManager;
import org.jsoup.Jsoup;
import java.io.*;
import java.net.*;
import java.util.HashSet;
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
    static boolean auto(Context ctx) { return prefs(ctx).getBoolean("auto",false); }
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
        nm.createNotificationChannel(new NotificationChannel("updates",Lang.text(ctx,R.string.app_updates),NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent tap=PendingIntent.getActivity(ctx,ID,new Intent(ctx,MainActivity.class)
                .setAction(ACTION),PendingIntent.FLAG_IMMUTABLE);
        nm.notify(ID,new Notification.Builder(ctx,"updates")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(Lang.text(ctx,R.string.update_available,r.version))
                .setContentText(Lang.text(ctx,R.string.update_prompt)).setContentIntent(tap).setAutoCancel(true).build());
        prefs(ctx).edit().putString("notified",r.version).apply();
    }

    // Validate bytes and the signing identity independently before creating an install session.
    static synchronized File download(Context ctx, Release r, IntConsumer report) throws Exception {
        File dir=new File(ctx.getCacheDir(),"updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new UpdateFile.Rejected("storage");
        File file=new File(dir,Release.filename(r.version));
        File[] existing=dir.listFiles();
        if (existing!=null) for (File old:existing)
            if (!old.equals(file) && (old.getName().endsWith(".part") || old.getName().endsWith(".apk")))
                old.delete();
        // A previously verified download can survive a permission prompt or a cancelled install.
        // Always verify it from disk again before use.
        if (file.isFile() && file.length()==r.size) {
            try (InputStream in=new FileInputStream(file)) {
                UpdateFile.check(r,in,null,p -> {});
            } catch (IOException e) {
                if (!file.delete()) throw new UpdateFile.Rejected("storage");
            }
            if (file.exists()) {
                verifyArchive(ctx,r,file);
                return file;
            }
        }

        HttpsURLConnection conn=(HttpsURLConnection)new URL(r.url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("Accept-Encoding","identity");
        conn.setRequestProperty("User-Agent","MaleMake/"+BuildConfig.VERSION_NAME);
        try {
            if (conn.getResponseCode()!=200 || !"https".equals(conn.getURL().getProtocol()))
                throw new IOException();
            try (InputStream in=conn.getInputStream()) {
                return stage(ctx,r,in,report);
            }
        } finally { conn.disconnect(); }
    }

    static File stage(Context ctx, Release r, InputStream in, IntConsumer report) throws Exception {
        File dir=new File(ctx.getCacheDir(),"updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new UpdateFile.Rejected("storage");
        File file=new File(dir,Release.filename(r.version));
        StorageManager storage=ctx.getSystemService(StorageManager.class);
        if (storage.getAllocatableBytes(storage.getUuidForPath(dir))<r.size)
            throw new UpdateFile.Rejected("storage");
        File tmp=File.createTempFile("download-", ".part", dir);
        boolean ok=false;
        try {
            try (FileOutputStream out=new FileOutputStream(tmp)) {
                UpdateFile.check(r,in,out,report);
            } catch (EOFException e) { throw new UpdateFile.Rejected("size"); }
            if (!tmp.setReadOnly() || !tmp.renameTo(file)) throw new UpdateFile.Rejected("storage");
            verifyArchive(ctx,r,file);
            ok=true;
            return file;
        } finally {
            if (!ok) {
                tmp.delete();
                file.delete();
            }
        }
    }

    static void verifyArchive(Context ctx,Release r,File file) throws Exception {
        PackageManager pm=ctx.getPackageManager();
        PackageInfo apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if (apk==null) throw new UpdateFile.Rejected("archive");
        PackageInfo installed=pm.getPackageInfo(ctx.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        UpdateFile.verifyIdentity(r,apk.packageName,apk.versionName,apk.getLongVersionCode(),installed.getLongVersionCode());
        if (apk.signingInfo==null || installed.signingInfo==null) throw new UpdateFile.Rejected("unverified");
        Signature[] a=apk.signingInfo.getApkContentsSigners();
        Signature[] b=installed.signingInfo.getApkContentsSigners();
        if (a==null || b==null || a.length==0 || b.length==0) throw new UpdateFile.Rejected("unverified");
        if (a.length!=b.length || !new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))
            throw new UpdateFile.Rejected("signer");
    }

    // Android receives a complete base APK, without a file manager or MIME resolver.
    static void install(Context ctx,Release r,File file) throws Exception {
        PackageInstaller installer=ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        params.setSize(r.size);
        if (Build.VERSION.SDK_INT>=31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id=installer.createSession(params);
        boolean submitted=false;
        try (PackageInstaller.Session session=installer.openSession(id)) {
            // Permission settings can leave the activity paused. Recheck the actual
            // bytes copied to the session, including on a retry after cancellation.
            try (InputStream in=new FileInputStream(file);
                 OutputStream out=session.openWrite("base.apk",0,r.size)) {
                UpdateFile.check(r,in,out,p -> {});
                session.fsync(out);
            }
            // PackageInstaller supplies status and the system confirmation Intent.
            Intent result=new Intent(ctx,InstallResult.class);
            int flags=PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT>=31) flags|=PendingIntent.FLAG_MUTABLE;
            PendingIntent callback=PendingIntent.getBroadcast(ctx,id,result,flags);
            session.commit(callback.getIntentSender());
            submitted=true;
        } finally {
            if (!submitted) installer.abandonSession(id);
        }
    }
}
