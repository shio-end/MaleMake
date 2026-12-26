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
    private static volatile String state = "{}";
    private static volatile boolean busy;
    private NotificationManager notifications() { return getSystemService(NotificationManager.class); }

    static String status() { return state; }
    static void cancel() {
        Thread thread = worker;
        if (thread != null) thread.interrupt();
    }

    private static void update(String phase, String message, int progress) {
        state = "{\"phase\":\""+phase+"\",\"message\":"+JSONObject.quote(message)+",\"progress\":"+progress+"}";
    }

    static synchronized void start(Context ctx, Clip clip, int index) {
        if (busy || index < 0 || index >= clip.selectors.size()) return;
        busy = true;
        update("active","กำลังเริ่มดาวน์โหลด",-1);
        try {
            ctx.startForegroundService(new Intent(ctx,Transfer.class).putExtra("link",clip.link)
                    .putExtra("title",clip.title).putExtra("selector",clip.selectors.get(index)));
        } catch (RuntimeException e) {
            update("error","เริ่มดาวน์โหลดไม่ได้ กรุณาเปิดแอปแล้วลองใหม่",-1);
            busy = false;
        }
    }

    private Notification notification(String message,int progress) {
        PendingIntent view = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("MaleMake").setContentText(message).setOnlyAlertOnce(true)
            .setOngoing(true).setContentIntent(view).setProgress(100,Math.max(progress,0),progress<0).build();
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        notifications().createNotificationChannel(new NotificationChannel(CHANNEL,"ดาวน์โหลด",NotificationManager.IMPORTANCE_LOW));
        startForeground(ID,notification("กำลังเตรียมไฟล์",-1));
        worker = new Thread(() -> {
            File root = new File(getCacheDir(),"transfers");
            File dir = new File(root, UUID.randomUUID().toString());
            try {
                clean(root);
                if (!dir.mkdirs()) throw new IOException();
                File result = Engine.save(this,intent.getStringExtra("link"),intent.getStringExtra("selector"),dir,p -> {
                    update("active","กำลังดาวน์โหลด",p);
                    if (android.os.SystemClock.elapsedRealtime()-lastNotify>1100) {
                        notifications().notify(ID,notification("กำลังดาวน์โหลด",p));
                        lastNotify = android.os.SystemClock.elapsedRealtime();
                    }
                });
                if (Thread.interrupted()) throw new InterruptedException();
                update("active","กำลังบันทึกไฟล์",99);
                Library.publish(this,result,intent.getStringExtra("title"));
                update("done","บันทึกใน Download/MaleMake แล้ว",100);
            } catch (InterruptedException e) {
                update("cancelled","ยกเลิกแล้ว",-1);
            } catch (Exception e) {
                update("error",Engine.problem(e),-1);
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

    private long lastNotify;
    private static void clean(File file) {
        File[] files = file.listFiles();
        if (files!=null) for (File child : files) clean(child);
        file.delete();
    }
    @Override public void onTimeout(int startId, int type) { cancel(); stopSelf(startId); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
