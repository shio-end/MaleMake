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

    // AOSP can defer a rotation while the previous surface is still resizing.
    // Wait for the display to finish before issuing the next wm size command.
    private void rotate(int rotation) {
        long deadline=SystemClock.elapsedRealtime()+15000;
        while (SystemClock.elapsedRealtime()<deadline) {
            device.setRotation(rotation);
            boolean[] done={false};
            for (int i=0;i<5;i++) {
                SystemClock.sleep(250);
                test.runOnMainSync(() -> done[0]=page.getDisplay()!=null && page.getDisplay().getRotation()==rotation);
                if (done[0]) return;
            }
        }
        throw new AssertionError("Display did not rotate to "+rotation);
    }

    private void resize(String size) throws Exception {
        try (ParcelFileDescriptor.AutoCloseInputStream input=new ParcelFileDescriptor.AutoCloseInputStream(
                device.executeShellCommand("wm size "+size))) {
            while (input.read()!=-1) { /* Wait for WindowManager to finish. */ }
        }
    }

    /** Exercise the production post reader offline on Android's WebView. */
    private void redditPost() throws Exception {
        String script;
        try (java.util.Scanner source=new java.util.Scanner(
                test.getTargetContext().getAssets().open("reddit-post.js"),"UTF-8")) {
            script=source.useDelimiter("\\A").next();
        }
        expect("Reddit profile, consent, RedGIFs and native video", """
                const location=new URL('https://www.reddit.com/user/Sample-Name_12/comments/ab1234/example/?ref=share');
                const fixture=document.createElement('div');
                fixture.innerHTML=`
                  <shreddit-post id="t3_other" content-href="https://redgifs.com/watch/related">Other</shreddit-post>
                  <shreddit-post id="t3_ab1234" nsfw>
                    <shreddit-comment><shreddit-embed src="https://redgifs.com/ifr/reply">Reply</shreddit-embed></shreddit-comment>
                    <div class="promoted"><shreddit-embed src="https://redgifs.com/ifr/advert">Ad</shreddit-embed></div>
                    <div class="player">Player</div>
                  </shreddit-post>
                  <div aria-modal="true">Consent</div>`;
                document.body.append(fixture);
                try {
                  const parse=()=>(
                """ + script + """
                  );
                  if (parse().error!=='gate') return false;
                  fixture.querySelector('[aria-modal]').remove();
                  if (parse().error!=='gate') return false;
                  fixture.querySelector('.player').attachShadow({mode:'open'}).innerHTML=
                    '<shreddit-embed src="https://redgifs.com/ifr/ExampleClip?embed=1">Example</shreddit-embed>';
                  const result=parse();
                  if (result.id!=='ab1234' || result.url!=='https://www.redgifs.com/watch/exampleclip'
                      || result.page!==location.origin+location.pathname) return false;
                  fixture.querySelector('.player').shadowRoot.innerHTML=
                    '<shreddit-player src="https://v.redd.it/example123456/HLSPlaylist.m3u8?share=1">Native</shreddit-player>';
                  const native=parse();
                  return native.id==='ab1234' && native.url==='https://v.redd.it/example123456';
                } finally { fixture.remove(); }
                """);
    }

    void run() throws Exception {
        String geometry="if (document.readyState!=='complete') return false;"
                +"const rect=q=>document.querySelector(q).getBoundingClientRect();"
                +"const form=rect('#editor'), nav=rect('nav'), recent=rect('#files');"
                +"const fits=document.body.scrollWidth<=innerWidth && nav.bottom<=innerHeight+1;";
        String link="https://example.invalid/layout.mp4";
        String retained="const kept=document.querySelector('#url').value==='"+link+"';";
        expect("phone portrait",geometry+"if (!document.body.classList.contains('home')) return false;"
                +"document.querySelector('#url').value='"+link+"';"
                +"return fits && innerWidth<600 && recent.top>=form.bottom;");
        redditPost();
        // The CI workflow configures a 720x1440 AVD at 280 dpi.
        try {
            resize("1200x1920");
            expect("tablet portrait",geometry+retained+"return fits && kept && innerWidth>=600"
                    +" && innerHeight>innerWidth && recent.left>=form.right && recent.width>0;");
            rotate(UiAutomation.ROTATION_FREEZE_90);
            expect("tablet landscape",geometry+retained+"return fits && kept && innerWidth>innerHeight"
                    +" && nav.right<=form.left && rect('#portrait').width>0;");
        } finally {
            rotate(UiAutomation.ROTATION_FREEZE_0);
            expect("tablet back to portrait",geometry+retained+"return fits && kept && innerHeight>innerWidth && innerWidth>=600;");
            resize("720x1440");
        }
        expect("select 720p",geometry+retained+"if (!kept || innerWidth>=600 || innerWidth>=innerHeight) return false;"
                +"show(1);details({title:'Layout',host:'example.invalid',quality:[{height:720,ext:'mp4',size:0},"
                +"{height:1080,ext:'mp4',size:0}]});document.querySelector('#choices button').click();return true;");
        String selected=geometry+retained+"const selected=document.querySelector('#choices .chosen')?.textContent==='720p';";
        try {
            rotate(UiAutomation.ROTATION_FREEZE_90);
            expect("phone landscape",selected+"return kept && selected && fits && innerWidth>innerHeight"
                    +" && nav.right<=form.left && rect('#action').width>0;");
        } finally {
            rotate(UiAutomation.ROTATION_FREEZE_0);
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
        expect("BiliBili quality matches the highest supplied stream", """
                const load=heights=>details({title:'Demo',host:'BiliBili',source:'bili',
                    quality:heights.map(height=>({height,ext:'mp4',size:0}))});
                const chosen=()=>document.querySelector('#choices .chosen').textContent;
                load([360,480]);
                if (chosen()!=='480p' || document.querySelector('#choices').children.length!==2
                     || document.querySelector('#biliCheck').hidden) return false;
                load([360,480,720,1080,1440]);
                if (chosen()!=='1440p') return false;
                document.querySelector('#choices button:nth-child(4)').click();
                return chosen()==='1080p' && document.body.scrollWidth<=innerWidth;
                """);
        String player;
        try (java.util.Scanner source=new java.util.Scanner(
                test.getTargetContext().getAssets().open("web-player.js"),"UTF-8")) {
            player=source.useDelimiter("\\A").next();
        }
        expect("only the visible playing public video", """
                const fixture=document.createElement('div');
                fixture.style.cssText='position:fixed;top:1px;left:1px;width:100px;height:100px';
                fixture.innerHTML='<video style="width:100px;height:100px"></video>';
                document.body.append(fixture);
                try {
                    const check=()=>(
                """ + player + """
                    );
                    if (check().error!=='play') return false;
                    const video=fixture.firstChild;
                    const url='https://example.org/test.mp4';
                    Object.defineProperties(video,{readyState:{value:4},videoHeight:{value:720},
                        currentTime:{value:1},played:{value:{length:1}},paused:{value:false},
                        duration:{value:100},currentSrc:{value:url}});
                    if (check().url!==url) return false;
                    video.dataset.drm='yes';
                    if (check().error!=='protected') return false;
                    fixture.className='ad';
                    return check().error==='play';
                } finally { fixture.remove(); }
                """);
        expect("ad protection default and preference round trip", """
                const toggle=document.querySelector('#adBlock');
                if (!toggle.checked || !Mobile.adBlock()) return false;
                toggle.click();
                const disabled=!Mobile.adBlock();
                toggle.click();
                return disabled && toggle.checked && Mobile.adBlock();
                """);
        expect("public web video list and player fallback", """
                reset();
                receive('webChoices',JSON.stringify([{name:'Forest',host:'example.org'},{name:'Sea',host:'example.org'}]));
                const menu=document.querySelector('#webSource');
                const visible=id=>!document.getElementById(id).hidden;
                if (!visible('webList') || menu.options.length!==2 || !visible('reopen')) return false;
                menu.selectedIndex=1;
                menu.dispatchEvent(new Event('change'));
                receive('checkingWeb','');
                if (!menu.disabled || !document.querySelector('#action').disabled) return false;
                receive('webClip',JSON.stringify({title:'Sea',host:'example.org',embedded:true,
                    quality:[{height:720,ext:'mp4',size:12000,paired:true}]}));
                if (!document.getElementById('host').textContent.includes('จากตัวเล่นในหน้าเว็บ')
                        || document.getElementById('type').textContent!=='MP4 · รวมภาพและเสียง') return false;
                if (menu.disabled || !visible('details') || document.getElementById('title').textContent!=='Sea') return false;
                reset();
                receive('web','example.org');
                return !visible('webList') && visible('sitePanel') && !visible('reopen')
                    && document.getElementById('action').textContent==='เปิดหน้าเว็บ'
                    && document.body.scrollWidth<=innerWidth;
                """);
    }
}
