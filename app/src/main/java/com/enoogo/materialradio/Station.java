package com.enoogo.materialradio;

import androidx.annotation.NonNull;

/** A small immutable record for a saved broadcast stream. */
public final class Station {
    public final String name;
    public final String url;
    public final String note;

    public Station(String name, String url, String note) {
        this.name = name == null ? "" : name.trim();
        this.url = url == null ? "" : url.trim();
        this.note = note == null ? "" : note.trim();
    }

    static boolean valid(String url) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return false;
        try { return java.net.URI.create(url).getHost() != null; }
        catch (IllegalArgumentException e) { return false; }
    }

    String displayName() {
        if (!name.isEmpty()) return name;
        if (valid(url)) return java.net.URI.create(url).getHost();
        return url;
    }

    @NonNull
    @Override
    public String toString() {
        return name.isEmpty() ? url : name;
    }
}
