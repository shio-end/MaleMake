package com.shio.malemake;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** Keep the user's selection independent of the device locale, including on Android 10. */
final class Lang {
    static boolean english(Context ctx) {
        // The isolated browser runs in another process. Its launch intent carries the setting.
        if (ctx instanceof SiteActivity site) return site.getIntent().getBooleanExtra("english",false);
        return ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getBoolean("english",false);
    }

    static String text(Context ctx,int id,Object... args) {
        return localized(ctx,english(ctx),id,args);
    }

    // Both locales ship in the standalone APK and app bundles disable language splitting.
    @android.annotation.SuppressLint("AppBundleLocaleChanges")
    static String localized(Context ctx,boolean english,int id,Object... args) {
        Configuration config=new Configuration(ctx.getResources().getConfiguration());
        config.setLocale(english?Locale.ENGLISH:Locale.forLanguageTag("th"));
        return ctx.createConfigurationContext(config).getString(id,args);
    }
}
