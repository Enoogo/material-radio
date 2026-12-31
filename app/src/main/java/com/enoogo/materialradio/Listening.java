package com.enoogo.materialradio;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Local calendar windows are half-open. A day is not necessarily 24 hours. */
final class Listening {
    enum Period {
        DAY(Calendar.DATE), WEEK(Calendar.WEEK_OF_YEAR), MONTH(Calendar.MONTH), YEAR(Calendar.YEAR);
        final int field;
        Period(int field) { this.field = field; }
    }

    static final class Window {
        final Period period;
        final long start;
        final long end;
        final TimeZone zone;

        Window(Period period, long instant, TimeZone zone) {
            this.period = period;
            this.zone = zone;
            Calendar date = Calendar.getInstance(zone, Locale.US);
            date.setTimeInMillis(instant);
            if (period == Period.YEAR) date.set(Calendar.MONTH, Calendar.JANUARY);
            if (period == Period.YEAR || period == Period.MONTH) date.set(Calendar.DAY_OF_MONTH, 1);
            if (period == Period.WEEK) {
                date.add(Calendar.DAY_OF_MONTH, -(date.get(Calendar.DAY_OF_WEEK) + 5) % 7);
            }
            date.set(Calendar.HOUR_OF_DAY, 0);
            date.set(Calendar.MINUTE, 0);
            date.set(Calendar.SECOND, 0);
            date.set(Calendar.MILLISECOND, 0);
            start = date.getTimeInMillis();
            date.add(period.field, 1);
            date.set(Calendar.HOUR_OF_DAY, 0);
            end = date.getTimeInMillis();
        }

        long overlap(long from, long until) {
            return Math.max(0L, Math.min(until, end) - Math.max(from, start));
        }

        String format(long time, String pattern) {
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
            format.setTimeZone(zone);
            return format.format(time);
        }

        String label() {
            switch (period) {
                case YEAR: return format(start, "yyyy");
                case MONTH: return format(start, "MMMM yyyy");
                case WEEK:
                    String left = format(start, "yyyy").equals(format(end - 1, "yyyy"))
                            ? "MMM d" : "MMM d, yyyy";
                    return format(start, left) + " – " + format(end - 1, "MMM d, yyyy");
                default: return format(start, "EEE, MMM d, yyyy");
            }
        }
    }

    static final class Session {
        final long start, end, counted;
        final boolean live;

        Session(long start, long end, long counted, boolean live) {
            this.start = start;
            this.end = end;
            this.counted = counted;
            this.live = live;
        }
    }

    static final class Group {
        final String name, url;
        int colorIndex;
        long total;
        final List<Session> sessions = new ArrayList<>();

        Group(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    static final class Report {
        final Window window;
        final Timeline timeline;
        final Map<String, Group> stations = new LinkedHashMap<>();
        long total;
        String liveUrl;

        Report(Window window) {
            this.window = window;
            this.timeline = new Timeline(window);
        }

        void add(String name, String url, long start, long end, boolean live) {
            long counted = window.overlap(start, end);
            if (counted == 0) return;
            Group group = stations.get(url);
            if (group == null) {
                group = new Group(name, url);
                stations.put(url, group);
            }
            group.sessions.add(new Session(start, end, counted, live));
            timeline.add(group, start, end);
            group.total += counted;
            total += counted;
            if (live) liveUrl = url;
        }

        List<Group> byTime() {
            List<Group> result = new ArrayList<>(stations.values());
            Collections.sort(result, (a, b) -> Long.compare(b.total, a.total));
            return result;
        }
    }

    static String duration(long ms) {
        long seconds = ms / 1000;
        if (ms > 0 && seconds == 0) return "<1s";
        long hours = seconds / 3600;
        return (hours == 0 ? "" : hours + "h ")
                + (seconds < 60 ? "" : (seconds / 60 % 60) + "m ") + (seconds % 60) + "s";
    }

    static String timer(int minutes) {
        if (minutes < 60) return minutes + " min";
        return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " min");
    }
}
