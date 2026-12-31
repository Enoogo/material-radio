package com.enoogo.materialradio;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** A single, non-animated canvas. Only visible history screens receive live ticks. */
public final class ListeningChart extends View {
    private static final int[] LIGHT = {0xffbd7000, 0xff2265a4, 0xff138064, 0xffb44877,
            0xff7354b5, 0xffbf4932, 0xff007c94, 0xff71852f};
    private static final int[] DARK = {0xffffbd57, 0xff82baff, 0xff5bd7a7, 0xffff98c7,
            0xffc5a6ff, 0xffff8e72, 0xff57d6e2, 0xffb6d673};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final float dp;
    private final int ink, grid, surface;
    private Listening.Report report;
    private List<Listening.Group> order;
    private float plotLeft, widthPerBar;
    private int selected = -1;
    private float downX, downY;
    private final int slop;
    private boolean tap;

    public ListeningChart(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        ink = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
        grid = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant);
        surface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainer);
        paint.setTextSize(Math.min(15 * dp, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                11, getResources().getDisplayMetrics())));
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusable(true);
        setClickable(true);
    }

    int color(Listening.Group station) {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int i = station.colorIndex;
        if (i >= 0 && i < LIGHT.length) return (night ? DARK : LIGHT)[i];
        return Color.HSVToColor(new float[]{(i * 137.508f) % 360, night ? .52f : .73f, night ? .95f : .66f});
    }

    GradientDrawable dot(Listening.Group station) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color(station));
        dot.setSize(Math.round(10 * dp), Math.round(10 * dp));
        return dot;
    }

    List<Listening.Group> legendOrder() { return order; }

    void bind(Listening.Report data) {
        report = data;
        order = new ArrayList<>(data.stations.values());
        order.sort(Comparator.comparingInt(group -> group.colorIndex));
        selected = -1;
        StringBuilder text = new StringBuilder(data.window.label());
        for (Timeline.Bin bar : data.timeline.bins) {
            if (bar.total > 0) text.append(". ").append(bar.title).append(", ").append(detail(bar));
        }
        setContentDescription(text.toString());
        invalidate();
    }

    private static String detail(Timeline.Bin bar) {
        StringBuilder rows = new StringBuilder();
        for (Map.Entry<Listening.Group, Long> part : bar.parts.entrySet()) {
            Listening.Group g = part.getKey();
            if (rows.length() > 0) rows.append("\n");
            rows.append(g.name.isEmpty() ? g.url : g.name).append("   ")
                    .append(Listening.duration(part.getValue()));
        }
        return rows.toString();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (report == null) return;
        Timeline chart = report.timeline;
        long step = Timeline.step(chart.peak);
        float top = paint.getTextSize() * .8f;
        float base = getHeight() - paint.getTextSize() * 1.85f;
        float height = base - top;
        // The middle tick (40m) can be wider than the maximum (1h).
        plotLeft = 0;
        for (int i = 1; i <= 3; i++) {
            plotLeft = Math.max(plotLeft, paint.measureText(Timeline.tick(i * step)));
        }
        plotLeft += 10 * dp;
        int n = chart.bins.size();
        widthPerBar = (getWidth() - plotLeft) / n;
        if (widthPerBar <= 0 || height <= 0) return;
        paint.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i <= 3; i++) {
            float y = base - height * i / 3;
            paint.setColor(grid);
            paint.setStrokeWidth(dp * .7f);
            canvas.drawLine(plotLeft, y, getWidth(), y, paint);
            paint.setColor(ink);
            canvas.drawText(i == 0 ? "0" : Timeline.tick(i * step), plotLeft - dp * 8,
                    y - (paint.ascent() + paint.descent()) / 2, paint);
        }
        float half = Math.min(14 * dp, widthPerBar * .36f);
        float radius = Math.min(5 * dp, half);
        float lastRight = -1;
        float pixelsPerMs = height / (step * 3);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            Timeline.Bin bar = chart.bins.get(i);
            float x = plotLeft + (i + .5f) * widthPerBar;
            if (i == selected) {
                paint.setColor(grid);
                canvas.drawRoundRect(x - .48f * widthPerBar, top, x + .48f * widthPerBar,
                        base, radius, radius, paint);
            }
            if (bar.total > 0) {
                float barHeight = Math.max(dp * 2, bar.total * pixelsPerMs);
                rect.set(x - half, base - barHeight, x + half, base + radius);
                clip.rewind();
                clip.addRoundRect(rect, radius, Math.min(radius, barHeight / 2), Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                float bottom = base;
                long stacked = 0;
                for (Listening.Group station : order) {
                    Long value = bar.parts.get(station);
                    if (value == null) continue;
                    stacked += value;
                    float y = base - barHeight * stacked / bar.total;
                    paint.setColor(color(station));
                    canvas.drawRect(x - half, y, x + half, bottom, paint);
                    if (bottom != base && bottom - y > 3 * dp) {
                        paint.setColor(surface);
                        canvas.drawLine(x - half, bottom, x + half, bottom, paint);
                    }
                    bottom = y;
                }
                canvas.restore();
            }
            if (tickAt(i)) {
                float w = paint.measureText(bar.label) / 2;
                float center = Math.min(x, getWidth() - w);
                if (center - w > lastRight) {
                    paint.setColor(ink);
                    canvas.drawText(bar.label, center, getHeight() - dp * 2, paint);
                    lastRight = center + w + dp * 3;
                }
            }
        }
    }

    private boolean tickAt(int i) {
        switch (report.window.period) {
            case DAY: return i % 4 == 0 || i == report.timeline.bins.size() - 1;
            case WEEK: return true;
            case MONTH: return i == 0 || (i + 1) % 5 == 0;
            case YEAR: return i % 2 == 0;
            default: return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (report == null || widthPerBar <= 0) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                tap = downX >= plotLeft;
                return tap;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(event.getY() - downY) > slop || Math.abs(event.getX() - downX) > slop) {
                    tap = false;
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                tap = false;
                return true;
            case MotionEvent.ACTION_UP:
                if (tap) {
                    selected = Math.min(report.timeline.bins.size() - 1, (int) ((downX - plotLeft) / widthPerBar));
                    performClick();
                }
                tap = false;
                return true;
            default:
                return false;
        }
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (report != null && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            int shift = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            selected = Math.max(0, Math.min(report.timeline.bins.size() - 1, selected + shift));
            Timeline.Bin bar = report.timeline.bins.get(selected);
            ViewCompat.setStateDescription(this, bar.title + ", " + Listening.duration(bar.total));
            invalidate();
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override public boolean performClick() {
        super.performClick();
        if (report == null) return false;
        if (selected < 0) {
            for (int i = 0; i < report.timeline.bins.size(); i++) {
                if (report.timeline.bins.get(i).total > 0) { selected = i; break; }
            }
            if (selected < 0) return false;
        }
        Timeline.Bin bar = report.timeline.bins.get(selected);
        invalidate();
        Context context = getContext();
        LinearLayout breakdown = new LinearLayout(context);
        breakdown.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(24 * dp);
        breakdown.setPadding(inset, 0, inset, 0);
        TextView total = new TextView(context);
        total.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium);
        total.setText(bar.total == 0 ? context.getString(R.string.empty_history) : Listening.duration(bar.total));
        total.setPadding(0, 0, 0, Math.round(8 * dp));
        breakdown.addView(total);
        for (Listening.Group group : order) {
            Long amount = bar.parts.get(group);
            if (amount == null) continue;
            LinearLayout row = new LinearLayout(context);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Math.round(44 * dp));
            TextView station = new TextView(context);
            station.setText(group.name.isEmpty() ? group.url : group.name);
            station.setCompoundDrawablesRelativeWithIntrinsicBounds(dot(group), null, null, null);
            station.setCompoundDrawablePadding(Math.round(8 * dp));
            row.addView(station, new LinearLayout.LayoutParams(0, -2, 1));
            TextView duration = new TextView(context);
            duration.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
            duration.setText(Listening.duration(amount));
            duration.setPadding(Math.round(12 * dp), 0, 0, 0);
            row.addView(duration);
            breakdown.addView(row);
        }
        ScrollView scroll = new ScrollView(context);
        scroll.addView(breakdown);
        new MaterialAlertDialogBuilder(context).setTitle(bar.title).setView(scroll)
                .setPositiveButton(R.string.ok, null)
                .setOnDismissListener(d -> { selected = -1; invalidate(); }).show();
        return true;
    }
}
