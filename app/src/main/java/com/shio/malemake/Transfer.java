package com.shio.malemake;

import android.app.*;
import android.content.*;
import android.os.IBinder;
import org.json.JSONObject;
import java.io.*;
import java.util.UUID;

public final class Transfer extends Service {
    private static final String CHANNEL = "transfer";
    private static final int ID = 41;
    private static volatile Thread worker;
    private static volatile Snapshot state;
    private static final class Snapshot {
        final String phase,speed;
        final int message,progress;
        Snapshot(String phase,int message,int progress,String speed) {
            this.phase=phase;
            this.message=message;
            this.progress=progress;
            this.speed=speed;
        }
    }
    private static volatile boolean busy;
    private NotificationManager notifications() { return getSystemService(NotificationManager.class); }

    static boolean active() { return busy; }
    static String status(Context ctx) {
        Snapshot s=state;
        if (s==null) return "{}";
        return "{\"phase\":"+JSONObject.quote(s.phase)+",\"message\":"+JSONObject.quote(Lang.text(ctx,s.message))
                +",\"progress\":"+s.progress+",\"speed\":"+JSONObject.quote(s.speed)+"}";
    }
    static void cancel() {
        Thread thread = worker;
        if (thread != null) thread.interrupt();
    }

    private static void update(String phase, int message, int progress) {
        update(phase,message,progress,"");
    }
    private static void update(String phase, int message, int progress, String speed) {
        state = new Snapshot(phase,message,progress,speed);
    }

    static synchronized void start(Context ctx, Clip clip, int index) {
        if (busy || index < 0 || index >= clip.selectors.size()) return;
        busy = true;
        update("active",R.string.starting,-1);
        try {
            ctx.startForegroundService(new Intent(ctx,Transfer.class).putExtra("link",clip.link)
                    .putExtra("direct",clip.direct.get(index))
                    .putExtra("tracks",clip.biliResult==null?clip.pairs.get(index):null)
                    .putExtra("biliResult",clip.biliResult)
                    .putExtra("referer",clip.referer)
                    .putExtra("biliHeight",Bili.videoKey(clip.link)==null?0:
                            clip.view.optJSONArray("quality").optJSONObject(index).optInt("height"))
                    .putExtra("title",clip.title).putExtra("selector",clip.selectors.get(index)));
        } catch (RuntimeException e) {
            update("error",R.string.start_error,-1);
            busy = false;
        }
    }

    private Notification notification(int message,int progress,String speed,boolean active) {
        PendingIntent view = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setAction("com.shio.malemake.TRANSFER"),
                PendingIntent.FLAG_IMMUTABLE);
        String details = Lang.text(this,message)+(progress>=0 ? " "+progress+"%" : "")+(speed.isEmpty() ? "" : "  ·  "+speed);
        Notification.Builder b = new Notification.Builder(this,CHANNEL)
            .setSmallIcon(active ? android.R.drawable.stat_sys_download : android.R.drawable.stat_sys_download_done)
            .setContentTitle("MaleMake").setContentText(details).setOnlyAlertOnce(true)
            .setOngoing(active).setContentIntent(view).setAutoCancel(!active);
        if (active) {
            b.setProgress(100,Math.max(progress,0),progress<0);
            if (android.os.Build.VERSION.SDK_INT>=31)
                b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void post(int id,int text,int progress,String speed,boolean active) {
        NotificationManager nm=notifications();
        if (nm.areNotificationsEnabled()) nm.notify(id,notification(text,progress,speed,active));
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        notifications().createNotificationChannel(new NotificationChannel(CHANNEL,Lang.text(Transfer.this,R.string.downloads),NotificationManager.IMPORTANCE_LOW));
        notifications().cancel(ID+1);
        sentSpeed=false; lastNotify=0;
        startForeground(ID,notification(R.string.preparing,-1,"",true));
        worker = new Thread(() -> {
            File root = new File(getCacheDir(),"transfers");
            File dir = new File(root, UUID.randomUUID().toString());
            try {
                clean(root);
                if (!dir.mkdirs()) throw new IOException();
                File result = Engine.save(this,intent.getStringExtra("link"),intent.getStringExtra("selector"),
                        intent.getStringExtra("direct"),intent.getStringExtra("tracks"),intent.getStringExtra("biliResult"),intent.getStringExtra("referer"),dir,(p,speed) -> {
                    update("active",R.string.downloading,p,speed);
                    if (android.os.SystemClock.elapsedRealtime()-lastNotify>850 || (!sentSpeed && !speed.isEmpty())) {
                        post(ID,R.string.downloading,p,speed,true);
                        sentSpeed |= !speed.isEmpty();
                        lastNotify = android.os.SystemClock.elapsedRealtime();
                    }
                });
                if (Thread.interrupted()) throw new InterruptedException();
                verifyVideo(result,intent.getIntExtra("biliHeight",0),
                        intent.getStringExtra("selector").startsWith(DirectMedia.PREFIX));
                update("active",R.string.saving,99);
                post(ID,R.string.saving,99,"",true);
                Library.publish(this,result,intent.getStringExtra("title"));
                update("done",R.string.saved,100);
                post(ID+1,R.string.saved,100,"",false);
            } catch (InterruptedException e) {
                update("cancelled",R.string.cancelled,-1);
            } catch (Exception e) {
                update("error",Engine.problem(e),-1);
                post(ID+1,Engine.problem(e),-1,"",false);
            } finally {
                clean(dir);
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf(id);
                worker = null;
                busy = false;
            }
        },"transfer");
        worker.start();
        return START_NOT_STICKY;
    }

    // Format numbers can change when a site refreshes a playlist. Do not
    // publish a different resolution under the quality the user selected.
    private static void verifyVideo(File file,int expected,boolean direct) throws IOException {
        if (expected<=0 && !direct) return;
        android.media.MediaMetadataRetriever probe=new android.media.MediaMetadataRetriever();
        try {
            probe.setDataSource(file.getAbsolutePath());
            int h=Integer.parseInt(probe.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            int w=Integer.parseInt(probe.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            if (h<=0 || w<=0) throw new IOException("invalid media");
            if (expected>0 && Math.min(h,w)!=expected) throw new IOException("bilichanged");
        } catch (RuntimeException unreadable) {
            throw new IOException("invalid media",unreadable);
        } finally { probe.release(); }
    }

    private boolean sentSpeed;
    private long lastNotify;
    private static void clean(File file) {
        File[] files = file.listFiles();
        if (files!=null) for (File child : files) clean(child);
        file.delete();
    }
    @Override public void onTimeout(int startId, int type) { cancel(); stopSelf(startId); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
