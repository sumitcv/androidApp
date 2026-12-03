package com.local.sysmonitor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Locale;

/**
 * Checks each once-a-minute sample and posts a notification when:
 *  - CPU stays at or above {@link #HIGH_CPU_PERCENT} for {@link #HIGH_CPU_MINUTES} samples in a row, or
 *  - battery temperature reaches {@link #HOT_BATTERY_C}.
 * Each alert waits {@link #COOLDOWN_MS} before it can fire again, so it never spams.
 */
final class AlertMonitor {

    static final int HIGH_CPU_PERCENT = 80;
    static final int HIGH_CPU_MINUTES = 5;
    static final float HOT_BATTERY_C = 42f;
    private static final long COOLDOWN_MS = 30 * 60_000L;

    static final String PREFS_NAME = "alerts";
    static final String KEY_CPU_ALERT_ON = "cpuAlertOn";
    static final String KEY_TEMP_ALERT_ON = "tempAlertOn";
    private static final String KEY_HIGH_STREAK = "highCpuStreak";
    private static final String KEY_LAST_CPU_ALERT = "lastCpuAlert";
    private static final String KEY_LAST_TEMP_ALERT = "lastTempAlert";

    private static final String CHANNEL_ID = "sysmonitorAlerts";
    private static final int NOTIFICATION_ID_CPU = 101;
    private static final int NOTIFICATION_ID_TEMP = 102;

    private AlertMonitor() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static boolean isAnyAlertOn(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.getBoolean(KEY_CPU_ALERT_ON, true) || prefs.getBoolean(KEY_TEMP_ALERT_ON, true);
    }

    static void check(Context context, StatsReader.Snapshot s) {
        SharedPreferences prefs = prefs(context);
        long now = System.currentTimeMillis();

        if (prefs.getBoolean(KEY_CPU_ALERT_ON, true) && s.overallCPUPercent >= 0) {
            int streak = s.overallCPUPercent >= HIGH_CPU_PERCENT ? prefs.getInt(KEY_HIGH_STREAK, 0) + 1 : 0;
            prefs.edit().putInt(KEY_HIGH_STREAK, streak).apply();
            if (streak >= HIGH_CPU_MINUTES && now - prefs.getLong(KEY_LAST_CPU_ALERT, 0) > COOLDOWN_MS) {
                notify(context, NOTIFICATION_ID_CPU, "🔥 CPU bahut busy hai",
                        "CPU " + streak + " minute se " + HIGH_CPU_PERCENT + "% se upar hai (abhi " + s.overallCPUPercent
                                + "%). Kaunsa app RAM/CPU le raha hai, dekhne ke liye tap karein.");
                prefs.edit().putLong(KEY_LAST_CPU_ALERT, now).putInt(KEY_HIGH_STREAK, 0).apply();
            }
        }

        if (prefs.getBoolean(KEY_TEMP_ALERT_ON, true) && !Float.isNaN(s.batteryTempC)
                && s.batteryTempC >= HOT_BATTERY_C && now - prefs.getLong(KEY_LAST_TEMP_ALERT, 0) > COOLDOWN_MS) {
            notify(context, NOTIFICATION_ID_TEMP, "🌡 Battery garam ho rahi hai",
                    String.format(Locale.US, "Battery %.0f°C pe hai. Bhaari apps band karein%s.",
                            s.batteryTempC, s.isCharging ? " aur charger thodi der hata dein" : ""));
            prefs.edit().putLong(KEY_LAST_TEMP_ALERT, now).apply();
        }
    }

    static boolean canNotify(Context context) {
        return Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    private static void notify(Context context, int id, String title, String text) {
        if (!canNotify(context)) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "SysMonitor alerts", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, id,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        manager.notify(id, notification);
    }
}
