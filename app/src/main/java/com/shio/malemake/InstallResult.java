package com.shio.malemake;

import android.content.*;
import android.content.pm.PackageInstaller;

/** Only the explicit intent passed to PackageInstaller can reach this private receiver. */
public final class InstallResult extends BroadcastReceiver {
    static final String KEY="installResult";

    @Override public void onReceive(Context ctx,Intent result) {
        int status=result.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        SharedPreferences prefs=Updates.prefs(ctx);
        if (status==PackageInstaller.STATUS_SUCCESS) {
            prefs.edit().remove(KEY).apply();
            return;
        }
        if (status==PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm=result.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm!=null) {
                try {
                    ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (ActivityNotFoundException | SecurityException ignored) { }
            }
        }
        String reason=switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED -> "cancelled";
            case PackageInstaller.STATUS_FAILURE_BLOCKED -> "blocked";
            case PackageInstaller.STATUS_FAILURE_CONFLICT -> "conflict";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "incompatible";
            case PackageInstaller.STATUS_FAILURE_INVALID -> "archive";
            case PackageInstaller.STATUS_FAILURE_STORAGE -> "storage";
            default -> "installer";
        };
        prefs.edit().putString(KEY,reason).apply();
    }
}
