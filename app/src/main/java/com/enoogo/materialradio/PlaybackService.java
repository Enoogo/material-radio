package com.enoogo.materialradio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;

public final class PlaybackService extends Service implements RadioPlayer.Events {
    static final String ACTION_PLAY = "com.enoogo.materialradio.PLAY";
    static final String ACTION_PAUSE = "com.enoogo.materialradio.PAUSE";
    static final String ACTION_RESUME = "com.enoogo.materialradio.RESUME";
    static final String ACTION_STOP = "com.enoogo.materialradio.STOP";
    static final String ACTION_STATE = "com.enoogo.materialradio.STATE";
    static final String EXTRA_URL = "url";
    static final int IDLE = 0, CONNECTING = 1, PLAYING = 2, PAUSED = 3, FAILED = 4, RETRYING = 5;
    private static final String CHANNEL = "playback";
    private static final int ACTIVE_ID = 1001, PAUSED_ID = 1002;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    // All state transitions happen on the main looper. Returning activities read the same snapshot.
    private static int state = IDLE;
    private static Station tuned;
    private static int failureText;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable stopTimer = () -> end(IDLE);
    private final Runnable connectTimer = () -> failed(this.player);
    private final Runnable retryTimer = this::connect;
    private MediaSession session;
    private RadioPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean ownsFocus;
    private int attempts;
    private long playingSince;
    private long listened;
    private boolean finished;

    static int status(Context c) {
        return state == IDLE && Prefs.get(c).getBoolean("paused", false) ? PAUSED : state;
    }

    static Station station(Context c) {
        if (tuned != null) return tuned;
        if (status(c) == PAUSED) return lastStation(c);
        return new Station(Prefs.currentName(c), Prefs.currentUrl(c), Prefs.currentNote(c));
    }

    private static Station lastStation(Context c) {
        SharedPreferences prefs = Prefs.get(c);
        return new Station(prefs.getString("tuned_name", Prefs.currentName(c)),
                prefs.getString("tuned_url", Prefs.currentUrl(c)), "");
    }

    static int caption(int value) {
        switch (value) {
            case CONNECTING: return R.string.buffering;
            case PLAYING: return R.string.playing;
            case PAUSED: return R.string.paused;
            case FAILED: return failureText;
            case RETRYING: return R.string.retrying;
            default: return R.string.ready_to_play;
        }
    }

    static void resume(Context c) {
        try {
            ContextCompat.startForegroundService(c, new Intent(c, PlaybackService.class)
                    .setAction(ACTION_RESUME));
        } catch (IllegalStateException | SecurityException ignored) {
            // The user can still resume via the notification if a background media key was blocked.
        }
    }

    static void dismissPause(Context c) {
        c.getSystemService(NotificationManager.class).cancel(PAUSED_ID);
        Prefs.get(c).edit().remove("paused").remove("resume_ms").apply();
        if (state == PAUSED || state == IDLE || state == FAILED) {
            tuned = null;
            state = IDLE;
            signal(c);
        }
    }

    private static void signal(Context c) {
        c.sendBroadcast(new Intent(ACTION_STATE).setPackage(c.getPackageName()));
    }

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) end(PAUSED);
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            end(PAUSED);
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener preferences = (prefs, key) -> {
        if (finished) return;
        if ("auto_stop_enabled".equals(key) || "auto_stop_minutes".equals(key)) {
            if (state == PLAYING) scheduleStop();
        } else if ("retry_on_error".equals(key) && state == RETRYING && !Prefs.retryOnError(this)) {
            end(FAILED);
        } else if ("delay_retry".equals(key) && state == RETRYING) {
            scheduleRetry();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    getString(R.string.notification_channel_title), NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.notification_channel_description));
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        Prefs.get(this).registerOnSharedPreferenceChangeListener(preferences);
        ContextCompat.registerReceiver(this, noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PAUSE.equals(action) || ACTION_STOP.equals(action)) {
            end(ACTION_PAUSE.equals(action) && tuned != null ? PAUSED : IDLE);
            return START_NOT_STICKY;
        }
        boolean resume = ACTION_RESUME.equals(action);
        boolean restore = intent == null && Prefs.shouldResume(this);
        if (!ACTION_PLAY.equals(action) && !resume && !restore) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (resume && !Prefs.get(this).getBoolean("paused", false) && player != null) return START_STICKY;
        finished = false;
        handler.removeCallbacksAndMessages(null);
        releaseStream();
        listened = resume ? Prefs.get(this).getLong("resume_ms", 0) : 0;
        attempts = 0;
        failureText = R.string.playback_error;
        if (resume || restore) {
            tuned = lastStation(this);
        } else {
            String url = intent.getStringExtra(EXTRA_URL);
            if (url == null) url = Prefs.currentUrl(this);
            Station saved = StationStore.find(StationStore.load(this), url);
            tuned = saved == null ? new Station("", url, "") : saved;
            Prefs.setCurrent(this, tuned);
        }
        state = CONNECTING;
        startForeground(ACTIVE_ID, notification(false));
        getSystemService(NotificationManager.class).cancel(PAUSED_ID);
        if (!Station.valid(tuned.url)) {
            end(FAILED);
            return START_NOT_STICKY;
        }
        Prefs.get(this).edit().remove("paused").putString("tuned_name", tuned.name)
                .putString("tuned_url", tuned.url).apply();
        Prefs.setShouldResume(this, true);
        if (!acquireFocus()) {
            failureText = R.string.focus_error;
            end(FAILED);
            return START_NOT_STICKY;
        }
        createSession();
        connect();
        return START_STICKY;
    }

    private boolean acquireFocus() {
        if (ownsFocus) return true;
        int result;
        if (Build.VERSION.SDK_INT >= 26) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(RadioPlayer.AUDIO)
                    .setOnAudioFocusChangeListener(focusListener, handler).build();
            result = audio.requestAudioFocus(focus);
        } else {
            result = audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);
        }
        ownsFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return ownsFocus;
    }

    private void createSession() {
        if (session == null) {
            session = new MediaSession(this, "Radio");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS |
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override public void onPause() { end(PAUSED); }
                @Override public void onStop() { end(IDLE); }
                @Override public void onPlay() {
                    if (state == RETRYING) connect();
                }
            }, handler);
            if (Build.VERSION.SDK_INT >= 31) {
                session.setMediaButtonBroadcastReceiver(new ComponentName(this, ResumeReceiver.class));
            } else {
                Intent key = new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(this, ResumeReceiver.class);
                session.setMediaButtonReceiver(PendingIntent.getBroadcast(this, 11, key,
                        PendingIntent.FLAG_UPDATE_CURRENT));
            }
            session.setActive(true);
        }
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, tuned.displayName())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, getString(R.string.app_name)).build());
    }

    private void connect() {
        handler.removeCallbacks(retryTimer);
        if (finished || player != null) return;
        update(CONNECTING);
        handler.postDelayed(connectTimer, 30_000);
        player = new RadioPlayer(this);
        player.open(getApplicationContext(), tuned.url);
    }

    @Override public void rendered(RadioPlayer source) {
        if (source != player || finished || state == PLAYING) return;
        handler.removeCallbacks(connectTimer);
        playingSince = SystemClock.elapsedRealtime();
        HistoryStore.get(this).begin(tuned);
        update(PLAYING);
        scheduleStop();
    }

    @Override public void buffering(RadioPlayer source) {
        if (player != source || finished || state != PLAYING) return;
        finishSegment();
        update(CONNECTING);
        handler.postDelayed(connectTimer, 30_000);
    }

    private void finishSegment() {
        handler.removeCallbacks(stopTimer);
        if (playingSince != 0) {
            long duration = HistoryStore.get(this).finish();
            if (duration >= 10_000) attempts = 0;
            listened += duration;
            playingSince = 0;
        }
    }

    private void scheduleStop() {
        handler.removeCallbacks(stopTimer);
        if (!Prefs.autoStopEnabled(this)) return;
        long total = listened + SystemClock.elapsedRealtime() - playingSince;
        handler.postDelayed(stopTimer, Math.max(0, Prefs.autoStopMinutes(this) * 60_000L - total));
    }

    @Override public void failed(RadioPlayer source) {
        if (source == null || source != player || finished) return;
        releaseStream();
        if (Prefs.retryOnError(this)) {
            attempts++;
            update(RETRYING);
            scheduleRetry();
        } else end(FAILED);
    }

    private void scheduleRetry() {
        handler.removeCallbacks(retryTimer);
        handler.postDelayed(retryTimer, RetryPolicy.delay(Prefs.delayedRetry(this), attempts));
    }

    private void releaseStream() {
        handler.removeCallbacks(connectTimer);
        finishSegment();
        if (player != null) {
            player.close();
            player = null;
        }
    }

    private void releaseResources() {
        handler.removeCallbacksAndMessages(null);
        releaseStream();
        if (session != null) {
            session.release();
            session = null;
        }
        if (ownsFocus) {
            if (Build.VERSION.SDK_INT >= 26) audio.abandonAudioFocusRequest(focus);
            else audio.abandonAudioFocus(focusListener);
            ownsFocus = false;
        }
    }

    private void end(int result) {
        if (finished) return;
        finished = true;
        releaseResources();
        Prefs.setShouldResume(this, false);
        state = result;
        boolean pause = result == PAUSED && tuned != null;
        Prefs.get(this).edit().putBoolean("paused", pause)
                .putLong("resume_ms", pause ? listened : 0).apply();
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (pause) postNotification(true);
        else {
            getSystemService(NotificationManager.class).cancel(PAUSED_ID);
            tuned = null;
        }
        signal(this);
        stopSelf();
    }

    private void update(int value) {
        state = value;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE |
                        PlaybackState.ACTION_STOP)
                .setState(value == PLAYING ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, value == PLAYING ? 1f : 0f).build());
        postNotification(false);
        signal(this);
    }

    private void postNotification(boolean paused) {
        try {
            getSystemService(NotificationManager.class).notify(paused ? PAUSED_ID : ACTIVE_ID,
                    notification(paused));
        } catch (SecurityException ignored) {
            // The user may have denied notifications. In-app controls still work.
        }
    }

    private Notification notification(boolean paused) {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 10, open, FLAGS);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_radio).setContentTitle(tuned.displayName())
                .setContentText(getString(caption(state))).setShowWhen(false).setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_TRANSPORT).setContentIntent(content)
                .setOngoing(!paused);
        if (paused) {
            Intent play = new Intent(this, PlaybackService.class).setAction(ACTION_RESUME);
            PendingIntent resume = Build.VERSION.SDK_INT >= 26
                    ? PendingIntent.getForegroundService(this, 12, play, FLAGS)
                    : PendingIntent.getService(this, 12, play, FLAGS);
            PendingIntent dismiss = PendingIntent.getBroadcast(this, 13,
                    new Intent(this, ResumeReceiver.class).setAction(ACTION_STOP), FLAGS);
            builder.addAction(R.drawable.ic_play_arrow, getString(R.string.resume), resume)
                    .addAction(R.drawable.ic_stop, getString(R.string.stop), dismiss)
                    .setDeleteIntent(dismiss);
        } else {
            builder.addAction(R.drawable.ic_pause, getString(R.string.pause), command(ACTION_PAUSE))
                    .addAction(R.drawable.ic_stop, getString(R.string.stop), command(ACTION_STOP));
            if (session != null) builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1));
            if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, action.hashCode(),
                new Intent(this, PlaybackService.class).setAction(action), FLAGS);
    }

    @Override public void onDestroy() {
        finished = true;
        releaseResources();
        if (state != PAUSED && state != FAILED) {
            tuned = null;
            state = IDLE;
            signal(this);
        }
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(preferences);
        unregisterReceiver(noisy);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
