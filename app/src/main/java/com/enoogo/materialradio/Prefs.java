package com.enoogo.materialradio;

import android.content.Context;
import android.content.SharedPreferences;

/** Centralized preferences keeps the service and activities in sync without a database dependency. */
public final class Prefs {
    private static final String FILE = "material_radio";
    private static final String KEY_CURRENT_URL = "current_url";
    private static final String KEY_CURRENT_NAME = "current_name";
    private static final String KEY_CURRENT_NOTE = "current_note";
    private static final String KEY_SHOULD_RESUME = "should_resume";
    private static final String KEY_RETRY = "retry_on_error";
    private static final String KEY_AUTO_STOP_ENABLED = "auto_stop_enabled";
    private static final String KEY_AUTO_STOP_MINUTES = "auto_stop_minutes";
    private static final String KEY_AUTO_START_ENABLED = "auto_start_enabled";
    private static final String KEY_AUTO_START_MINUTES = "auto_start_minutes";
    private static final String KEY_COLOR_THEME = "color_theme";

    private Prefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String currentUrl(Context context) {
        return get(context).getString(KEY_CURRENT_URL, "");
    }

    public static String currentName(Context context) {
        return get(context).getString(KEY_CURRENT_NAME, "");
    }

    public static String currentNote(Context context) {
        return get(context).getString(KEY_CURRENT_NOTE, "");
    }

    public static void setCurrent(Context context, Station station) {
        get(context).edit()
                .putString(KEY_CURRENT_URL, station.url)
                .putString(KEY_CURRENT_NAME, station.name)
                .putString(KEY_CURRENT_NOTE, station.note)
                .apply();
    }

    public static boolean shouldResume(Context context) {
        return get(context).getBoolean(KEY_SHOULD_RESUME, false);
    }

    public static void setShouldResume(Context context, boolean value) {
        get(context).edit().putBoolean(KEY_SHOULD_RESUME, value).apply();
    }

    public static boolean playerBottom(Context context) {
        return get(context).getBoolean("player_bottom", true);
    }

    public static void setPlayerBottom(Context context, boolean value) {
        get(context).edit().putBoolean("player_bottom", value).apply();
    }

    public static boolean retryOnError(Context context) {
        return get(context).getBoolean(KEY_RETRY, false);
    }

    public static void setRetryOnError(Context context, boolean value) {
        get(context).edit().putBoolean(KEY_RETRY, value).apply();
    }

    public static boolean autoStopEnabled(Context context) {
        return get(context).getBoolean(KEY_AUTO_STOP_ENABLED, false);
    }

    public static void setAutoStopEnabled(Context context, boolean value) {
        get(context).edit().putBoolean(KEY_AUTO_STOP_ENABLED, value).apply();
    }

    public static int autoStopMinutes(Context context) {
        return Math.max(1, get(context).getInt(KEY_AUTO_STOP_MINUTES, 30));
    }

    public static void setAutoStopMinutes(Context context, int value) {
        get(context).edit().putInt(KEY_AUTO_STOP_MINUTES, Math.max(1, Math.min(1439, value))).apply();
    }

    public static boolean autoStartEnabled(Context context) {
        return get(context).getBoolean(KEY_AUTO_START_ENABLED, false);
    }

    public static void setAutoStartEnabled(Context context, boolean value) {
        get(context).edit().putBoolean(KEY_AUTO_START_ENABLED, value).apply();
    }

    public static int autoStartMinutes(Context context) {
        return get(context).getInt(KEY_AUTO_START_MINUTES, 7 * 60);
    }

    public static void setAutoStartMinutes(Context context, int value) {
        get(context).edit().putInt(KEY_AUTO_START_MINUTES, Math.max(0, Math.min(1439, value))).apply();
    }

    public static boolean delayedRetry(Context context) {
        return get(context).getBoolean("delay_retry", false);
    }

    public static void setDelayedRetry(Context context, boolean delayed) {
        get(context).edit().putBoolean("delay_retry", delayed).apply();
    }

    static boolean keepIconCopy(Context context) {
        return get(context).getBoolean("keep_icon_copy", false);
    }

    static void setKeepIconCopy(Context context, boolean keep) {
        get(context).edit().putBoolean("keep_icon_copy", keep).apply();
    }

    public static String colorTheme(Context context) {
        return get(context).getString(KEY_COLOR_THEME, "amber");
    }

    public static void setColorTheme(Context context, String value) {
        get(context).edit().putString(KEY_COLOR_THEME, value).apply();
    }
}
