package app.breath;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

/**
 * Hourly "you can smoke now" reminders after a counted smoker session.
 * First reminder is 60 minutes after the last smoked session, then every hour.
 * A new counted session resets the chain. Switching to free mode does not cancel it.
 */
public final class SmokeReminders {
    public static final long HOUR_MS = 60L * 60L * 1000L;
    private static final int REQUEST_CODE = 77;

    private SmokeReminders() {
    }

    public static void onSmokeDone(Context context) {
        long now = System.currentTimeMillis();
        Prefs.get(context).edit()
                .putLong(Prefs.LAST_SMOKE_WALL, now)
                .putLong(Prefs.REMINDER_DUE_WALL, now + HOUR_MS)
                .apply();
        scheduleNext(context);
    }

    public static void onExtraDone(Context context, long cooldownUntil) {
        long now = System.currentTimeMillis();
        Prefs.get(context).edit()
                .putLong(Prefs.LAST_SMOKE_WALL, now)
                .putLong(Prefs.REMINDER_DUE_WALL, cooldownUntil)
                .apply();
        scheduleNext(context);
    }

    public static void onModeChanged(Context context) {
        scheduleNext(context);
    }

    public static void cancel(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pendingIntent(context));
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(SmokeReminderReceiver.NOTIF_ID);
        }
    }

    public static void scheduleNext(Context context) {
        SharedPreferences p = Prefs.get(context);
        boolean remindersOn = p.getBoolean(Prefs.REMINDERS_ON, false);
        long last = p.getLong(Prefs.LAST_SMOKE_WALL, 0L);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        boolean canExact = Build.VERSION.SDK_INT < 31 || (am != null && am.canScheduleExactAlarms());
        Log.i("SmokeReminders", "scheduleNext on=" + remindersOn + " last=" + last + " exact=" + canExact);
        if (!remindersOn || last <= 0L) {
            cancel(context);
            return;
        }
        long now = System.currentTimeMillis();
        long due = p.getLong(Prefs.REMINDER_DUE_WALL, 0L);
        if (due <= 0L) {
            due = last + HOUR_MS;
        }
        while (due <= now) {
            due += HOUR_MS;
        }
        p.edit().putLong(Prefs.REMINDER_DUE_WALL, due).apply();

        PendingIntent pi = pendingIntent(context);
        Log.i("SmokeReminders", "schedule dueInSec=" + ((due - now) / 1000) + " exact=" + canExact);
        try {
            if (canExact) {
                // ColorOS/OxygenOS convert setExactAndAllowWhileIdle into a windowed alarm
                // (window up to ~75% of the lead time). setAlarmClock is delivered exactly.
                PendingIntent show = PendingIntent.getActivity(context, 1,
                        new Intent(context, MainActivity.class)
                                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(due, show), pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi);
            }
        } catch (SecurityException e) {
            Log.w("SmokeReminders", "exact denied, fallback: " + e);
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi);
            } catch (Exception ignored) {
            }
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent i = new Intent(context, SmokeReminderReceiver.class)
                .setAction(SmokeReminderReceiver.ACTION_REMIND);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
