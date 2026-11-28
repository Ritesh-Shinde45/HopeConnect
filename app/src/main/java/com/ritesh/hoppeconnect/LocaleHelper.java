package com.ritesh.hoppeconnect;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

/**
 * Manages app-wide language selection across English ("en"), Hindi ("hi"), and Marathi ("mr").
 */
public final class LocaleHelper {

    public static final String PREFS_SETTINGS = "settings";
    public static final String KEY_LANGUAGE   = "app_language";

    public static final String LANG_EN = "en";
    public static final String LANG_HI = "hi";
    public static final String LANG_MR = "mr";

    private LocaleHelper() {}

    public static String getSavedLanguage(Context context) {
        if (context == null) return LANG_EN;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LANGUAGE, LANG_EN);
    }

    public static void applySavedLocale(Context context) {
        String lang = getSavedLanguage(context);
        LocaleListCompat locales = LocaleListCompat.forLanguageTags(lang);
        if (!locales.equals(AppCompatDelegate.getApplicationLocales())) {
            AppCompatDelegate.setApplicationLocales(locales);
        }
    }

    public static void setLanguage(Context context, String langTag) {
        if (context == null) return;
        String safe = (LANG_HI.equals(langTag) || LANG_MR.equals(langTag)) ? langTag : LANG_EN;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, safe)
                .commit();
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(safe));
    }
}
