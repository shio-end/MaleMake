package com.shio.malemake;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.*;
import android.os.SystemClock;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.accessibility.AccessibilityNodeInfo;
import org.json.*;
import java.io.*;

/** Runs only in the emulator test APK, without exposing a test URL to the app. */
public final class UpdateProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle args) {
        this.args=args;
        start();
    }

    private Release metadata(String source) throws Exception {
        String version=args.getString("version");
        String name=Release.filename(version);
        JSONObject asset=new JSONObject().put("name",name).put("digest","sha256:"+args.getString(source))
                .put("size",Long.parseLong(args.getString(source+"Size")))
                .put("browser_download_url","https://github.com/"+Release.REPO+"/releases/download/v"+version+"/"+name);
        return Release.parse(new JSONObject().put("tag_name","v"+version).put("draft",false)
                .put("prerelease",false).put("assets",new JSONArray().put(asset)).toString());
    }

    private File stage(String source) throws Exception {
        Release r=metadata(source);
        try (InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(
                getUiAutomation().executeShellCommand("cat /data/local/tmp/"+source+".apk"))) {
            return Updates.stage(getTargetContext(),r,in,p -> {});
        }
    }

    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Context ctx=getTargetContext();
            try {
                stage("wrong");
                throw new AssertionError("Accepted a different signing certificate");
            } catch (UpdateFile.Rejected e) {
                if (!"signer".equals(e.getMessage())) throw e;
            }
            File good=stage("candidate");
            File cached=Updates.download(ctx,metadata("candidate"),p -> {});
            if (!good.equals(cached)) throw new AssertionError("cache");
            Activity activity=startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            new LayoutProbe(this,activity).run();
            result.putString("result","verified-phone-tablet-rotation");
            sendStatus(1,result);
            Updates.install(ctx,metadata("candidate"),cached);
            long start=SystemClock.elapsedRealtime();
            while (SystemClock.elapsedRealtime()-start<60000) {
                SystemClock.sleep(800);
                AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                if (root==null || !String.valueOf(root.getPackageName()).endsWith("packageinstaller"))
                    continue;
                for (AccessibilityNodeInfo button:root.findAccessibilityNodeInfosByText("Update")) {
                    if (button.isClickable() && button.isEnabled()
                            && "Update".equalsIgnoreCase(String.valueOf(button.getText()))) {
                        result.putString("result","verified-update");
                        sendStatus(1,result);
                        if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            // A successful self-update will stop this instrumentation.
                            SystemClock.sleep(30000);
                            throw new AssertionError("Update did not replace the app");
                        }
                    }
                }
            }
            throw new AssertionError("No system update prompt: "+
                    Updates.prefs(ctx).getString(InstallResult.KEY,"no status"));
        } catch (Throwable error) {
            result.putString("error",android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
