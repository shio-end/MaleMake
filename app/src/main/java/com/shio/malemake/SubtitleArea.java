package com.shio.malemake;

/** Normalized center and width keep the selection stable through rotation and letterboxing. */
final class SubtitleArea {
    float x=.1875f, y=.365f;
    int zoom=3;

    void set(float cx,float cy) {
        x=Math.max(0,Math.min(1,cx));
        y=Math.max(0,Math.min(1,cy));
    }

    int[] bounds(int width,int height) {
        int w=Math.max(1,width/zoom);
        int h=Math.max(1,Math.min(height,Math.round(w/3.8f)));
        int left=Math.max(0,Math.min(width-w,Math.round(x*width-w*.5f)));
        int top=Math.max(0,Math.min(height-h,Math.round(y*height-h*.5f)));
        return new int[]{left,top,left+w,top+h};
    }
}
