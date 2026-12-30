package com.shio.malemake;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Offline rules for the isolated browser. Never classify a URL by its query or fragment. */
final class AdBlock {
    private static final Set<String> NETWORKS=new HashSet<>(Arrays.asList(
            "doubleclick.net","googlesyndication.com","googleadservices.com","adservice.google.com",
            "imasdk.googleapis.com","pagead2.google.com","adsafeprotected.com","amazon-adsystem.com",
            "adsrvr.org","adnxs.com","adform.net","adroll.com","adskeeper.com","adsterra.com",
            "exoclick.com","exosrv.com","adsterra.net","juicyads.com","trafficjunky.net",
            "trafficjunky.com","trafficstars.com","tsyndicate.com","popads.net","popcash.net",
            "propellerads.com","onclickads.net","onclickperformance.com","hilltopads.net",
            "clickadu.com","ad-maven.com","adnium.com","mgid.com","taboola.com","outbrain.com",
            "smartadserver.com","ads-twitter.com","ads.reddit.com","criteo.com",
            "criteo.net","pubmatic.com","rubiconproject.com","openx.net","moatads.com","serving-sys.com",
            "ad-delivery.net","ad-delivery.com","banner.tonytonychopper.com"
    ));
    private static final Pattern HOST=Pattern.compile("^(?:ads?[0-9]*|adserver[0-9]*|adservice|adnetwork|"
            +"adengine|adverts|popunder|vast|adtrack|adsystem|adclick|adcdn|adserver-cdn)\\.");
    private static final Pattern PATH=Pattern.compile("/(?:ads?|adserver|adservice|advert(?:s|isement|ising)?|"
            +"video[-_]?ads?|ad[-_]?(?:roll|slots?|tags?|breaks?|banner|player|frame|popup|overlay)|"
            +"pre[-_]?roll|mid[-_]?roll|post[-_]?roll|trailer-ad|pop[-_]?under|popup[-_]?ads?|"
            +"vast|vmap|gampad|pagead|adsbygoogle)(?:[._/-]|$)");
    private static final Pattern TRACKER=Pattern.compile("/(?:tr|pixel|impression|collect|beacon)(?:[./]|$)");

    static boolean ad(String url) {
        if (!Clip.web(url)) return false;
        URI uri=URI.create(url);
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if (HOST.matcher(host).find()) return true;
        for (String part=host;;) {
            if (NETWORKS.contains(part)) return true;
            int dot=part.indexOf('.');
            if (dot<0) break;
            part=part.substring(dot+1);
        }
        return PATH.matcher(uri.getPath().toLowerCase(Locale.ROOT)).find();
    }

    static boolean blockResource(String url) {
        if (ad(url)) return true;
        if (!Clip.web(url)) return false;
        URI uri=URI.create(url);
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("google-analytics.com") || host.endsWith(".google-analytics.com")
                || host.equals("analytics.tiktok.com") || host.equals("pixel.quantserve.com")) return true;
        return (host.equals("www.facebook.com") || host.equals("analytics.twitter.com"))
                && TRACKER.matcher(uri.getPath()).lookingAt();
    }
}
