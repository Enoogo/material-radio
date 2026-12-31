package com.enoogo.materialradio;

import android.app.Application;

public final class RadioApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        StationStore.initialize(this);
    }
}
