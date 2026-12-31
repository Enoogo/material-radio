package com.enoogo.materialradio;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

public final class HistoryActivity extends BaseActivity {
    private static final int[] TABS = {R.id.day, R.id.week, R.id.month, R.id.year};
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Set<String> expanded = new HashSet<>();
    private Listening.Period period = Listening.Period.DAY;
    private Listening.Window window;
    private long anchor;
    private int revision;
    private boolean visible;
    private boolean first = true;
    private HistoryStore history;
    private TextView date, total, empty;
    private View next;
    private LinearLayout summary;
    private ListeningChart chart;
    private com.google.android.material.chip.ChipGroup legend;
    private Listening.Report displayed;
    private long liveEnd, drawnDelta;
    private TextView liveGroup, liveSession;
    private long baseTotal, groupTotal, sessionTotal, lastTick;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            if (System.currentTimeMillis() >= window.end) {
                anchor = System.currentTimeMillis();
                refresh();
                return;
            }
            long delta = SystemClock.elapsedRealtime() - lastTick;
            total.setText(Listening.duration(baseTotal + delta));
            if (liveGroup != null) liveGroup.setText(Listening.duration(groupTotal + delta));
            if (liveSession != null) liveSession.setText(Listening.duration(sessionTotal + delta));
            if (displayed != null && displayed.liveUrl != null) {
                Listening.Group live = displayed.stations.get(displayed.liveUrl);
                displayed.timeline.add(live, liveEnd + drawnDelta, liveEnd + delta);
                drawnDelta = delta;
                chart.invalidate();
                for (int i = 0; i < summary.getChildCount(); i++) {
                    View row = summary.getChildAt(i);
                    Listening.Group group = (Listening.Group) row.getTag();
                    long elapsed = group.total + (group == live ? delta : 0);
                    ((LinearProgressIndicator) row.findViewById(R.id.share))
                            .setProgress(Math.max(1, (int) (elapsed * 1000 / (baseTotal + delta))));
                }
            }
            ui.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_history);
        history = HistoryStore.get(this);
        ((MaterialToolbar) findViewById(R.id.history_toolbar)).setNavigationOnClickListener(v -> finish());
        help(R.id.history_info, R.string.history, R.string.history_help);
        anchor = saved == null ? System.currentTimeMillis() : saved.getLong("day");
        if (saved != null) period = Listening.Period.values()[saved.getInt("period")];
        date = findViewById(R.id.anchor);
        total = findViewById(R.id.total);
        empty = findViewById(R.id.empty);
        summary = findViewById(R.id.summary);
        chart = findViewById(R.id.chart);
        legend = findViewById(R.id.legend);
        next = findViewById(R.id.next);
        findViewById(R.id.previous).setOnClickListener(v -> select(window.start - 1));
        next.setOnClickListener(v -> select(window.end));
        date.setOnClickListener(v -> pickDate());
        MaterialButtonToggleGroup tabs = findViewById(R.id.period);
        tabs.check(TABS[period.ordinal()]);
        tabs.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) for (int i = 0; i < TABS.length; i++) {
                if (TABS[i] == id && period.ordinal() != i) {
                    period = Listening.Period.values()[i];
                    select(anchor);
                    break;
                }
            }
        });
        Fragment restored = getSupportFragmentManager().findFragmentByTag("date");
        if (restored instanceof MaterialDatePicker) {
            // This tag is reserved for the single-date picker created below.
            @SuppressWarnings("unchecked")
            MaterialDatePicker<Long> picker = (MaterialDatePicker<Long>) restored;
            onDate(picker);
        }
    }

    private void select(long instant) {
        anchor = Math.min(instant, System.currentTimeMillis());
        first = true;
        expanded.clear();
        findViewById(R.id.history_scroll).scrollTo(0, 0);
        refresh();
    }

    // MaterialDatePicker represents the selected calendar date at UTC midnight.
    private static long dayIn(long instant, TimeZone from, TimeZone to) {
        Calendar value = Calendar.getInstance(from, Locale.US);
        value.setTimeInMillis(instant);
        Calendar day = Calendar.getInstance(to, Locale.US);
        day.clear();
        day.set(value.get(Calendar.YEAR), value.get(Calendar.MONTH), value.get(Calendar.DATE));
        return day.getTimeInMillis();
    }

    private void pickDate() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        long selection = dayIn(anchor, TimeZone.getDefault(), utc);
        long today = dayIn(System.currentTimeMillis(), TimeZone.getDefault(), utc);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.pick_date).setSelection(selection)
                .setCalendarConstraints(new CalendarConstraints.Builder().setEnd(today)
                        .setValidator(DateValidatorPointBackward.before(today)).build())
                .setPositiveButtonText(R.string.ok).setNegativeButtonText(R.string.cancel).build();
        onDate(picker);
        picker.show(getSupportFragmentManager(), "date");
    }

    private void onDate(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(value -> select(dayIn(value,
                TimeZone.getTimeZone("UTC"), TimeZone.getDefault())));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLong("day", anchor);
        out.putInt("period", period.ordinal());
        super.onSaveInstanceState(out);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        history.watch(this::refresh);
        refresh();
    }

    @Override protected void onStop() {
        visible = false;
        revision++;
        history.watch(null);
        ui.removeCallbacks(ticker);
        super.onStop();
    }

    private void refresh() {
        ui.removeCallbacks(ticker);
        int token = ++revision;
        window = new Listening.Window(period, anchor, TimeZone.getDefault());
        next.setEnabled(window.end <= System.currentTimeMillis());
        next.setAlpha(next.isEnabled() ? 1f : 0.3f);
        date.setText(window.label());
        date.setContentDescription(getString(R.string.pick_date) + ", " + window.label());
        lastTick = SystemClock.elapsedRealtime();
        history.query(window, report -> {
            if (visible && revision == token) show(report);
        });
    }

    private void show(Listening.Report report) {
        displayed = report;
        drawnDelta = 0;
        summary.removeAllViews();
        legend.removeAllViews();
        chart.setVisibility(report == null || report.stations.isEmpty() ? View.GONE : View.VISIBLE);
        legend.setVisibility(chart.getVisibility());
        TextView granularity = findViewById(R.id.granularity);
        granularity.setVisibility(chart.getVisibility());
        granularity.setText(period == Listening.Period.DAY ? R.string.hourly
                : period == Listening.Period.YEAR ? R.string.monthly : R.string.daily);
        liveGroup = null;
        liveSession = null;
        empty.setVisibility(report == null || report.stations.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(report == null ? R.string.history_error : R.string.empty_history);
        if (report == null) {
            total.setText("—");
            return;
        }
        chart.bind(report);
        baseTotal = report.total;
        total.setText(Listening.duration(baseTotal));
        for (Listening.Group group : chart.legendOrder()) {
            String name = new Station(group.name, group.url, "").displayName();
            TextView key = new TextView(this);
            key.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
            key.setText(name);
            key.setMaxLines(1);
            key.setEllipsize(android.text.TextUtils.TruncateAt.END);
            key.setCompoundDrawablesRelativeWithIntrinsicBounds(chart.dot(group), null, null, null);
            key.setCompoundDrawablePadding(Math.round(6 * getResources().getDisplayMetrics().density));
            legend.addView(key);
        }
        for (Listening.Group group : report.byTime()) {
            View row = getLayoutInflater().inflate(R.layout.history_station, summary, false);
            row.setTag(group);
            String name = new Station(group.name, group.url, "").displayName();
            ((TextView) row.findViewById(R.id.name)).setText(name);
            row.findViewById(R.id.station_color).setBackground(chart.dot(group));
            ((LinearProgressIndicator) row.findViewById(R.id.share)).setIndicatorColor(chart.color(group));
            ((TextView) row.findViewById(R.id.address)).setText(group.url);
            TextView time = row.findViewById(R.id.listened);
            time.setText(Listening.duration(group.total));
            ((LinearProgressIndicator) row.findViewById(R.id.share)).setProgress(
                    Math.max(1, (int) (group.total * 1000 / baseTotal)));
            if (group.url.equals(report.liveUrl)) {
                liveGroup = time;
                groupTotal = group.total;
                liveEnd = group.sessions.get(0).end;
            }
            if (first && summary.getChildCount() == 0) expanded.add(group.url);
            View toggle = row.findViewById(R.id.expand);
            toggle.setOnClickListener(v -> {
                if (!expanded.remove(group.url)) expanded.add(group.url);
                expand(row, group);
            });
            expand(row, group);
            summary.addView(row);
        }
        first = report.stations.isEmpty();
        if (liveGroup != null && System.currentTimeMillis() < window.end) ui.post(ticker);
    }

    private void expand(View row, Listening.Group group) {
        LinearLayout sessions = row.findViewById(R.id.segments);
        boolean open = expanded.contains(group.url);
        sessions.setVisibility(open ? View.VISIBLE : View.GONE);
        row.findViewById(R.id.indicator).setRotation(open ? 180f : 0f);
        ViewCompat.setStateDescription(row.findViewById(R.id.expand), open ? "Expanded" : "Collapsed");
        if (open && sessions.getChildCount() == 0) page(sessions, group, 0);
    }

    private void page(LinearLayout parent, Listening.Group group, int offset) {
        int limit = Math.min(offset + 25, group.sessions.size());
        for (int i = offset; i < limit; i++) {
            Listening.Session entry = group.sessions.get(i);
            View view = getLayoutInflater().inflate(R.layout.session, parent, false);
            String start = window.format(entry.start, "MMM d, yyyy");
            String end = window.format(entry.end, "MMM d, yyyy");
            boolean sameDay = start.equals(end);
            boolean changedOffset = window.zone.getOffset(entry.start) != window.zone.getOffset(entry.end);
            String pattern = changedOffset ? "HH:mm:ss Z" : "HH:mm:ss";
            String from = window.format(entry.start, pattern);
            String until = entry.live ? getString(R.string.live) : window.format(entry.end, pattern);
            ((TextView) view.findViewById(R.id.date)).setText(sameDay ? start : start + "   " + from);
            ((TextView) view.findViewById(R.id.span)).setText(sameDay
                    ? from + " – " + until : "– " + end + "   " + until);
            TextView duration = view.findViewById(R.id.elapsed);
            duration.setText(Listening.duration(entry.counted));
            if (entry.live) {
                sessionTotal = entry.counted;
                liveSession = duration;
            }
            parent.addView(view);
        }
        if (limit < group.sessions.size()) {
            MaterialButton more = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            more.setText(R.string.more);
            more.setOnClickListener(v -> {
                parent.removeView(v);
                page(parent, group, limit);
            });
            parent.addView(more);
        }
    }
}
