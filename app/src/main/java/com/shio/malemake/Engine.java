package com.shio.malemake;

import android.content.Context;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.*;
import org.json.JSONObject;
import java.io.*;
import java.util.Locale;

import kotlin.Unit;

final class Engine {
    private static boolean ready;

    private static synchronized void init(Context ctx) throws Exception {
        if (ready) return;
        // The library extracts its bundled script only once. Refresh it after an APK upgrade.
        File script = new File(ctx.getNoBackupFilesDir(),"youtubedl-android/yt-dlp/yt-dlp");
        if (script.isFile() && script.lastModified() < ctx.getPackageManager()
                .getPackageInfo(ctx.getPackageName(),0).lastUpdateTime && !script.delete()) {
            throw new IOException("initialize");
        }
        YoutubeDL.getInstance().init(ctx);
        FFmpeg.getInstance().init(ctx);
        ready = true;
    }

    private static YoutubeDLRequest request(Context ctx, String link) throws Exception {
        if (!Clip.web(link)) throw new IllegalArgumentException("url");
        init(ctx);
        return configure(new YoutubeDLRequest(link));
    }

    private static YoutubeDLRequest configure(YoutubeDLRequest req) {
        return req
                .addOption("--ignore-config").addOption("--no-playlist")
                .addOption("--playlist-end",1).addOption("--socket-timeout",18)
                .addOption("--extractor-retries",1).addOption("--retries",2)
                .addOption("--no-warnings").addOption("--no-colors");
    }

    static Clip inspect(Context ctx, String link) throws Exception {
        if (!Clip.web(link)) throw new IllegalArgumentException("url");
        if (Clip.landing(link)) throw new IllegalArgumentException("single");
        String fairy = Fairy.episode(link);
        if (fairy != null) return Fairy.inspect(fairy, Fairy::read);
        String episode = Aki.episode(link);
        if (episode != null) link = Aki.resolve(episode, Aki::read);
        YoutubeDLRequest req = request(ctx,link).addOption("--simulate").addOption("--dump-single-json");
        String json = YoutubeDL.getInstance().execute(req).getOut();
        JSONObject data = new JSONObject(json);
        return episode == null ? new Clip(link,data) : Aki.original(link,data);
    }

    static File save(Context ctx, String link, String selector, String direct, File dir, Meter.Listener report) throws Exception {
        if (!selector.matches("[a-zA-Z0-9_.-]+(\\+[a-zA-Z0-9_.-]+)?")) throw new IllegalArgumentException();
        int parallel=ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getInt("parallel",RangeDownload.MAX_WORKERS);
        if (SiteVideo.id(link)!=null)
            return SiteDownload.save(link,selector,direct,dir,parallel,report);
        File accelerated=RangeDownload.tryMp4(direct,dir,parallel,report);
        if (accelerated!=null) return accelerated;
        if (Thread.interrupted()) throw new InterruptedException();
        YoutubeDLRequest req;
        if (Fairy.master(link)) {
            init(ctx);
            File input = new File(dir,"stream.json");
            JSONObject media = Fairy.manifest(link,Fairy::read,selector);
            try (FileOutputStream out = new FileOutputStream(input)) {
                out.write(media.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            req = configure(new YoutubeDLRequest(java.util.Collections.emptyList()))
                    .addOption("--load-info-json",input.getAbsolutePath()).addOption("--fragment-retries",3);
        } else {
            req = request(ctx,link);
        }
        req.addOption("-f",selector)
            .addOption("--concurrent-fragments",parallel).addOption("--buffer-size","128K")
            .addOption("--abort-on-unavailable-fragments").addOption("--newline")
            .addOption("--progress-delta","0.5").addOption("--progress-template",Meter.TEMPLATE)
            .addOption("-o",new File(dir, "clip.%(ext)s").getAbsolutePath());
        Meter meter = new Meter(selector);
        YoutubeDL.getInstance().execute(req, null, false, (percent,eta,line) -> {
            meter.read(line,report);
            return Unit.INSTANCE;
        });
        File[] files = dir.listFiles(f -> f.getName().matches("clip\\.(mp4|mkv|webm|mov|m4v)") && f.length()>12);
        if (files == null || files.length != 1) throw new IOException("invalid media");
        try (DataInputStream in = new DataInputStream(new FileInputStream(files[0]))) {
            int start = in.readInt(), atom = in.readInt();
            // EBML or ISO BMFF. Never publish HTML redirects as playable files.
            if (start != 0x1a45dfa3 && atom != 0x66747970 && atom != 0x6d6f6f76 && atom != 0x6d646174
                    && atom != 0x77696465 && atom != 0x66726565) throw new IOException("invalid media");
        }
        return files[0];
    }

    static String problem(Exception error) {
        if (error instanceof RangeDownload.RateLimited) return "ต้นทางขอให้พักการดาวน์โหลด ลองใหม่ภายหลัง";
        String msg = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        if (msg.equals("sitedenied")) return "เว็บปฏิเสธไฟล์หรือลิงก์หมดอายุ แตะเปิดเว็บไซต์อีกครั้งเพื่อตรวจใหม่";
        if (msg.equals("sitemedia")) return "ไม่ได้รับไฟล์ MP4 ที่สมบูรณ์ ลองเปิดเว็บไซต์อีกครั้ง";
        if (msg.equals("fairy")) return "ไม่พบสตรีมหลักของ FairyAnime หรือรูปแบบไม่รองรับ จึงไม่เลือกคลิปโฆษณา";
        if (msg.equals("aki")) return "ไม่พบไฟล์ MP4 ต้นฉบับที่เปิดให้ดาวน์โหลดจากตอนนี้";
        if (msg.equals("single")) return "กรุณาใช้ลิงก์ของวิดีโอหนึ่งคลิป แทนหน้าเว็บรวม เพลย์ลิสต์ หรือไลฟ์";
        if (msg.contains("403") || msg.contains("sign in") || msg.contains("login") || msg.contains("captcha") || msg.contains("bot"))
            return "เว็บไซต์จำกัดการเข้าถึงหรือขอให้เข้าสู่ระบบ";
        if (msg.contains("drm")) return "ไม่รองรับวิดีโอที่มี DRM";
        if (msg.contains("no space") || msg.contains("enospc")) return "พื้นที่จัดเก็บไม่เพียงพอ";
        if (msg.contains("timed out") || msg.contains("network") || msg.contains("resolve"))
            return "เชื่อมต่อไม่ได้ ลองตรวจสอบอินเทอร์เน็ตแล้วลองอีกครั้ง";
        if (msg.contains("initialize")) return "เตรียมระบบดาวน์โหลดไม่สำเร็จ ตรวจสอบพื้นที่ว่าง";
        if (error instanceof IOException) return "บันทึกไฟล์ไม่ได้ หรือข้อมูลที่ได้รับไม่ใช่วิดีโอที่รองรับ";
        return "ไม่พบวิดีโอที่ดาวน์โหลดได้ ลองลิงก์ของคลิปอื่นหรือลิงก์ไฟล์โดยตรง";
    }
}
