package com.enoogo.materialradio;

import static com.enoogo.materialradio.PlaybackService.*;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

public final class MainActivity extends BaseActivity {
    private TextInputEditText input;
    private TextInputLayout field;
    private MaterialButton play, stop;
    private LinearLayout list;
    private String pendingUrl;
    private String lastUrl;
    private final ActivityResultLauncher<String> permission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (pendingUrl != null) startStream(pendingUrl);
                pendingUrl = null;
            });
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            syncSelection();
            render();
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
        field = findViewById(R.id.url_input_layout);
        input = findViewById(R.id.url_input);
        list = findViewById(R.id.stations_container);
        play = findViewById(R.id.play_button);
        stop = findViewById(R.id.stop_button);
        if (saved != null) pendingUrl = saved.getString("pending");
        lastUrl = Prefs.currentUrl(this);
        input.setText(lastUrl);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                field.setError(null);
                render();
            }
        });
        input.setOnEditorActionListener((v, id, e) -> {
            if (id != EditorInfo.IME_ACTION_GO) return false;
            listen(text(input));
            return true;
        });
        play.setOnClickListener(v -> {
            String url = text(input);
            if (active() && url.equals(station(this).url)) {
                startService(new Intent(this, PlaybackService.class).setAction(ACTION_PAUSE));
            } else listen(url);
        });
        stop.setOnClickListener(v -> {
            if (active()) startService(new Intent(this, PlaybackService.class).setAction(ACTION_STOP));
            else dismissPause(this);
        });
        help(R.id.stations_info, R.string.stations, R.string.stations_help);
        help(R.id.stream_info, R.string.station_url, R.string.stream_help);
        findViewById(R.id.settings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.add_station_button).setOnClickListener(v -> editor(null));
        findViewById(R.id.root).addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (b - t != ob - ot) v.post(this::placePlayer);
        });
        findViewById(R.id.main_scroll).addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (b - t != ob - ot) v.post(this::placePlayer);
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("pending", pendingUrl);
        super.onSaveInstanceState(out);
    }

    private void placePlayer() {
        LinearLayout root = findViewById(R.id.root);
        LinearLayout content = findViewById(R.id.main_content);
        View player = findViewById(R.id.player_card);
        boolean bottom = Prefs.playerBottom(this);
        int available = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom()
                - findViewById(R.id.top_app_bar).getHeight();
        boolean pinned = bottom && (root.getHeight() == 0 || available >= player.getHeight() + dp(168));
        View stations = findViewById(R.id.station_section);
        View url = findViewById(R.id.input_section);
        LinearLayout destination = pinned ? root : content;
        if (player.getParent() == destination && (pinned || content.indexOfChild(player) == (bottom ? 2 : 0))
                && (content.indexOfChild(stations) < content.indexOfChild(url)) == bottom) return;
        ((ViewGroup) player.getParent()).removeView(player);
        content.removeView(stations);
        content.addView(stations, bottom ? 0 : 1);
        int side = pinned ? dp(20) : 0;
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.setMargins(side, pinned ? 0 : dp(12), side, dp(12));
        destination.addView(player, bottom ? destination.getChildCount() : 0, layout);
    }

    private void syncSelection() {
        String now = Prefs.currentUrl(this);
        if (!now.equals(lastUrl) && text(input).equals(lastUrl)) input.setText(now);
        lastUrl = now;
    }

    private boolean active() {
        int value = status(this);
        return value == PLAYING || value == CONNECTING || value == RETRYING;
    }

    private void listen(String url) {
        if (!Station.valid(url)) {
            field.setError(getString(R.string.url_scheme_error));
            return;
        }
        input.setText(url);
        input.clearFocus();
        new WindowInsetsControllerCompat(getWindow(), input).hide(WindowInsetsCompat.Type.ime());
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !Prefs.get(this).getBoolean("asked_notifications", false)) {
            pendingUrl = url;
            Prefs.get(this).edit().putBoolean("asked_notifications", true).apply();
            permission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else startStream(url);
    }

    private void startStream(String url) {
        if (status(this) == PAUSED && url.equals(station(this).url)) {
            PlaybackService.resume(this);
        } else if (!active() || !url.equals(station(this).url)) {
            ContextCompat.startForegroundService(this, new Intent(this, PlaybackService.class)
                    .setAction(ACTION_PLAY).putExtra(EXTRA_URL, url));
        }
    }

    private void render() {
        int value = status(this);
        Station selected = station(this);
        boolean same = selected.url.equals(text(input));
        boolean playing = active();
        boolean pauseAction = playing && same;
        play.setText(pauseAction ? R.string.pause : value == PAUSED && same ? R.string.resume : R.string.play);
        play.setIconResource(pauseAction ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
        stop.setEnabled(playing || value == PAUSED);
        if (value == IDLE && !same) {
            Station draft = new Station("", text(input), "");
            if (Station.valid(draft.url)) selected = draft;
        }
        ((TextView) findViewById(R.id.status_subtitle)).setText(caption(value));
        ((TextView) findViewById(R.id.status_title)).setText(
                selected.url.isEmpty() ? getString(R.string.app_name) : selected.displayName());
        ((ImageView) findViewById(R.id.status_icon)).setImageResource(
                value == PLAYING ? R.drawable.ic_equalizer : R.drawable.ic_radio);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            ImageView icon = row.findViewById(R.id.station_icon);
            icon.setImageResource(playing && selected.url.equals(row.getTag())
                    ? R.drawable.ic_equalizer : R.drawable.ic_play_circle);
        }
    }

    private void loadStations() {
        List<Station> saved = StationStore.load(this);
        list.removeAllViews();
        ((TextView) findViewById(R.id.station_count)).setText(getString(R.string.station_count, saved.size()));
        for (Station item : saved) {
            View row = getLayoutInflater().inflate(R.layout.station, list, false);
            row.setTag(item.url);
            ((TextView) row.findViewById(R.id.name)).setText(item.displayName());
            ((TextView) row.findViewById(R.id.address)).setText(item.url);
            TextView note = row.findViewById(R.id.note);
            note.setText(item.note);
            note.setVisibility(item.note.isEmpty() ? View.GONE : View.VISIBLE);
            View menu = row.findViewById(R.id.options);
            menu.setContentDescription(getString(R.string.station_options, item.displayName()));
            menu.setOnClickListener(v -> options(v, item));
            row.setOnClickListener(v -> listen(item.url));
            list.addView(row);
        }
        syncSelection();
        render();
    }

    private void options(View anchor, Station item) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(R.string.edit_station).setIcon(R.drawable.ic_edit)
                .setOnMenuItemClickListener(v -> { editor(item); return true; });
        menu.getMenu().add(R.string.delete).setIcon(R.drawable.ic_delete)
                .setOnMenuItemClickListener(v -> {
                    new MaterialAlertDialogBuilder(this).setTitle(R.string.delete_station)
                            .setMessage(item.displayName()).setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.delete, (dialog, w) -> {
                                StationStore.remove(this, item);
                                if (item.url.equals(text(input))) input.setText(Prefs.currentUrl(this));
                                loadStations();
                            }).show();
                    return true;
                });
        menu.show();
    }

    private TextInputEditText edit(LinearLayout form, int label, String value) {
        TextInputLayout box = new TextInputLayout(this);
        box.setHint(label);
        TextInputEditText edit = new TextInputEditText(box.getContext());
        if (label == R.string.station_note) {
            edit.setMinLines(2);
            edit.setMaxLines(5);
        } else edit.setSingleLine(true);
        if (label == R.string.station_url) edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        edit.setText(value);
        box.addView(edit);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        form.addView(box, params);
        return edit;
    }

    private void editor(Station original) {
        String draft = text(input);
        if (original == null && StationStore.find(StationStore.load(this), draft) != null) draft = "";
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), 0, dp(24), 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        TextInputEditText url = edit(form, R.string.station_url, original == null ? draft : original.url);
        TextInputEditText name = edit(form, R.string.station_name, original == null ? "" : original.name);
        TextInputEditText note = edit(form, R.string.station_note, original == null ? "" : original.note);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(original == null ? R.string.add_station : R.string.edit_station)
                .setView(scroll).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Station updated = new Station(text(name), text(url), text(note));
            if (!Station.valid(updated.url)) {
                url.setError(getString(R.string.url_scheme_error));
                return;
            }
            if (!StationStore.put(this, original, updated)) {
                url.setError(getString(R.string.station_exists));
                return;
            }
            if (!active() && status(this) != PAUSED) {
                Prefs.setCurrent(this, updated);
                input.setText(updated.url);
            }
            loadStations();
            dialog.dismiss();
            Snackbar.make(list, R.string.saved_station_message, Snackbar.LENGTH_SHORT).show();
        }));
        dialog.show();
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onStart() {
        super.onStart();
        ContextCompat.registerReceiver(this, changes, new IntentFilter(ACTION_STATE),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        loadStations();
        placePlayer();
    }

    @Override protected void onStop() {
        unregisterReceiver(changes);
        super.onStop();
    }
}
