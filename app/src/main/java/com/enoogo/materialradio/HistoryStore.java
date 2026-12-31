package com.enoogo.materialradio;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * One writer serializes events and queries. Even an unfinished row has a bounded end,
 * so a killed process cannot count the entire night as listening time.
 */
final class HistoryStore extends SQLiteOpenHelper {
    private static final long CHECKPOINT_MS = 60_000;
    private static HistoryStore instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 2,
            TimeUnit.SECONDS, new LinkedBlockingQueue<>());

    // Accessed on the main thread only.
    private Segment active;
    private Runnable listener;

    static HistoryStore get(Context context) {
        if (instance == null) instance = new HistoryStore(context.getApplicationContext());
        return instance;
    }

    private HistoryStore(Context context) {
        super(context, "listening.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sessions (_id INTEGER PRIMARY KEY, name TEXT NOT NULL, " +
                "url TEXT NOT NULL, started INTEGER NOT NULL, ended INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX by_end ON sessions(ended)");
        createPalette(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unknown history schema");
    }

    // Stable across reports and process restarts, independent of the station sort order.
    private static void createPalette(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE palette (id INTEGER PRIMARY KEY, url TEXT NOT NULL UNIQUE)");
    }

    private static void assignColors(SQLiteDatabase db, Listening.Report report) {
        for (Listening.Group group : report.stations.values()) {
            try (Cursor row = db.rawQuery("SELECT id FROM palette WHERE url=?", new String[]{group.url})) {
                if (row.moveToFirst()) {
                    group.colorIndex = row.getInt(0) - 1;
                    continue;
                }
            }
            group.colorIndex = addColor(db, group.url);
        }
    }

    private static int addColor(SQLiteDatabase db, String url) {
        ContentValues station = new ContentValues();
        station.put("url", url);
        return (int) db.insertWithOnConflict("palette", null, station, SQLiteDatabase.CONFLICT_IGNORE) - 1;
    }

    private static final class Segment {
        final Station station;
        final long wall = System.currentTimeMillis();
        final long tick = SystemClock.elapsedRealtime();
        long rowId = -1; // Worker only.

        Segment(Station station) { this.station = station; }
        long elapsed() { return SystemClock.elapsedRealtime() - tick; }
    }

    private final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            if (active == null) return;
            save(active, active.elapsed(), false);
            main.postDelayed(this, CHECKPOINT_MS);
        }
    };

    void watch(Runnable listener) { this.listener = listener; }

    void begin(Station station) {
        if (active != null) return;
        active = new Segment(station);
        main.postDelayed(checkpoint, CHECKPOINT_MS);
        if (listener != null) listener.run();
    }

    long finish() {
        if (active == null) return 0;
        main.removeCallbacks(checkpoint);
        long duration = active.elapsed();
        save(active, duration, true);
        active = null;
        if (listener != null) listener.run();
        return duration;
    }

    private void save(Segment segment, long duration, boolean last) {
        if (duration <= 0) return;
        worker.execute(() -> {
            try {
                ContentValues values = new ContentValues();
                values.put("ended", segment.wall + duration);
                SQLiteDatabase db = getWritableDatabase();
                if (segment.rowId == -1) {
                    values.put("name", segment.station.name);
                    values.put("url", segment.station.url);
                    values.put("started", segment.wall);
                    segment.rowId = db.insertOrThrow("sessions", null, values);
                    addColor(db, segment.station.url);
                } else {
                    db.update("sessions", values, "_id=?", new String[]{Long.toString(segment.rowId)});
                }
            } catch (SQLiteException error) {
                Log.e("History", "Cannot save listening time", error);
            } finally {
                if (last) close();
            }
        });
    }

    interface Result { void receive(Listening.Report report); }

    void query(Listening.Window window, Result result) {
        Segment current = active;
        long elapsed = current == null ? 0 : current.elapsed();
        worker.execute(() -> {
            Listening.Report report = new Listening.Report(window);
            if (current != null) {
                report.add(current.station.name, current.station.url, current.wall,
                        current.wall + Math.max(1, elapsed), true);
            }
            String[] args = {Long.toString(window.start), Long.toString(window.end),
                    Long.toString(current == null ? -1 : current.rowId)};
            try (Cursor rows = getReadableDatabase().rawQuery(
                    "SELECT name,url,started,ended FROM sessions WHERE ended>? AND started<? " +
                            "AND _id<>? ORDER BY started DESC", args)) {
                while (rows.moveToNext()) {
                    report.add(rows.getString(0), rows.getString(1), rows.getLong(2), rows.getLong(3), false);
                }
                assignColors(getWritableDatabase(), report);
                main.post(() -> result.receive(report));
            } catch (SQLiteException error) {
                Log.e("History", "Cannot read listening time", error);
                main.post(() -> result.receive(null));
            } finally {
                if (current == null) close();
            }
        });
    }
}
