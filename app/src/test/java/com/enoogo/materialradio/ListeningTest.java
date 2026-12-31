package com.enoogo.materialradio;

import org.junit.Test;
import static org.junit.Assert.*;

import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

public class ListeningTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private static long at(String time) {
        return ZonedDateTime.parse(time).toInstant().toEpochMilli();
    }

    @Test public void splitMidnightWithoutDoubleCounting() {
        long midnight = at("2027-01-01T00:00:00Z");
        for (Listening.Period unit : new Listening.Period[]{Listening.Period.DAY,
                Listening.Period.MONTH, Listening.Period.YEAR}) {
            Listening.Window before = new Listening.Window(unit, midnight - 1, UTC);
            Listening.Window after = new Listening.Window(unit, midnight, UTC);
            assertEquals(midnight, before.end);
            assertEquals(midnight, after.start);
            assertEquals(5_000, before.overlap(midnight - 5000, midnight + 10000));
            assertEquals(10_000, after.overlap(midnight - 5000, midnight + 10000));
            assertEquals(0, after.overlap(midnight - 5000, midnight));
        }
    }

    @Test public void mondayAndLeapMonth() {
        Listening.Window week = new Listening.Window(Listening.Period.WEEK, at("2027-01-03T10:00:00Z"), UTC);
        assertEquals(at("2026-12-28T00:00:00Z"), week.start);
        assertEquals(at("2027-01-04T00:00:00Z"), week.end);
        Listening.Window month = new Listening.Window(Listening.Period.MONTH, at("2024-02-29T13:00:00Z"), UTC);
        assertEquals(at("2024-03-01T00:00:00Z"), month.end);
        assertEquals(at("2024-02-01T00:00:00Z"), month.start);
    }

    @Test public void localCalendarHonorsDaylightSaving() {
        TimeZone ny = TimeZone.getTimeZone("America/New_York");
        Listening.Window spring = new Listening.Window(Listening.Period.DAY, at("2026-03-08T12:00:00Z"), ny);
        Listening.Window autumn = new Listening.Window(Listening.Period.DAY, at("2026-11-01T12:00:00Z"), ny);
        assertEquals(23 * 3600000, spring.end - spring.start);
        assertEquals(25 * 3600000, autumn.end - autumn.start);
    }

    @Test public void sessionsExcludePausesAndGroupByUrl() {
        long t = at("2026-06-14T11:00:00Z");
        Listening.Report report = new Listening.Report(new Listening.Window(Listening.Period.DAY, t, UTC));
        report.add("New", "A", t + 9000, t + 19000, true);
        report.add("Old", "A", t, t + 2000, false);
        report.add("New", "B", t - 4000, t, false);
        report.add("Next day", "C", t + 86400000, t + 86402000, false);
        assertEquals(16000, report.total);
        assertEquals(12000, report.byTime().get(0).total);
        assertEquals(2, report.stations.size());
        assertEquals(2, report.stations.get("A").sessions.size());
        assertEquals("A", report.liveUrl);
    }

    @Test public void englishTimerAndDuration() {
        assertEquals("30 min", Listening.timer(30));
        assertEquals("1 h 1 min", Listening.timer(61));
        assertEquals("1 h", Listening.timer(60));
        assertEquals("25h 1m 2s", Listening.duration(90062123L));
        assertEquals("<1s", Listening.duration(1));
    }

    @Test public void intervalsDoNotSpin() {
        assertEquals(0, RetryPolicy.delay(false, 1));
        assertEquals(5000, RetryPolicy.delay(true, 1));
        assertTrue(RetryPolicy.delay(false, 2) > 0);
        assertEquals(5000, RetryPolicy.delay(true, 2));
        assertEquals(60000, RetryPolicy.delay(false, 200));
    }

    @Test public void csvRoundTripKeepsQuotesAndLineBreaks() {
        List<Station> original = Arrays.asList(new Station("Radio, \"One\"", "https://example.org/Fm", "a\nb"),
                new Station("", "http://example.org/fm", ""));
        List<Station> parsed = StationStore.fromCsv("\uFEFF" + StationStore.toCsv(original));
        assertEquals(2, parsed.size());
        assertEquals(original.get(0).name, parsed.get(0).name);
        assertEquals(original.get(0).note, parsed.get(0).note);
        assertTrue(parsed.get(1).name.isEmpty());
        assertTrue(Station.valid(parsed.get(1).url));
        assertFalse(Station.valid("https:///missing-host"));
    }
    @Test public void dayStacksStationsAndSplitsAtHourBoundary() {
        long t = at("2026-03-11T07:00:00Z");
        Listening.Report report = new Listening.Report(new Listening.Window(Listening.Period.DAY, t, UTC));
        report.add("First", "one", t - 120000, t + 1200000, false);
        report.add("Other", "two", t + 1200000, t + 1800000, false);
        report.add("First", "one", t + 2100000, t + 2160000, false);
        assertEquals(24, report.timeline.bins.size());
        Timeline.Bin bin = report.timeline.bins.get(7);
        assertEquals(1860000, bin.total);
        assertEquals(2, bin.parts.size());
        assertEquals(1260000, (long) bin.parts.get(report.stations.get("one")));
        assertEquals(600000, (long) bin.parts.get(report.stations.get("two")));
        assertEquals(120000, report.timeline.bins.get(6).total);
        assertEquals(1860000, report.timeline.peak);
    }

    @Test public void chartMatchesWindowForAllPeriods() {
        long t = at("2024-02-29T12:00:00Z");
        for (Listening.Period unit : Listening.Period.values()) {
            Listening.Window window = new Listening.Window(unit, t, UTC);
            Listening.Report report = new Listening.Report(window);
            report.add("A", "a", window.start - 60000, t, false);
            report.add("B", "b", t, window.end + 60000, false);
            long total = report.timeline.bins.stream().mapToLong(b -> b.total).sum();
            assertEquals(window.end - window.start, total);
            assertEquals(report.total, total);
            assertEquals(unit == Listening.Period.DAY ? 24 : unit == Listening.Period.WEEK ? 7
                    : unit == Listening.Period.MONTH ? 29 : 12, report.timeline.bins.size());
            assertTrue(Timeline.step(report.timeline.peak) * 3 >= report.timeline.peak);
        }
    }

    @Test public void daylightSavingDayHandlesRepeatedHours() {
        TimeZone zone = TimeZone.getTimeZone("America/New_York");
        Listening.Report r = new Listening.Report(new Listening.Window(
                Listening.Period.DAY, at("2026-11-01T12:00:00Z"), zone));
        r.add("A", "a", r.window.start, r.window.end, false);
        assertEquals(25, r.timeline.bins.size());
        assertNotEquals(r.timeline.bins.get(1).title, r.timeline.bins.get(2).title);
        assertEquals(25 * 3600000, r.timeline.bins.stream().mapToLong(b -> b.total).sum());
        assertEquals(23, new Timeline(new Listening.Window(
                Listening.Period.DAY, at("2026-03-08T12:00:00Z"), zone)).bins.size());
    }

    @Test public void noDataAndLiveTailStayBounded() {
        long t = at("2026-06-14T10:59:59Z");
        Listening.Report r = new Listening.Report(new Listening.Window(Listening.Period.DAY,t,UTC));
        r.add("Live", "a", t, t + 500, true);
        r.timeline.add(r.stations.get("a"), t + 500, t + 2000);
        assertEquals(1000, r.timeline.bins.get(10).total);
        assertEquals(1000, r.timeline.bins.get(11).total);
        assertEquals(0, r.timeline.bins.get(12).total);
        assertTrue(Timeline.step(0) > 0);
    }
    @Test public void labelsKeepPartialMinutesAndHours() {
        assertEquals("90s", Timeline.tick(90_000));
        assertEquals("90m", Timeline.tick(5_400_000));
        assertEquals("1h", Timeline.tick(3_600_000));
        assertEquals("40m", Timeline.tick(2_400_000));
    }

    @Test public void dayWeekMonthYearOrder() {
        assertArrayEquals(new Listening.Period[]{Listening.Period.DAY, Listening.Period.WEEK,
                Listening.Period.MONTH, Listening.Period.YEAR}, Listening.Period.values());
    }
}
