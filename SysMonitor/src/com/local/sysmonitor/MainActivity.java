package com.local.sysmonitor;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** Full-screen live dashboard: CPU / RAM gauges plus one card per core, refreshed every second. */
public class MainActivity extends Activity {

    private static final long LIVE_REFRESH_MS = 1_000L;
    private static final int CORES_PER_ROW = 4;
    static final String EXTRA_PIN_WIDGET = "pinWidget";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private StatsReader.Snapshot previousSnapshot;

    private ProgressBar ringCPU;
    private ProgressBar ringRAM;
    private TextView textCPUPercent;
    private TextView textRAMPercent;
    private TextView textCPUFreq;
    private TextView textRAMDetail;
    private TextView textBattery;
    private TextView textStorage;
    private TextView textUptime;
    private LinearLayout coresContainer;

    private TextView[] coreNameViews = new TextView[0];
    private TextView[] corePercentViews = new TextView[0];
    private TextView[] coreFreqViews = new TextView[0];
    private ProgressBar[] coreBars = new ProgressBar[0];

    // New sections
    private static final int LIVE_POINTS = 60;
    private static final int TOP_APPS = 10;
    private static final long APPS_REFRESH_MS = 15_000L;
    private TextView textChargeTitle;
    private TextView textWatts;
    private TextView textChargeDetail;
    private TextView textDownload;
    private TextView textUpload;
    private LineGraphView graphLive;
    private LineGraphView graphHistory;
    private TextView textAppsStatus;
    private LinearLayout appsContainer;
    private final float[] liveValues = new float[LIVE_POINTS];
    private int liveCount;
    private int tickCount;
    private volatile boolean isLoadingApps;

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            showStats();
            if (tickCount++ % 10 == 0) {
                showHistory();
            }
            handler.postDelayed(this, LIVE_REFRESH_MS);
        }
    };

    private final Runnable appsTask = new Runnable() {
        @Override
        public void run() {
            loadTopApps();
            handler.postDelayed(this, APPS_REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF0D1424);
        getWindow().setNavigationBarColor(0xFF24123A);
        setContentView(R.layout.activity_main);

        ringCPU = findViewById(R.id.ringCPU);
        ringRAM = findViewById(R.id.ringRAM);
        textCPUPercent = findViewById(R.id.textCPUPercent);
        textRAMPercent = findViewById(R.id.textRAMPercent);
        textCPUFreq = findViewById(R.id.textCPUFreq);
        textRAMDetail = findViewById(R.id.textRAMDetail);
        textBattery = findViewById(R.id.textBattery);
        textStorage = findViewById(R.id.textStorage);
        textUptime = findViewById(R.id.textUptime);
        coresContainer = findViewById(R.id.coresContainer);
        findViewById(R.id.buttonPin).setOnClickListener(v -> requestPinWidget());

        textChargeTitle = findViewById(R.id.textChargeTitle);
        textWatts = findViewById(R.id.textWatts);
        textChargeDetail = findViewById(R.id.textChargeDetail);
        textDownload = findViewById(R.id.textDownload);
        textUpload = findViewById(R.id.textUpload);
        graphLive = findViewById(R.id.graphLive);
        graphHistory = findViewById(R.id.graphHistory);
        textAppsStatus = findViewById(R.id.textAppsStatus);
        appsContainer = findViewById(R.id.appsContainer);
        findViewById(R.id.buttonRefreshApps).setOnClickListener(v -> loadTopApps());
        setUpAlertSwitches();

        // Keep the minute timer running for alerts and history even without a widget.
        StatsWidgetProvider.scheduleRefresh(this);

        if (getIntent().getBooleanExtra(EXTRA_PIN_WIDGET, false)) {
            requestPinWidget();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        previousSnapshot = StatsReader.read(this); // baseline so the first tick already has usage %
        handler.postDelayed(refreshTask, 500);
        handler.post(appsTask);
        updateAlertNote();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refreshTask);
        handler.removeCallbacks(appsTask);
        // Let the widget catch up too (runs in the widget's own background thread).
        sendBroadcast(new Intent(this, StatsWidgetProvider.class).setAction("com.local.sysmonitor.ACTION_REFRESH"));
    }

    /** Asks the launcher to add the widget; the launcher shows its own "Add" confirmation. */
    private void requestPinWidget() {
        AppWidgetManager appWidgetManager = getSystemService(AppWidgetManager.class);
        if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported()) {
            appWidgetManager.requestPinAppWidget(new ComponentName(this, StatsWidgetProvider.class), null, null);
        } else {
            Toast.makeText(this, "Launcher ye support nahi karta. Long press → Widgets se lagaiye.", Toast.LENGTH_LONG).show();
        }
    }

    private void showStats() {
        StatsReader.Snapshot s = StatsReader.read(this);
        StatsReader.computeUsage(previousSnapshot, s);
        previousSnapshot = s;

        textCPUPercent.setText(StatsReader.percentText(s.overallCPUPercent));
        ringCPU.setProgress(Math.max(s.overallCPUPercent, 0));
        textCPUFreq.setText(s.isFreqReadable
                ? "⚙ " + StatsReader.formatGHz(s.avgCPUFreqKhz) + " / " + StatsReader.formatGHz(s.maxCPUFreqKhz)
                : "⚙ speed: n/a");
        textRAMPercent.setText(s.usedRAMPercent + "%");
        ringRAM.setProgress(s.usedRAMPercent);
        textRAMDetail.setText("🧠 " + StatsReader.RAMDetail(s) + " used");
        textBattery.setText(StatsReader.batteryLine(s));
        textStorage.setText(StatsReader.storageLine(s) + "\n      of " + StatsReader.formatGB(s.totalStorageBytes));
        textUptime.setText("⏱ Up " + StatsReader.formatUptime(s.uptimeMillis));
        showCharging(s);
        textDownload.setText("↓ " + StatsReader.formatSpeed(s.rxBytesPerSec));
        textUpload.setText("↑ " + StatsReader.formatSpeed(s.txBytesPerSec));
        if (s.overallCPUPercent >= 0) {
            if (liveCount < LIVE_POINTS) {
                liveValues[liveCount++] = s.overallCPUPercent;
            } else {
                System.arraycopy(liveValues, 1, liveValues, 0, LIVE_POINTS - 1);
                liveValues[LIVE_POINTS - 1] = s.overallCPUPercent;
            }
            graphLive.setValues(java.util.Arrays.copyOf(liveValues, liveCount), LIVE_POINTS);
        }

        ensureCoreCards(s.CPUCoreCount);
        for (int core = 0; core < s.CPUCoreCount; core++) {
            int percent = s.coreUsagePercent[core];
            int color = StatsReader.loadColor(percent);
            boolean isOnline = s.isCoreOnline[core];
            coreNameViews[core].setText("Core " + core + (s.isBigCore[core] ? " ★" : ""));
            coreNameViews[core].setTextColor(s.isBigCore[core] ? 0xFFFFD180 : 0xB3FFFFFF);
            corePercentViews[core].setText(isOnline ? StatsReader.percentText(percent) : "off");
            corePercentViews[core].setTextColor(isOnline ? color : 0x66FFFFFF);
            coreFreqViews[core].setText(isOnline ? StatsReader.formatGHz(s.coreCurKhz[core]) : "sleeping");
            coreBars[core].setProgress(Math.max(percent, 0));
            coreBars[core].setProgressTintList(ColorStateList.valueOf(color));
        }
    }

    private void showCharging(StatsReader.Snapshot s) {
        StringBuilder detail = new StringBuilder();
        if (s.isCharging) {
            textChargeTitle.setText("⚡ CHARGING" + (s.plugType.isEmpty() ? "" : "  ·  " + s.plugType));
            textWatts.setText(s.isCurrentKnown ? String.format(java.util.Locale.US, "%.1f W", s.batteryWatts()) : "-- W");
        } else {
            textChargeTitle.setText("🔋 NOT CHARGING");
            textWatts.setText(s.isCurrentKnown ? String.format(java.util.Locale.US, "−%.1f W", s.batteryWatts()) : "--");
        }
        if (s.batteryVoltageMV > 0) {
            detail.append(String.format(java.util.Locale.US, "Voltage: %.2f V", s.batteryVoltageMV / 1000f));
        }
        if (s.isCurrentKnown) {
            detail.append("\nCurrent: ").append(Math.abs(s.batteryCurrentMA)).append(" mA")
                    .append(s.isCharging ? " (andar ja raha)" : " (kharch ho raha)");
        }
        if (s.isCharging) {
            detail.append("\nSpeed: ").append(chargeSpeedLabel(s));
            if (s.chargeTimeRemainingMs > 0) {
                detail.append("\nFull hone me: ~").append(StatsReader.formatDuration(s.chargeTimeRemainingMs));
            }
        }
        textChargeDetail.setText(detail.toString());
    }

    private static String chargeSpeedLabel(StatsReader.Snapshot s) {
        float watts = s.batteryWatts();
        if (!s.isCurrentKnown) {
            return "--";
        }
        if (watts >= 25) {
            return "🚀 Super fast";
        }
        if (watts >= 12) {
            return "⚡ Fast";
        }
        if (watts >= 5) {
            return "🙂 Normal";
        }
        return s.batteryPercent >= 95 ? "🐢 Slow (battery lagbhag full)" : "🐢 Slow";
    }

    private void showHistory() {
        long[][] history = HistoryStore.load(this);
        float[] values = new float[history[1].length];
        for (int i = 0; i < values.length; i++) {
            values[i] = history[1][i];
        }
        graphHistory.setValues(values, HistoryStore.MAX_POINTS);
    }

    private void loadTopApps() {
        if (isLoadingApps) {
            return;
        }
        isLoadingApps = true;
        new Thread(() -> {
            AppMemoryReader.Result result = AppMemoryReader.read(this, TOP_APPS);
            runOnUiThread(() -> {
                isLoadingApps = false;
                if (!isFinishing()) {
                    showTopApps(result);
                }
            });
        }, "TopApps").start();
    }

    private void showTopApps(AppMemoryReader.Result result) {
        appsContainer.removeAllViews();
        if (result.error != null) {
            textAppsStatus.setOnClickListener(null);
            if ("usage".equals(result.error)) {
                textAppsStatus.setText("👉 Yahan tap karein aur SysMonitor ke liye \"Usage access\" on karein. Iske bina Android doosre apps ki RAM nahi dikhata.");
                textAppsStatus.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            } else if ("permission".equals(result.error)) {
                textAppsStatus.setText("Doosre apps ki RAM dekhne ke liye Android ek baar ki permission maangta hai. PC se ye command chalayein:\n"
                        + AppMemoryReader.GRANT_COMMAND);
            } else {
                textAppsStatus.setText("List nahi mil payi (" + result.error + ").");
            }
            return;
        }
        textAppsStatus.setOnClickListener(null);
        long maxKb = result.apps.isEmpty() ? 1 : result.apps.get(0).kiloBytes;
        textAppsStatus.setText("Tap karein → App info (wahan Force stop kar sakte hain). Har 15 sec update.");
        float density = getResources().getDisplayMetrics().density;
        for (AppMemoryReader.AppUsage app : result.apps) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, (int) (8 * density), 0, (int) (4 * density));

            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            TextView name = makeText(14, 0xFFFFFFFF, false);
            name.setText(app.label + (app.isSystem ? "  · system" : ""));
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView size = makeText(14, 0xFFFF80AB, true);
            size.setText(String.format(java.util.Locale.US, "%d MB", app.kiloBytes / 1024));
            line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(size);

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressDrawable(getDrawable(R.drawable.bar_rounded));
            bar.setProgress((int) (100 * app.kiloBytes / Math.max(1, maxKb)));
            bar.setProgressTintList(ColorStateList.valueOf(app.isSystem ? 0x99B388FF : 0xFFFF80AB));
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (5 * density));
            barParams.topMargin = (int) (4 * density);

            row.addView(line);
            row.addView(bar, barParams);
            row.setOnClickListener(v -> openAppInfo(app.packageName));
            appsContainer.addView(row);
        }
    }

    private void openAppInfo(String packageName) {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + packageName)));
        } catch (Exception e) {
            Toast.makeText(this, "Is process ka App info page nahi hai.", Toast.LENGTH_SHORT).show();
        }
    }

    private void setUpAlertSwitches() {
        android.content.SharedPreferences prefs = AlertMonitor.prefs(this);
        android.widget.Switch cpuSwitch = findViewById(R.id.switchCPUAlert);
        android.widget.Switch tempSwitch = findViewById(R.id.switchTempAlert);
        cpuSwitch.setChecked(prefs.getBoolean(AlertMonitor.KEY_CPU_ALERT_ON, true));
        tempSwitch.setChecked(prefs.getBoolean(AlertMonitor.KEY_TEMP_ALERT_ON, true));
        cpuSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(AlertMonitor.KEY_CPU_ALERT_ON, on).apply();
            if (on) {
                askNotificationPermission();
            }
        });
        tempSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(AlertMonitor.KEY_TEMP_ALERT_ON, on).apply();
            if (on) {
                askNotificationPermission();
            }
        });
        if (AlertMonitor.isAnyAlertOn(this)) {
            askNotificationPermission();
        }
    }

    private void askNotificationPermission() {
        if (!AlertMonitor.canNotify(this) && android.os.Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateAlertNote();
    }

    private void updateAlertNote() {
        TextView note = findViewById(R.id.textAlertNote);
        note.setText(AlertMonitor.canNotify(this)
                ? "Check har minute hota hai, jab screen on ho. Ek alert 30 minute me ek hi baar aayega."
                : "⚠ Notification permission band hai. Settings → Apps → SysMonitor → Notifications on karein.");
    }

    /** Builds the per-core cards once (rows of 4). */
    private void ensureCoreCards(int count) {
        if (coreBars.length == count) {
            return;
        }
        coresContainer.removeAllViews();
        coreNameViews = new TextView[count];
        corePercentViews = new TextView[count];
        coreFreqViews = new TextView[count];
        coreBars = new ProgressBar[count];
        float density = getResources().getDisplayMetrics().density;
        int gap = (int) (10 * density);
        int pad = getResources().getDimensionPixelSize(R.dimen.core_card_padding);
        float percentSizePx = getResources().getDimension(R.dimen.core_percent_size);

        LinearLayout row = null;
        for (int core = 0; core < count; core++) {
            if (core % CORES_PER_ROW == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (core > 0) {
                    rowParams.topMargin = gap;
                }
                coresContainer.addView(row, rowParams);
            }
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.card_bg);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (core % CORES_PER_ROW != 0) {
                cardParams.setMarginStart(gap);
            }

            coreNameViews[core] = makeText(13, 0xB3FFFFFF, false);
            corePercentViews[core] = makeText(30, 0xFFFFFFFF, true);
            corePercentViews[core].setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, percentSizePx);
            coreFreqViews[core] = makeText(12, 0x99FFFFFF, false);

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressDrawable(getDrawable(R.drawable.bar_rounded));
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (6 * density));
            barParams.topMargin = (int) (8 * density);
            barParams.bottomMargin = (int) (6 * density);
            coreBars[core] = bar;

            card.addView(coreNameViews[core]);
            card.addView(corePercentViews[core]);
            card.addView(bar, barParams);
            card.addView(coreFreqViews[core]);
            row.addView(card, cardParams);
        }
        // Pad a short last row so cards keep the same width.
        int remainder = count % CORES_PER_ROW;
        if (row != null && remainder != 0) {
            for (int i = remainder; i < CORES_PER_ROW; i++) {
                LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0, 0, 1f);
                spacer.setMarginStart(gap);
                row.addView(new LinearLayout(this), spacer);
            }
        }
    }

    private TextView makeText(float sizeSp, int color, boolean isBold) {
        TextView view = new TextView(this);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        if (isBold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }
}
