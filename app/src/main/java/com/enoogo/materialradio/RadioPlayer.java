package com.enoogo.materialradio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;

import java.io.IOException;

/** Never make network-backed MediaPlayer calls (including release) on the UI thread. */
final class RadioPlayer {
    interface Events {
        void rendered(RadioPlayer player);
        void buffering(RadioPlayer player);
        void failed(RadioPlayer player);
    }

    static final AudioAttributes AUDIO = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();

    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("Radio stream");
    private final Handler audio;
    private final Events events;
    private volatile boolean closed;
    private MediaPlayer player;
    private boolean started;

    RadioPlayer(Events events) {
        this.events = events;
        thread.start();
        audio = new Handler(thread.getLooper());
    }

    void open(Context context, String url) {
        audio.post(() -> {
            if (closed) return;
            try {
                player = new MediaPlayer();
                player.setAudioAttributes(AUDIO);
                player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
                player.setOnPreparedListener(p -> {
                    if (closed) return;
                    try {
                        p.start();
                        started = true;
                        main.post(() -> events.rendered(this));
                    } catch (RuntimeException error) { failure(); }
                });
                player.setOnInfoListener((p, what, extra) -> {
                    if (!started || closed) return false;
                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                        main.post(() -> events.buffering(this));
                    } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                        main.post(() -> events.rendered(this));
                    }
                    return false;
                });
                player.setOnCompletionListener(p -> failure());
                player.setOnErrorListener((p, what, extra) -> {
                    failure();
                    return true;
                });
                player.setDataSource(url);
                player.prepareAsync();
            } catch (IOException | RuntimeException error) { failure(); }
        });
    }

    private void failure() {
        if (!closed) main.post(() -> events.failed(this));
    }

    void close() {
        closed = true;
        audio.postAtFrontOfQueue(() -> {
            try {
                if (player != null) player.release();
            } finally {
                player = null;
                thread.quit();
            }
        });
    }
}
