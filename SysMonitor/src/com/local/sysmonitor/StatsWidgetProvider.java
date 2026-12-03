package com.local.sysmonitor;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Home-screen widget. Refreshes on tap, and about once a minute while the screen is on
 * (a non-wakeup alarm, so it never wakes the tablet from sleep just to update).
 * Each refresh samples the CPU idle counters twice, ~0.7 s apart, to get live usage %.
 */
public class StatsWidgetProvider extends AppWidgetProvider {

    static final String ACTION_REFRESH = "com.local.sysmonitor.ACTION_REFRESH";
    private static final long REFRESH_INTERVAL_MS = 60_000L;
    private static final long USAGE_SAMPLE_GAP_MS = 700L;

    private static final int[] CORE_CELL_IDS = {R.id.cellCore0, R.id.cellCore1, R.id.cellCore2, R.id.cellCore3,
            R.id.cellCore4, R.id.cellCore5, R.id.cellCore6, R.id.cellCore7};
    private static final int[] CORE_NAME_IDS = {R.id.nameCore0, R.id.nameCore1, R.id.nameCore2, R.id.nameCore3,
            R.id.nameCore4, R.id.nameCore5, R.id.nameCore6, R.id.nameCore7};
    private static final int[] CORE_TEXT_IDS = {R.id.textCore0, R.id.textCore1, R.id.textCore2, R.id.textCore3,
            R.id.textCore4, R.id.textCore5, R.id.textCore6, R.id.textCore7};
    private static final int[] CORE_BAR_IDS = {R.id.barCore0, R.id.barCore1, R.id.barCore2, R.id.barCore3,
            R.id.barCore4, R.id.barCore5, R.id.barCore6, R.id.barCore7};

    @Override
    public void onReceive(Context context, Intent intent) {
        // Sampling sleeps briefly, so do the work off the main thread.
        PendingResult pendingResult = goAsync();
        new Thread(() -> {
            try {
                if (ACTION_REFRESH.equals(intent.getAction())) {
                    tick(context);
                } else {
                    StatsWidgetProvider.super.onReceive(context, intent);
                }
            } finally {
                pendingResult.finish();
            }
        }, "SysMonitorWidget").start();
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        StatsReader.Snapshot s = StatsReader.readWithUsage(context, USAGE_SAMPLE_GAP_MS);
        render(context, appWidgetManager, appWidgetIds, s);
        scheduleRefresh(context);
    }

    @Override
    public void onEnabled(Context context) {
        scheduleRefresh(context);
    }

    @Override
    public void onDisabled(Context context) {
        // Last widget removed: keep the minute timer only if alerts still need it.
        if (!AlertMonitor.isAnyAlertOn(context)) {
            AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            alarmManager.cancel(refreshIntent(context));
        }
    }

    /**
     * One monitoring step (every minute while the screen is on, or on tap): sample, save CPU history,
     * check alerts, refresh widgets. Must run off the main thread (it sleeps while sampling).
     */
    static void tick(Context context) {
        StatsReader.Snapshot s = StatsReader.readWithUsage(context, USAGE_SAMPLE_GAP_MS);
        HistoryStore.add(context, System.currentTimeMillis(), s.overallCPUPercent);
        AlertMonitor.check(context, s);
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        int[] ids = appWidgetManager.getAppWidgetIds(new ComponentName(context, StatsWidgetProvider.class));
        if (ids.length > 0) {
            render(context, appWidgetManager, ids, s);
        }
    }

    private static void render(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds, StatsReader.Snapshot s) {
        String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());

        for (int id : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_stats);

            views.setTextViewText(R.id.textTime, time);
            views.setTextViewText(R.id.textCPUPercent, StatsReader.percentText(s.overallCPUPercent));
            views.setProgressBar(R.id.ringCPU, 100, Math.max(s.overallCPUPercent, 0), false);
            views.setTextViewText(R.id.textRAMPercent, s.usedRAMPercent + "%");
            views.setProgressBar(R.id.ringRAM, 100, s.usedRAMPercent, false);

            views.setTextViewText(R.id.textCPUFreq, StatsReader.networkLine(s));
            views.setTextViewText(R.id.textRAMDetail, "🧠 " + StatsReader.RAMDetail(s));
            views.setTextViewText(R.id.textBattery, StatsReader.powerLine(s));
            views.setTextViewText(R.id.textStorage, StatsReader.storageLine(s));

            renderCores(views, s);

            views.setTextViewText(R.id.textFooter, "⏱ Up " + StatsReader.formatUptime(s.uptimeMillis) + "   ·   tap ↻");
            views.setOnClickPendingIntent(R.id.widgetRoot, refreshIntent(context));
            appWidgetManager.updateAppWidget(id, views);
        }
    }

    /** One chip per core (up to 8): name, usage %, and a bar coloured by load. ★ = big/fast core. */
    private static void renderCores(RemoteViews views, StatsReader.Snapshot s) {
        for (int core = 0; core < CORE_CELL_IDS.length; core++) {
            if (core >= s.CPUCoreCount) {
                views.setViewVisibility(CORE_CELL_IDS[core], View.GONE);
                continue;
            }
            views.setViewVisibility(CORE_CELL_IDS[core], View.VISIBLE);
            int percent = s.coreUsagePercent[core];
            int color = StatsReader.loadColor(percent);
            boolean isOnline = s.isCoreOnline[core];

            views.setTextViewText(CORE_NAME_IDS[core], StatsReader.coreName(s, core));
            views.setTextColor(CORE_NAME_IDS[core], s.isBigCore[core] ? 0xFFFFD180 : 0x99FFFFFF);
            views.setTextViewText(CORE_TEXT_IDS[core], isOnline ? StatsReader.percentText(percent) : "off");
            views.setTextColor(CORE_TEXT_IDS[core], isOnline ? color : 0x66FFFFFF);
            views.setProgressBar(CORE_BAR_IDS[core], 100, Math.max(percent, 0), false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setColorStateList(CORE_BAR_IDS[core], "setProgressTintList", ColorStateList.valueOf(color));
            }
        }
    }

    /** Starts (or restarts) the once-a-minute timer. Also called by the app screen so alerts work without a widget. */
    static void scheduleRefresh(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pendingIntent = refreshIntent(context);
        alarmManager.cancel(pendingIntent);
        // ELAPSED_REALTIME (not _WAKEUP): only fires while the device is awake.
        alarmManager.setRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + REFRESH_INTERVAL_MS, REFRESH_INTERVAL_MS, pendingIntent);
    }

    private static PendingIntent refreshIntent(Context context) {
        Intent intent = new Intent(context, StatsWidgetProvider.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
