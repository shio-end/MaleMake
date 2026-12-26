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

    static boolean active() { return busy; }
    static String status() { return state; }
    static void cancel() {
        Thread thread = worker;
        if (thread != null) thread.interrupt();
    }

    private static void update(String phase, String message, int progress) {
        update(phase,message,progress,"");
    }
    private static void update(String phase, String message, int progress, String speed) {
        state = "{\"phase\":\""+phase+"\",\"message\":"+JSONObject.quote(message)+",\"progress\":"+progress+",\"speed\":"+JSONObject.quote(speed)+"}";
    }

    static synchronized void start(Context ctx, Clip clip, int index) {
        if (busy || index < 0 || index >= clip.selectors.size()) return;
        busy = true;
        update("active","กำลังเริ่มดาวน์โหลด",-1);
        try {
            ctx.startForegroundService(new Intent(ctx,Transfer.class).putExtra("link",clip.link)
                    .putExtra("direct",clip.direct.get(index))
                    .putExtra("title",clip.title).putExtra("selector",clip.selectors.get(index)));
        } catch (RuntimeException e) {
            update("error","เริ่มดาวน์โหลดไม่ได้ กรุณาเปิดแอปแล้วลองใหม่",-1);
            busy = false;
        }
    }

    private Notification notification(String message,int progress,String speed,boolean active) {
        PendingIntent view = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setAction("com.shio.malemake.TRANSFER"),
                PendingIntent.FLAG_IMMUTABLE);
        String details = message+(progress>=0 ? " "+progress+"%" : "")+(speed.isEmpty() ? "" : "  ·  "+speed);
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
    private void post(int id,String text,int progress,String speed,boolean active) {
        NotificationManager nm=notifications();
        if (nm.areNotificationsEnabled()) nm.notify(id,notification(text,progress,speed,active));
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        notifications().createNotificationChannel(new NotificationChannel(CHANNEL,"ดาวน์โหลด",NotificationManager.IMPORTANCE_LOW));
        notifications().cancel(ID+1);
        sentSpeed=false; lastNotify=0;
        startForeground(ID,notification("กำลังเตรียมไฟล์",-1,"",true));
        worker = new Thread(() -> {
            File root = new File(getCacheDir(),"transfers");
            File dir = new File(root, UUID.randomUUID().toString());
            try {
                clean(root);
                if (!dir.mkdirs()) throw new IOException();
                File result = Engine.save(this,intent.getStringExtra("link"),intent.getStringExtra("selector"),
                        intent.getStringExtra("direct"),dir,(p,speed) -> {
                    update("active","กำลังดาวน์โหลด",p,speed);
                    if (android.os.SystemClock.elapsedRealtime()-lastNotify>850 || (!sentSpeed && !speed.isEmpty())) {
                        post(ID,"กำลังดาวน์โหลด",p,speed,true);
                        sentSpeed |= !speed.isEmpty();
                        lastNotify = android.os.SystemClock.elapsedRealtime();
                    }
                });
                if (Thread.interrupted()) throw new InterruptedException();
                update("active","กำลังบันทึกไฟล์",99);
                post(ID,"กำลังบันทึกไฟล์",99,"",true);
                Library.publish(this,result,intent.getStringExtra("title"));
                update("done","บันทึกใน Download/MalaMake แล้ว",100);
                post(ID+1,"บันทึกใน Download/MalaMake แล้ว",100,"",false);
            } catch (InterruptedException e) {
                update("cancelled","ยกเลิกแล้ว",-1);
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
