package com.enoogo.materialradio;

/** Applies the selected fixed Material 3 palette. */
public final class ThemeManager {
    private ThemeManager() { }

    public static void applyActivityTheme(android.app.Activity activity) {
        activity.setTheme(themeRes(Prefs.colorTheme(activity)));
    }

    public static int themeRes(String key) {
        if ("blue".equals(key)) return R.style.Theme_MaterialRadio_Blue;
        if ("green".equals(key)) return R.style.Theme_MaterialRadio_Green;
        if ("rose".equals(key)) return R.style.Theme_MaterialRadio_Rose;
        if ("red".equals(key)) return R.style.Theme_MaterialRadio_Red;
        if ("purple".equals(key)) return R.style.Theme_MaterialRadio_Purple;
        return R.style.Theme_MaterialRadio;
    }
}
