package com.enoogo.materialradio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON-backed station list. It is intentionally small and needs no Room database. */
public final class StationStore {
    private static final String KEY_STATIONS = "stations_json";

    private StationStore() {
    }

    // Import the starter list once, even if the user later deletes all stations.
    static void initialize(Context context) {
        SharedPreferences prefs = Prefs.get(context);
        if (prefs.getBoolean("initialized_list", false)) return;
        List<Station> stations = load(context);
        StringBuilder csv = new StringBuilder();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                context.getResources().openRawResource(R.raw.stations), StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) csv.append(line).append('\n');
        } catch (IOException error) {
            return;
        }
        for (Station bundled : fromCsv(csv.toString())) {
            if (find(stations, bundled.url) == null) stations.add(bundled);
        }
        save(context, stations);
        if (Prefs.currentUrl(context).isEmpty() && !stations.isEmpty()) {
            Prefs.setCurrent(context, stations.get(0));
        }
        prefs.edit().putBoolean("initialized_list", true).apply();
    }

    static Station find(List<Station> stations, String url) {
        for (Station station : stations) {
            if (station.url.equals(url)) return station;
        }
        return null;
    }

    public static List<Station> load(Context context) {
        String raw = Prefs.get(context)
                .getString(KEY_STATIONS, "[]");
        List<Station> stations = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) {
                    continue;
                }
                String url = object.optString("url", "").trim();
                if (!url.isEmpty()) {
                    stations.add(new Station(object.optString("name", ""), url,
                            object.optString("note", "")));
                }
            }
        } catch (JSONException ignored) {
            // A malformed preference is treated as an empty list and can be replaced by import.
        }
        return stations;
    }

    public static void save(Context context, List<Station> stations) {
        JSONArray array = new JSONArray();
        for (Station station : stations) {
            JSONObject object = new JSONObject();
            try {
                object.put("name", station.name);
                object.put("url", station.url);
                object.put("note", station.note);
                array.put(object);
            } catch (JSONException ignored) {
                // JSONObject.put only fails for an invalid value, which cannot occur here.
            }
        }
        Prefs.get(context)
                .edit().putString(KEY_STATIONS, array.toString()).apply();
    }

    static boolean put(Context context, Station original, Station updated) {
        List<Station> stations = load(context);
        Station existing = find(stations, updated.url);
        if (existing != null && (original == null || !original.url.equals(updated.url))) {
            return false;
        }
        int index = original == null ? -1 : stations.indexOf(find(stations, original.url));
        if (index < 0) stations.add(updated);
        else stations.set(index, updated);
        save(context, stations);
        if ((original != null && original.url.equals(Prefs.currentUrl(context)))
                || Prefs.currentUrl(context).isEmpty()) {
            Prefs.setCurrent(context, updated);
        }
        return true;
    }

    public static void remove(Context context, Station station) {
        List<Station> stations = load(context);
        stations.removeIf(s -> s.url.equals(station.url));
        save(context, stations);
        if (station.url.equals(Prefs.currentUrl(context))) {
            Prefs.setCurrent(context, stations.isEmpty() ? new Station("", "", "") : stations.get(0));
            if (stations.isEmpty()) {
                Prefs.setAutoStartEnabled(context, false);
                AlarmScheduler.cancelAutoStart(context);
            }
        }
    }

    public static int merge(Context context, List<Station> imported) {
        Map<String, Station> byUrl = new LinkedHashMap<>();
        for (Station station : load(context)) {
            byUrl.put(station.url, station);
        }
        int addedOrUpdated = 0;
        for (Station station : imported) {
            if (station.url.isEmpty()) {
                continue;
            }
            byUrl.put(station.url, station);
            addedOrUpdated++;
        }
        save(context, new ArrayList<>(byUrl.values()));
        Station current = byUrl.get(Prefs.currentUrl(context));
        if (current != null) Prefs.setCurrent(context, current);
        else if (Prefs.currentUrl(context).isEmpty() && !byUrl.isEmpty()) {
            Prefs.setCurrent(context, byUrl.values().iterator().next());
        }
        return addedOrUpdated;
    }

    public static String toCsv(List<Station> stations) {
        StringBuilder csv = new StringBuilder("name,url,note\n");
        for (Station station : stations) {
            csv.append(escape(station.name)).append(',')
                    .append(escape(station.url)).append(',')
                    .append(escape(station.note)).append('\n');
        }
        return csv.toString();
    }

    private static String escape(String value) {
        String safe = value == null ? "" : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    public static List<Station> fromCsv(String text) {
        List<Station> stations = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) {
            return stations;
        }
        List<List<String>> rows = parseRows(text.replace("\uFEFF", ""));
        for (int i = 0; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (row.size() < 2) {
                continue;
            }
            String url = row.get(1).trim();
            if (Station.valid(url)) {
                stations.add(new Station(row.get(0), url, row.size() > 2 ? row.get(2) : ""));
            }
        }
        return stations;
    }

    private static List<List<String>> parseRows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if ((c == '\n' || c == '\r') && !quoted) {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(cell.toString());
                cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) {
                    rows.add(row);
                }
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }
}
