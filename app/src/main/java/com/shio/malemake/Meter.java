package com.shio.malemake;

import java.util.Locale;

/** Parse numeric yt-dlp fields, independent of the localized terminal display. */
final class Meter {
    static final String TEMPLATE = "download:MM|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|"
            + "%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.fragment_index)s|"
            + "%(progress.fragment_count)s|%(progress.status)s";
    interface Listener { void onProgress(int percent, String speed); }
    private final int tracks;
    private int done, percent = -1;

    Meter(String selector) { tracks = selector.contains("+") ? 2 : 1; }

    private static double number(String s) {
        try {
            double n = Double.parseDouble(s);
            return Double.isFinite(n) && n>0 ? n : 0;
        } catch (NumberFormatException e) { return 0; }
    }
    static String speed(double n) {
        if (n<=0) return "";
        String[] units={"B/s","KB/s","MB/s","GB/s"};
        int i=0;
        while (n>=1000 && i<3) { n/=1000; i++; }
        return String.format(Locale.ROOT,n>=100?"%.0f %s":"%.1f %s",n,units[i]);
    }
    void read(String line, Listener listener) {
        if (!line.startsWith("MM|") || done>=tracks) return;
        String[] parts = line.split("[|]",-1);
        if (parts.length!=8) return;
        boolean finished="finished".equals(parts[7]);
        if (!finished && !"downloading".equals(parts[7])) return;
        double total=number(parts[2]), count=number(parts[6]);
        double fraction=-1;
        if (finished) fraction=1;
        else if (total>0) fraction=number(parts[1])/total;
        else if (count>0) fraction=number(parts[5])/count;
        else if (number(parts[3])>0) fraction=number(parts[1])/number(parts[3]);
        // If separate video and audio are required, show their two stages as equal shares.
        if (fraction>=0) percent=Math.max(percent, Math.min(99,(int)(100*(done+Math.min(1,fraction))/tracks)));
        if (finished) done++;
        listener.onProgress(percent,speed(number(parts[4])));
    }
}
