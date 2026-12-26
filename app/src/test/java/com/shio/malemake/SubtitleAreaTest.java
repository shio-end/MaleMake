package com.shio.malemake;

import org.junit.Test;
import static org.junit.Assert.*;

public class SubtitleAreaTest {
    @Test public void defaultCoversBothRowsOfUpperLeftText() {
        SubtitleArea a=new SubtitleArea();
        int[] r=a.bounds(1920,1080);
        assertTrue(r[0]<=80 && r[2]>=640 && r[1]<=350 && r[3]>=435);
    }

    @Test public void staysInsideFrameAtEdges() {
        SubtitleArea a=new SubtitleArea();
        for(int zoom=2;zoom<=5;zoom++) {
            a.zoom=zoom;
            for(float p:new float[]{-.1f,0,.5f,1,1.1f}) {
                a.set(p,1-p);
                for(int width:new int[]{1,720,1920,3840}) {
                    int[] r=a.bounds(width,1080);
                    assertTrue(r[0]>=0 && r[1]>=0 && r[2]<=width && r[3]<=1080);
                    assertTrue(r[0]<r[2] && r[1]<r[3]);
                }
            }
        }
    }

    @Test public void selectionScalesWithVideo() {
        SubtitleArea a=new SubtitleArea();
        a.set(.6f,.7f);
        int[] hd=a.bounds(1920,1080), small=a.bounds(960,540);
        for(int i=0;i<4;i++) assertEquals(hd[i],2*small[i],1);
    }
}
