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

    private static JSONObject metadata(Context ctx,String url) throws Exception {
        return metadata(ctx,url,null);
    }

    private static JSONObject metadata(Context ctx,String url,String referer) throws Exception {
        YoutubeDLRequest req=request(ctx,url).addOption("--simulate").addOption("--dump-single-json");
        if (referer!=null) req.addOption("--referer",referer);
        return new JSONObject(YoutubeDL.getInstance().execute(req).getOut());
    }

    interface Metadata { JSONObject read(String link) throws Exception; }

    static Clip redditVideo(String video, Metadata metadata) throws Exception {
        String root=Reddit.video(video);
        if (root==null) throw new IllegalArgumentException("url");
        // Keep the master used to enumerate the formats. DASH and HLS use
        // different selectors, and a bare v.redd.it URL redirects to a post.
        for (String playlist:new String[]{"/DASHPlaylist.mpd","/HLSPlaylist.m3u8"}) {
            if (Thread.interrupted()) throw new InterruptedException();
            try {
                String manifest=root+playlist;
                JSONObject data=metadata.read(manifest);
                data.put("title","Reddit "+root.substring(root.lastIndexOf('/')+1));
                Clip clip=new Clip(manifest,data);
                clip.view.put("host","Reddit");
                return clip;
            } catch (Exception error) {
                int why=problem(error);
                if (error instanceof InterruptedException || playlist.endsWith(".m3u8")
                        || (why!=R.string.no_video && why!=R.string.invalid_video && why!=R.string.network))
                    throw error;
            }
        }
        throw new IllegalArgumentException("unavailable");
    }

    static Clip inspect(Context ctx, String link) throws Exception {
        if (!Clip.web(link)) throw new IllegalArgumentException("url");
        if (Clip.landing(link)) throw new IllegalArgumentException("single");
        String video=Reddit.video(link);
        if (video!=null) return redditVideo(video,url -> metadata(ctx,url));
        if (!WebVideo.remote(link)) throw new IllegalArgumentException("url");
        if (!WebVideo.publicHost(link)) throw new IOException("network");
        if (WebVideo.file(link)) {
            try { return DirectMedia.probe(link,null,false).clip; }
            catch (RangeDownload.RateLimited e) { throw e; }
            catch (IOException unsupported) {
                if ("restricted".equals(unsupported.getMessage()) || "ad".equals(unsupported.getMessage())) throw unsupported;
                // Servers without range support may still work with the regular extractor.
            }
        }
        String redgifs=Reddit.watch(link);
        if (redgifs!=null) link=redgifs;
        String fairy = Fairy.episode(link);
        if (fairy != null) return Fairy.inspect(fairy, Fairy::read);
        String episode = Aki.episode(link);
        if (episode != null) link = Aki.resolve(episode, Aki::read);
        JSONObject data=metadata(ctx,link);
        if (Bili.videoKey(link)!=null) return BiliStreams.inspect(link,data);
        // A Reddit extractor can delegate to RedGIFs. Use the returned watch URL
        // for the download too, so saving never requires another Reddit lookup.
        if (Reddit.supported(link) && "RedGifs".equalsIgnoreCase(data.optString("extractor_key"))) {
            redgifs=Reddit.watch(data.optString("webpage_url"));
        }
        if (redgifs!=null) {
            Clip result=new Clip(redgifs,data);
            result.view.put("host","RedGIFs");
            return result;
        }
        if (episode!=null) return Aki.original(link,data);
        Clip result=new Clip(link,data);
        if (WebVideo.pageAllowed(link) && !data.optBoolean("direct")
                && "generic".equalsIgnoreCase(data.optString("extractor_key")))
            result.view.put("webPage",true);
        return result;
    }

    static Clip embedded(Context ctx,String page,String url) throws Exception {
        if (!WebVideo.pageAllowed(page) || AdBlock.ad(url) || !WebVideo.publicHost(url) || WebVideo.same(page,url))
            throw new IllegalArgumentException("web");
        String referer=DirectMedia.origin(page);
        if (!WebVideo.stream(url)) {
            try { return DirectMedia.probe(url,referer,false).clip; }
            catch (RangeDownload.RateLimited e) { throw e; }
            catch (IOException failure) {
                if ("restricted".equals(failure.getMessage()) || "ad".equals(failure.getMessage())) throw failure;
            }
        }
        JSONObject data=metadata(ctx,url,referer);
        Clip result=new Clip(url,data);
        result.referer=referer;
        return result;
    }

    static File save(Context ctx, String link, String selector, String direct, String tracks, String biliResult, String referer, File dir, Meter.Listener report) throws Exception {
        if (!selector.matches("[a-zA-Z0-9_.-]+(\\+[a-zA-Z0-9_.-]+)?")) throw new IllegalArgumentException();
        int parallel=ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getInt("parallel",RangeDownload.MAX_WORKERS);
        if (selector.startsWith(DirectMedia.PREFIX) && link.equals(direct))
            return DirectMedia.save(link,selector,referer,dir,parallel,report);
        if (SiteVideo.id(link)!=null)
            return SiteDownload.save(link,selector,direct,dir,parallel,report);
        File accelerated=biliResult==null && referer==null?RangeDownload.tryMp4(direct,dir,parallel,report):null;
        if (accelerated!=null) return accelerated;
        if (Thread.interrupted()) throw new InterruptedException();
        YoutubeDLRequest req;
        if (tracks!=null || biliResult!=null || Fairy.master(link)) {
            init(ctx);
            File input = new File(dir,"stream.json");
            JSONObject media = tracks!=null ? DirectTracks.manifest(link,tracks,selector)
                    : biliResult!=null ? BiliStreams.manifest(link,biliResult,selector)
                    : Fairy.manifest(link,Fairy::read,selector);
            try (FileOutputStream out = new FileOutputStream(input)) {
                out.write(media.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            req = configure(new YoutubeDLRequest(java.util.Collections.emptyList()))
                    .addOption("--load-info-json",input.getAbsolutePath()).addOption("--fragment-retries",3);
        } else {
            req = request(ctx,link);
            if (referer!=null && referer.equals(DirectMedia.origin(referer))) req.addOption("--referer",referer);
        }
        if (tracks!=null || (Bili.videoKey(link)!=null && selector.contains("+")))
            req.addOption("--merge-output-format","mp4");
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

    static int problem(Exception error) {
        if (error instanceof RangeDownload.RateLimited) return R.string.rate_limited;
        String msg = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        if (msg.equals("ad")) return R.string.ad_playing;
        if (msg.equals("web")) return R.string.web_missing;
        if (msg.equals("biliquality")) return R.string.bili_quality_missing;
        if (msg.equals("bilichanged")) return R.string.bili_changed;
        if (msg.equals("bili")) return R.string.bili_link;
        if (msg.equals("biliepisode")) return R.string.bili_episode;
        if (msg.contains("geo restriction") || msg.contains("geo-restricted")
                || msg.contains("版权地区受限") || msg.contains("not available from your location") || msg.contains("not available in your country"))
            return R.string.region;
        if (msg.contains("premium") || msg.contains("members-only")) return R.string.premium;
        if (msg.equals("sitedenied")) return R.string.site_denied;
        if (msg.equals("sitemedia")) return R.string.site_incomplete;
        if (msg.equals("fairy")) return R.string.fairy_missing;
        if (msg.equals("aki")) return R.string.aki_missing;
        if (msg.equals("single")) return R.string.one_video;
        if (msg.contains("drm")) return R.string.drm;
        if (msg.equals("restricted") || msg.contains("403") || msg.contains("authentication is required") || msg.contains("sign in") || msg.contains("login") || msg.contains("captcha") || msg.contains("bot"))
            return R.string.restricted;
        if (msg.contains("no space") || msg.contains("enospc")) return R.string.no_space;
        if (msg.contains("timed out") || msg.contains("network") || msg.contains("resolve"))
            return R.string.network;
        if (msg.contains("initialize")) return R.string.initialize;
        if (error instanceof IOException) return R.string.invalid_video;
        return R.string.no_video;
    }
}
