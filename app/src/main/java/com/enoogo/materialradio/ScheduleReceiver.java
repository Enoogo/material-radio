package com.enoogo.materialradio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

/** Starts the playback foreground service at the configured daily time. */
public final class ScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!AlarmScheduler.actionAutoStart().equals(intent.getAction())
                || !Prefs.autoStartEnabled(context)) {
            return;
        }
        Intent service = new Intent(context, PlaybackService.class)
                .setAction(PlaybackService.ACTION_PLAY)
                .putExtra(PlaybackService.EXTRA_URL, Prefs.currentUrl(context));
        AlarmScheduler.scheduleAutoStart(context);
        if (PlaybackService.status(context) != PlaybackService.PLAYING
                && Station.valid(Prefs.currentUrl(context))) {
            try {
                ContextCompat.startForegroundService(context, service);
            } catch (SecurityException | IllegalStateException restricted) {
                android.util.Log.w("Schedule", "Background playback restricted by the system");
            }
        }
    }
}
