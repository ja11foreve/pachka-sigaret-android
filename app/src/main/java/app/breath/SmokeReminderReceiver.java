package app.breath;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.core.app.NotificationCompat;

public class SmokeReminderReceiver extends BroadcastReceiver {
    public static final String ACTION_REMIND = "app.breath.action.SMOKE_REMIND";
    private static final String CHANNEL_ID = "smoke_reminder";
    public static final int NOTIF_ID = 42;

    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences p = Prefs.get(context);
        boolean remindersOn = p.getBoolean(Prefs.REMINDERS_ON, false);
        long last = p.getLong(Prefs.LAST_SMOKE_WALL, 0L);
        long now = System.currentTimeMillis();
        Log.i("SmokeReminders", "alarm fired on=" + remindersOn + " last=" + last
                + " lateMs=" + (now - p.getLong(Prefs.REMINDER_DUE_WALL, 0L)));
        if (!remindersOn || last <= 0L) {
            SmokeReminders.cancel(context);
            return;
        }
        long cooldownUntil = p.getLong(Prefs.SMOKE_COOLDOWN_UNTIL, 0L);
        String text;
        if (cooldownUntil <= 0L) {
            text = context.getString(R.string.reminder_ready);
        } else {
            int hours = (int) Math.max(0L,
                    Math.round((now - cooldownUntil) / (double) SmokeReminders.HOUR_MS));
            if (hours <= 0) {
                text = context.getString(R.string.reminder_ready);
            } else {
                text = context.getResources().getQuantityString(R.plurals.hours_since, hours, hours);
            }
        }
        show(context, text);

        long due = p.getLong(Prefs.REMINDER_DUE_WALL, 0L);
        if (due <= 0L) due = now;
        due += SmokeReminders.HOUR_MS;
        while (due <= now) due += SmokeReminders.HOUR_MS;
        p.edit().putLong(Prefs.REMINDER_DUE_WALL, due).apply();
        SmokeReminders.scheduleNext(context);
    }

    private void show(Context context, String text) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                "Напоминание о перекуре", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Можно закурить: прошёл час с последней сигареты");
        nm.createNotificationChannel(ch);

        Intent open = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent craving = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_CRAVING, true);
        PendingIntent cravingPi = PendingIntent.getActivity(context, 12, craving,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .addAction(0, context.getString(R.string.craving_notif_action), cravingPi)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build();
        try {
            nm.notify(NOTIF_ID, n);
        } catch (SecurityException ignored) {
        }
    }
}
