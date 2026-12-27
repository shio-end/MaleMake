package com.shio.malemake;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Exercise the actual WebView in the disposable Android 13 emulator before upgrading.
 * Keeping a single automation session avoids losing the WebView accessibility subtree
 * when a new uiautomator process attaches after each rotation. */
final class LayoutProbe {
    private final Instrumentation test;
    private final UiAutomation device;
    private final WebView page;

    private static WebView findPage(View view) {
        if (view instanceof WebView) return (WebView) view;
        if (view instanceof ViewGroup group) {
            for (int i=0; i<group.getChildCount(); i++) {
                WebView child=findPage(group.getChildAt(i));
                if (child!=null) return child;
            }
        }
        return null;
    }

    LayoutProbe(Instrumentation test, Activity activity) {
        this.test=test;
        device=test.getUiAutomation();
        AtomicReference<WebView> web=new AtomicReference<>();
        test.runOnMainSync(() -> web.set(findPage(activity.findViewById(android.R.id.content))));
        page=web.get();
        if (page==null) throw new AssertionError("Missing WebView");
    }

    private void expect(String name, String expression) throws InterruptedException {
        long deadline=SystemClock.elapsedRealtime()+20000;
        while (SystemClock.elapsedRealtime()<deadline) {
            CountDownLatch done=new CountDownLatch(1);
            AtomicReference<String> result=new AtomicReference<>();
            test.runOnMainSync(() -> page.evaluateJavascript("(()=>{"+expression+"})()", value -> {
                result.set(value);
                done.countDown();
            }));
            if (done.await(2, TimeUnit.SECONDS) && "true".equals(result.get())) {
                android.util.Log.i("LayoutProbe",name);
                return;
            }
            SystemClock.sleep(250);
        }
        throw new AssertionError("Layout check failed: "+name);
    }

    private void resize(String size) throws Exception {
        try (ParcelFileDescriptor.AutoCloseInputStream input=new ParcelFileDescriptor.AutoCloseInputStream(
                device.executeShellCommand("wm size "+size))) {
            while (input.read()!=-1) { /* Wait for WindowManager to finish. */ }
        }
    }

    void run() throws Exception {
        String geometry="const rect=q=>document.querySelector(q).getBoundingClientRect();"
                +"const form=rect('#editor'), nav=rect('nav'), recent=rect('#files');"
                +"const fits=document.body.scrollWidth<=innerWidth && nav.bottom<=innerHeight+1;";
        String link="https://example.invalid/layout.mp4";
        String retained="const kept=document.querySelector('#url').value==='"+link+"';";
        expect("phone portrait",geometry+"if (document.readyState!=='complete' || !document.body.classList.contains('home')) return false;"
                +"document.querySelector('#url').value='"+link+"';"
                +"return fits && innerWidth<600 && recent.top>=form.bottom;");
        // The CI workflow configures a 720x1440 AVD at 280 dpi.
        try {
            resize("1200x1920");
            expect("tablet portrait",geometry+retained+"return fits && kept && innerWidth>=600"
                    +" && innerHeight>innerWidth && recent.left>=form.right && recent.width>0;");
            device.setRotation(UiAutomation.ROTATION_FREEZE_90);
            expect("tablet landscape",geometry+retained+"return fits && kept && innerWidth>innerHeight"
                    +" && nav.right<=form.left && rect('#portrait').width>0;");
        } finally {
            device.setRotation(UiAutomation.ROTATION_FREEZE_0);
            resize("720x1440");
        }
        expect("select 720p",geometry+retained+"if (!kept || innerWidth>=600 || innerWidth>=innerHeight) return false;"
                +"show(1);details({title:'Layout',host:'example.invalid',quality:[{height:720,ext:'mp4',size:0},"
                +"{height:1080,ext:'mp4',size:0}]});document.querySelector('#choices button').click();return true;");
        String selected=geometry+retained+"const selected=document.querySelector('#choices .chosen')?.textContent==='720p';";
        try {
            device.setRotation(UiAutomation.ROTATION_FREEZE_90);
            expect("phone landscape",selected+"return kept && selected && fits && innerWidth>innerHeight"
                    +" && nav.right<=form.left && rect('#action').width>0;");
        } finally {
            device.setRotation(UiAutomation.ROTATION_FREEZE_0);
        }
        expect("return to portrait",selected+"return kept && selected && fits && innerHeight>innerWidth"
                +" && nav.width>innerWidth/2;");
        for (String locale:new String[]{"en","th"}) {
            boolean english=locale.equals("en");
            String download=english?"Download":"ดาวน์โหลด";
            expect("switch language "+locale,
                    "show(4);const menu=document.querySelector('#language');menu.value='"+locale+"';"
                    +"menu.dispatchEvent(new Event('change'));show(1);"+selected
                    +"return kept && selected && document.documentElement.lang==='"+locale+"'"
                    +" && document.querySelector('#action').textContent==='"+download+"';");
            if (!Lang.text(test.getTargetContext(),R.string.downloading)
                    .equals(english?"Downloading":"กำลังดาวน์โหลด"))
                throw new AssertionError("Notification language did not follow "+locale);
        }
    }
}
