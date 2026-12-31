package com.enoogo.materialradio;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class SettingsActivity extends BaseActivity {
    private static final String[] THEME_KEYS = {"amber", "red", "blue", "green", "rose", "purple"};
    private static final int[] THEME_COLORS = {0xffdb8c00, 0xffad2031, 0xff265ea8,
            0xff146c49, 0xff9a3d70, 0xff6750a4};
    private MaterialSwitch autoStopSwitch;
    private MaterialSwitch autoStartSwitch;
    private MaterialSwitch retrySwitch;
    private MaterialSwitch playerBottomSwitch;
    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"), this::exportCsv);
    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::importCsv);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        MaterialToolbar toolbar = findViewById(R.id.settings_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        autoStopSwitch = findViewById(R.id.auto_stop_switch);
        autoStartSwitch = findViewById(R.id.auto_start_switch);
        retrySwitch = findViewById(R.id.retry_switch);
        playerBottomSwitch = findViewById(R.id.player_bottom_switch);

        ShortcutIconSettings.install(this);
        findViewById(R.id.storage_row).setOnClickListener(v -> showStorage());
        help(R.id.storage_info, R.string.image_storage, R.string.storage_help);
        for (String name : new String[]{"duration", "start"}) {
            androidx.fragment.app.Fragment picker = getSupportFragmentManager().findFragmentByTag(name);
            if (picker instanceof MaterialTimePicker) bindTime((MaterialTimePicker) picker, name.equals("duration"));
        }
        findViewById(R.id.auto_stop_row).setOnClickListener(v -> showTimePicker(true));
        findViewById(R.id.auto_start_row).setOnClickListener(v -> showTimePicker(false));
        autoStopSwitch.setOnClickListener(v -> {
            Prefs.setAutoStopEnabled(this, autoStopSwitch.isChecked());
            syncViews();
        });
        autoStartSwitch.setOnClickListener(v -> setScheduledPlayback(autoStartSwitch.isChecked()));
        findViewById(R.id.retry_row).setOnClickListener(v -> retrySwitch.performClick());
        retrySwitch.setOnClickListener(v -> Prefs.setRetryOnError(this, retrySwitch.isChecked()));
        findViewById(R.id.player_bottom_row).setOnClickListener(v -> playerBottomSwitch.performClick());
        playerBottomSwitch.setOnClickListener(v -> {
            Prefs.setPlayerBottom(this, playerBottomSwitch.isChecked());
            syncViews();
        });
        findViewById(R.id.interval_row).setOnClickListener(v -> showRetryInterval());
        findViewById(R.id.color_palette_row).setOnClickListener(v -> showThemePicker());
        findViewById(R.id.history_row).setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));
        findViewById(R.id.export_button).setOnClickListener(v ->
                exportLauncher.launch("material-radio-stations.csv"));
        findViewById(R.id.import_button).setOnClickListener(v ->
                importLauncher.launch(new String[]{"text/*", "application/csv", "application/vnd.ms-excel"}));
        findViewById(R.id.battery_row).setOnClickListener(v -> openBatterySettings());

        help(R.id.auto_stop_info, R.string.auto_stop, R.string.auto_stop_summary);
        help(R.id.auto_start_info, R.string.auto_start, R.string.auto_start_summary);
        help(R.id.retry_info, R.string.retry, R.string.retry_summary);
        help(R.id.interval_info, R.string.interval, R.string.interval_help);
        help(R.id.player_bottom_info, R.string.player_bottom, R.string.player_bottom_summary);
        help(R.id.color_palette_info, R.string.color_palette, R.string.theme_help);
        help(R.id.shortcut_info, R.string.shortcut, R.string.shortcut_help);
        help(R.id.history_info, R.string.history, R.string.history_help);
        help(R.id.data_info, R.string.data, R.string.csv_hint);
        help(R.id.battery_info, R.string.battery_settings, R.string.battery_help);
        syncViews();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Prefs.autoStartEnabled(this)) AlarmScheduler.scheduleAutoStart(this);
        syncViews();
    }

    private void syncViews() {
        autoStopSwitch.setChecked(Prefs.autoStopEnabled(this));
        autoStartSwitch.setChecked(Prefs.autoStartEnabled(this));
        retrySwitch.setChecked(Prefs.retryOnError(this));
        playerBottomSwitch.setChecked(Prefs.playerBottom(this));
        ((TextView) findViewById(R.id.auto_stop_summary)).setText(
                Listening.timer(Prefs.autoStopMinutes(this)));
        int start = Prefs.autoStartMinutes(this);
        ((TextView) findViewById(R.id.auto_start_summary)).setText(
                autoStartSwitch.isChecked() && !AlarmScheduler.allowed(this) ? getString(R.string.alarm_access)
                        : getString(R.string.daily_at, start / 60, start % 60));
        ((TextView) findViewById(R.id.storage_summary)).setText(
                Prefs.keepIconCopy(this) ? R.string.keep_copy : R.string.once);
        ((TextView) findViewById(R.id.interval_summary)).setText(
                Prefs.delayedRetry(this) ? R.string.five_seconds : R.string.immediate);
        ((TextView) findViewById(R.id.color_palette_summary)).setText(
                getResources().getStringArray(R.array.themes)[themeIndex()]);
    }

    private int themeIndex() {
        String key = Prefs.colorTheme(this);
        for (int i = 0; i < THEME_KEYS.length; i++) {
            if (THEME_KEYS[i].equals(key)) return i;
        }
        return 0;
    }

    private void showThemePicker() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(options);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.color_palette).setView(scroll)
                .setNegativeButton(R.string.cancel, null).create();
        String[] names = getResources().getStringArray(R.array.themes);
        int selected = themeIndex();
        for (int i = 0; i < THEME_KEYS.length; i++) {
            View row = getLayoutInflater().inflate(R.layout.theme_choice, options, false);
            ((TextView) row.findViewById(R.id.choice_name)).setText(names[i]);
            android.graphics.drawable.GradientDrawable sample =
                    new android.graphics.drawable.GradientDrawable();
            sample.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            sample.setColor(THEME_COLORS[i]);
            row.findViewById(R.id.sample).setBackground(sample);
            row.findViewById(R.id.chosen).setVisibility(i == selected ? View.VISIBLE : View.INVISIBLE);
            int index = i;
            row.setOnClickListener(v -> {
                Prefs.setColorTheme(this, THEME_KEYS[index]);
                dialog.dismiss();
                recreate();
            });
            options.addView(row);
        }
        dialog.show();
    }

    private void showStorage() {
        new MaterialAlertDialogBuilder(this).setTitle(R.string.image_storage)
                .setSingleChoiceItems(new String[]{getString(R.string.once), getString(R.string.keep_copy)},
                        Prefs.keepIconCopy(this) ? 1 : 0, (dialog, which) -> {
                            Prefs.setKeepIconCopy(this, which == 1);
                            syncViews();
                            dialog.dismiss();
                        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void showRetryInterval() {
        new MaterialAlertDialogBuilder(this).setTitle(R.string.interval)
                .setSingleChoiceItems(new String[]{getString(R.string.immediate), getString(R.string.five_seconds)},
                        Prefs.delayedRetry(this) ? 1 : 0, (dialog, which) -> {
                            Prefs.setDelayedRetry(this, which == 1);
                            syncViews();
                            dialog.dismiss();
                        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void setScheduledPlayback(boolean enabled) {
        if (enabled && !Station.valid(Prefs.currentUrl(this))) {
            show(getString(R.string.no_stream));
            autoStartSwitch.setChecked(false);
            return;
        }
        Prefs.setAutoStartEnabled(this, enabled);
        AlarmScheduler.scheduleAutoStart(this);
        syncViews();
        if (enabled && Build.VERSION.SDK_INT >= 31 && !AlarmScheduler.allowed(this)) {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException ignored) {
                show(getString(R.string.alarm_access));
            }
        }
    }

    private void showTimePicker(boolean duration) {
        int minutes = duration ? Prefs.autoStopMinutes(this) : Prefs.autoStartMinutes(this);
        MaterialTimePicker picker = new MaterialTimePicker.Builder().setTimeFormat(TimeFormat.CLOCK_24H)
                .setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK).setHour(minutes / 60)
                .setMinute(minutes % 60)
                .setTitleText(duration ? R.string.choose_stop_duration : R.string.choose_start_time)
                .setPositiveButtonText(R.string.ok).setNegativeButtonText(R.string.cancel).build();
        bindTime(picker, duration);
        picker.show(getSupportFragmentManager(), duration ? "duration" : "start");
    }

    private void bindTime(MaterialTimePicker picker, boolean duration) {
        picker.addOnPositiveButtonClickListener(v -> {
            int value = picker.getHour() * 60 + picker.getMinute();
            if (duration) {
                if (value > 0) Prefs.setAutoStopMinutes(this, value);
                Prefs.setAutoStopEnabled(this, value > 0);
                syncViews();
            } else {
                Prefs.setAutoStartMinutes(this, value);
                setScheduledPlayback(true);
            }
        });
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (RuntimeException unavailable) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void exportCsv(Uri uri) {
        if (uri == null) return;
        List<Station> stations = StationStore.load(this);
        new Thread(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException();
                output.write(("\uFEFF" + StationStore.toCsv(stations)).getBytes(StandardCharsets.UTF_8));
                show(getString(R.string.exported_message));
            } catch (IOException | RuntimeException error) {
                show(getString(R.string.export_failed));
            }
        }, "Export stations").start();
    }

    private void importCsv(Uri uri) {
        if (uri == null) return;
        new Thread(() -> {
            StringBuilder content = new StringBuilder();
            try (InputStream stream = getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) != -1) {
                    if (content.length() + count > 2_000_000) throw new IOException();
                    content.append(buffer, 0, count);
                }
                List<Station> items = StationStore.fromCsv(content.toString());
                int changed = StationStore.merge(this, items);
                show(changed == 0 ? getString(R.string.no_import_message)
                        : getString(R.string.imported_message, changed));
            } catch (IOException | RuntimeException error) {
                show(getString(R.string.import_failed));
            }
        }, "Import stations").start();
    }

    private void show(String text) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) {
                Snackbar.make(findViewById(android.R.id.content), text, Snackbar.LENGTH_LONG).show();
            }
        });
    }
}
