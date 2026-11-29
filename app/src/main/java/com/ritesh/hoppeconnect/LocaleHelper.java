package com.ritesh.hoppeconnect;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;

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
        Locale.setDefault(new Locale(lang));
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
        Locale.setDefault(new Locale(safe));
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(safe));
    }

    public static void setLanguageAndRestart(Activity activity, String langTag) {
        setLanguage(activity, langTag);
        if (activity == null) return;
        Intent intent = new Intent(activity, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.finish();
    }
}
