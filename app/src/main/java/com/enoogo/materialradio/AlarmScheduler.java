package com.enoogo.materialradio;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/** Schedules one exact daily alarm and reschedules it after every trigger. */
public final class AlarmScheduler {
    private static final int REQUEST_CODE = 4107;
    private static final String ACTION_AUTO_START = "com.enoogo.materialradio.AUTO_START";

    private AlarmScheduler() {
    }

    public static void scheduleAutoStart(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null || !Prefs.autoStartEnabled(context)) {
            cancelAutoStart(context);
            return;
        }
        int minutes = Prefs.autoStartMinutes(context);
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, minutes / 60);
        target.set(Calendar.MINUTE, minutes % 60);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (target.getTimeInMillis() <= System.currentTimeMillis()) {
            target.add(Calendar.DAY_OF_YEAR, 1);
        }

        PendingIntent pendingIntent = pendingIntent(context);
        if (!allowed(context)) {
            alarmManager.cancel(pendingIntent);
            return;
        }
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    target.getTimeInMillis(), pendingIntent);
        } catch (SecurityException revoked) {
            alarmManager.cancel(pendingIntent);
        }
    }

    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    public static void cancelAutoStart(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            alarmManager.cancel(pendingIntent(context));
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, ScheduleReceiver.class).setAction(ACTION_AUTO_START);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static String actionAutoStart() {
        return ACTION_AUTO_START;
    }
}
