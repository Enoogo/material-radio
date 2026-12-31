package com.enoogo.materialradio;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Splits half-open listening intervals at local hour, day or month boundaries. */
final class Timeline {
    static final class Bin {
        final long start, end;
        final String label, title;
        final Map<Listening.Group, Long> parts = new LinkedHashMap<>();
        long total;

        Bin(long start, long end, String label, String title) {
            this.start = start;
            this.end = end;
            this.label = label;
            this.title = title;
        }
    }

    final List<Bin> bins = new ArrayList<>();
    long peak;

    Timeline(Listening.Window window) {
        Calendar cursor = Calendar.getInstance(window.zone, Locale.US);
        cursor.setTimeInMillis(window.start);
        while (cursor.getTimeInMillis() < window.end) {
            long start = cursor.getTimeInMillis();
            String label, title;
            switch (window.period) {
                case DAY:
                    // Advance by actual hours. Repeated hours have distinct UTC offsets.
                    cursor.add(Calendar.HOUR_OF_DAY, 1);
                    label = window.format(start, "HH");
                    String pattern = window.end - window.start == 86_400_000L ? "HH:mm" : "HH:mm Z";
                    title = window.format(start, pattern) + " – "
                            + window.format(Math.min(window.end, cursor.getTimeInMillis()), pattern);
                    break;
                case YEAR:
                    cursor.add(Calendar.MONTH, 1);
                    label = window.format(start, "MMM");
                    title = window.format(start, "MMMM yyyy");
                    break;
                default:
                    cursor.add(Calendar.DATE, 1);
                    label = window.format(start, window.period == Listening.Period.WEEK ? "EEE" : "d");
                    title = window.format(start, "EEE, MMM d, yyyy");
            }
            if (window.period != Listening.Period.DAY) cursor.set(Calendar.HOUR_OF_DAY, 0);
            long until = Math.min(cursor.getTimeInMillis(), window.end);
            bins.add(new Bin(start, until, label, title));
        }
    }

    void add(Listening.Group station, long start, long end) {
        for (Bin bin : bins) {
            if (bin.start >= end) break;
            if (bin.end <= start) continue;
            long portion = Math.min(end, bin.end) - Math.max(start, bin.start);
            if (portion <= 0) continue;
            bin.parts.put(station, bin.parts.getOrDefault(station, 0L) + portion);
            bin.total += portion;
            peak = Math.max(peak, bin.total);
        }
    }

    /** A compact scale with three evenly spaced duration ticks. */
    private static final long[] STEPS = {1, 2, 5, 10, 15, 20, 30, 60, 120, 300, 600, 900, 1200, 1800,
                3600, 7200, 10800, 14400, 21600, 28800, 36000, 54000, 72000, 108000,
                180000, 360000, 540000, 720000, 900000};

    static long step(long maxMs) {
        for (long value : STEPS) if (value * 3000 >= maxMs) return value * 1000;
        return (maxMs / 10_800_000 + 1) * 3_600_000;
    }

    static String tick(long millis) {
        if (millis > 0 && millis % 3_600_000 == 0) return millis / 3_600_000 + "h";
        if (millis > 0 && millis % 60_000 == 0) return millis / 60_000 + "m";
        return millis / 1000 + "s";
    }
}
