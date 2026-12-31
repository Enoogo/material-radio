package com.enoogo.materialradio;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;

abstract class BaseActivity extends AppCompatActivity {
    private String palette;

    @Override protected void attachBaseContext(Context base) {
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(Locale.ENGLISH);
        super.attachBaseContext(base.createConfigurationContext(configuration));
    }

    @Override protected void onCreate(Bundle state) {
        palette = Prefs.colorTheme(this);
        ThemeManager.applyActivityTheme(this);
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!palette.equals(Prefs.colorTheme(this))) recreate();
    }

    @Override public void setContentView(int layout) {
        super.setContentView(layout);
        SystemBars.apply(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0));
    }

    void help(int button, int title, int message) {
        View view = findViewById(button);
        view.setContentDescription(getString(R.string.info_about, getString(title)));
        view.setOnClickListener(v -> new MaterialAlertDialogBuilder(this).setTitle(title)
                .setMessage(message).setPositiveButton(R.string.ok, null).show());
    }
}
