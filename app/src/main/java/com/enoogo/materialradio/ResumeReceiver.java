package com.enoogo.materialradio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

/** No service is needed while paused. Only an explicit media action resumes radio. */
public final class ResumeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Prefs.get(context).getBoolean("paused", false)) return;
        if (PlaybackService.ACTION_STOP.equals(intent.getAction())) {
            PlaybackService.dismissPause(context);
        } else if (Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            if (key == null || key.getAction() != KeyEvent.ACTION_DOWN || key.getRepeatCount() != 0) return;
            int code = key.getKeyCode();
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    || code == KeyEvent.KEYCODE_HEADSETHOOK) PlaybackService.resume(context);
        }
    }
}
