package com.local.sysmonitor;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Arrays;
import java.util.Locale;

/**
 * Reads RAM, CPU, battery and storage figures that a normal app is allowed to see.
 *
 * CPU usage %: Android 8+ blocks /proc/stat for apps, so usage is worked out from the
 * per-core idle counters in /sys/devices/system/cpu/cpuN/cpuidle/stateX/time (microseconds
 * spent idle). Two snapshots are compared: busy% = 100 - (idle time gained / wall time passed).
 */
final class StatsReader {

    private static final int MAX_CPU_CORES = 16;
    private static final String CPU_SYSFS_ROOT = "/sys/devices/system/cpu/cpu";

    static final class Snapshot {
        long totalRAMBytes;
        long availRAMBytes;
        int usedRAMPercent;

        int CPUCoreCount;
        boolean isFreqReadable;
        long avgCPUFreqKhz;
        long maxCPUFreqKhz;

        // Per-core details, index = core number.
        long[] coreCurKhz = new long[0];
        long[] coreMaxKhz = new long[0];
        long[] coreIdleMicros = new long[0];
        boolean[] isCoreOnline = new boolean[0];
        boolean[] isBigCore = new boolean[0];
        long sampleNanos;

        // Filled by computeUsage(); -1 = not known yet.
        int[] coreUsagePercent = new int[0];
        int overallCPUPercent = -1;
        boolean isUsageReadable;

        int batteryPercent = -1;
        float batteryTempC = Float.NaN;
        boolean isCharging;

        // Charging details (battery side: what actually goes into the battery).
        String plugType = "";          // "AC", "USB", "Wireless", "Dock" or ""
        int batteryVoltageMV = -1;
        int batteryCurrentMA = 0;      // positive = charging, negative = draining
        boolean isCurrentKnown;
        long chargeTimeRemainingMs = -1;

        // Network byte counters (all interfaces), used for live speed.
        long rxBytes = -1;
        long txBytes = -1;
        // Filled by computeUsage(); bytes per second, -1 = unknown.
        long rxBytesPerSec = -1;
        long txBytesPerSec = -1;

        long freeStorageBytes;
        long totalStorageBytes;

        long uptimeMillis;

        /** Power going into (or out of) the battery, in watts. */
        float batteryWatts() {
            return isCurrentKnown && batteryVoltageMV > 0 ? Math.abs(batteryCurrentMA) * batteryVoltageMV / 1_000_000f : 0f;
        }
    }

    private static final String PREFS_NAME = "statsReader";
    private static final String PREF_CURRENT_IS_MICRO = "currentIsMicroAmps";

    private StatsReader() {}

    static Snapshot read(Context context) {
        Context appContext = context.getApplicationContext();
        Snapshot snapshot = new Snapshot();
        readRAM(appContext, snapshot);
        readCPU(snapshot);
        readBattery(appContext, snapshot);
        readCharging(appContext, snapshot);
        readStorage(snapshot);
        snapshot.rxBytes = TrafficStats.getTotalRxBytes();
        snapshot.txBytes = TrafficStats.getTotalTxBytes();
        snapshot.uptimeMillis = SystemClock.elapsedRealtime();
        return snapshot;
    }

    /** Takes two readings {@code gapMillis} apart and returns the second one with usage % filled in. */
    static Snapshot readWithUsage(Context context, long gapMillis) {
        Snapshot first = read(context);
        SystemClock.sleep(gapMillis);
        Snapshot second = read(context);
        computeUsage(first, second);
        return second;
    }

    /** Fills {@code current.coreUsagePercent} and {@code overallCPUPercent} by comparing with {@code previous}. */
    static void computeUsage(Snapshot previous, Snapshot current) {
        int cores = current.CPUCoreCount;
        current.coreUsagePercent = new int[cores];
        Arrays.fill(current.coreUsagePercent, -1);
        current.overallCPUPercent = -1;
        current.isUsageReadable = false;
        if (previous == null || previous.CPUCoreCount != cores || cores == 0) {
            return;
        }
        double wallMicros = (current.sampleNanos - previous.sampleNanos) / 1000.0;
        if (wallMicros <= 0) {
            return;
        }
        if (previous.rxBytes >= 0 && current.rxBytes >= previous.rxBytes) {
            double seconds = wallMicros / 1_000_000.0;
            current.rxBytesPerSec = Math.round((current.rxBytes - previous.rxBytes) / seconds);
            current.txBytesPerSec = Math.round(Math.max(0, current.txBytes - previous.txBytes) / seconds);
        }
        double busySum = 0;
        int counted = 0;
        for (int core = 0; core < cores; core++) {
            if (current.coreIdleMicros[core] < 0 || previous.coreIdleMicros[core] < 0) {
                continue; // idle counters not readable for this core
            }
            int percent;
            if (!current.isCoreOnline[core]) {
                percent = 0;
            } else {
                double idleGain = current.coreIdleMicros[core] - previous.coreIdleMicros[core];
                double busy = 100.0 * (1.0 - idleGain / wallMicros);
                percent = (int) Math.round(Math.max(0, Math.min(100, busy)));
            }
            current.coreUsagePercent[core] = percent;
            busySum += percent;
            counted++;
        }
        if (counted > 0) {
            current.isUsageReadable = true;
            current.overallCPUPercent = (int) Math.round(busySum / counted);
        }
    }

    private static void readRAM(Context context, Snapshot snapshot) {
        ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
        activityManager.getMemoryInfo(memoryInfo);
        snapshot.totalRAMBytes = memoryInfo.totalMem;
        snapshot.availRAMBytes = memoryInfo.availMem;
        if (memoryInfo.totalMem > 0) {
            snapshot.usedRAMPercent = (int) Math.round(100.0 * (memoryInfo.totalMem - memoryInfo.availMem) / memoryInfo.totalMem);
        }
    }

    private static void readCPU(Snapshot snapshot) {
        int coreCount = 0;
        while (coreCount < MAX_CPU_CORES && new File(CPU_SYSFS_ROOT + coreCount).exists()) {
            coreCount++;
        }
        snapshot.CPUCoreCount = coreCount;
        snapshot.coreCurKhz = new long[coreCount];
        snapshot.coreMaxKhz = new long[coreCount];
        snapshot.coreIdleMicros = new long[coreCount];
        snapshot.isCoreOnline = new boolean[coreCount];
        snapshot.isBigCore = new boolean[coreCount];
        snapshot.coreUsagePercent = new int[coreCount];
        Arrays.fill(snapshot.coreUsagePercent, -1);

        long[] capacities = new long[coreCount];
        long topCapacity = -1;
        long topMaxKhz = -1;
        long curSum = 0;
        long maxSum = 0;
        int freqCores = 0;

        snapshot.sampleNanos = System.nanoTime(); // monotonic, pauses in deep sleep like the idle counters
        for (int core = 0; core < coreCount; core++) {
            String dir = CPU_SYSFS_ROOT + core;
            long online = readLong(dir + "/online"); // cpu0 often has no "online" file: treat as online
            long maxKhz = readLong(dir + "/cpufreq/cpuinfo_max_freq");
            long curKhz = readLong(dir + "/cpufreq/scaling_cur_freq");
            snapshot.isCoreOnline[core] = online != 0;
            snapshot.coreMaxKhz[core] = Math.max(maxKhz, 0);
            snapshot.coreCurKhz[core] = snapshot.isCoreOnline[core] ? Math.max(curKhz, 0) : 0;
            snapshot.coreIdleMicros[core] = readIdleMicros(dir + "/cpuidle");
            capacities[core] = readLong(dir + "/cpu_capacity");
            topCapacity = Math.max(topCapacity, capacities[core]);
            topMaxKhz = Math.max(topMaxKhz, maxKhz);
            if (maxKhz > 0) {
                curSum += snapshot.coreCurKhz[core];
                maxSum += maxKhz;
                freqCores++;
            }
        }

        // "Big" (fast) cores: anything above the slowest cluster, by cpu_capacity (fall back to max frequency).
        // Works for 2-cluster chips (6+2) and 3-cluster chips (4+3+1).
        boolean hasCapacity = topCapacity > 0;
        long lowCapacity = Long.MAX_VALUE;
        long lowMaxKhz = Long.MAX_VALUE;
        for (int core = 0; core < coreCount; core++) {
            if (capacities[core] > 0) {
                lowCapacity = Math.min(lowCapacity, capacities[core]);
            }
            if (snapshot.coreMaxKhz[core] > 0) {
                lowMaxKhz = Math.min(lowMaxKhz, snapshot.coreMaxKhz[core]);
            }
        }
        for (int core = 0; core < coreCount; core++) {
            snapshot.isBigCore[core] = hasCapacity ? capacities[core] > lowCapacity : snapshot.coreMaxKhz[core] > lowMaxKhz;
        }

        snapshot.isFreqReadable = freqCores > 0 && curSum > 0;
        if (freqCores > 0) {
            snapshot.avgCPUFreqKhz = curSum / freqCores;
            snapshot.maxCPUFreqKhz = maxSum / freqCores;
        }
    }

    /** Sum of time (µs) spent in every idle state of one core, or -1 if not readable. */
    private static long readIdleMicros(String cpuidleDir) {
        long total = 0;
        boolean found = false;
        for (int state = 0; state < 10; state++) {
            long t = readLong(cpuidleDir + "/state" + state + "/time");
            if (t < 0) {
                break;
            }
            total += t;
            found = true;
        }
        return found ? total : -1;
    }

    private static void readBattery(Context context, Snapshot snapshot) {
        Intent batteryIntent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (batteryIntent == null) {
            return;
        }
        int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) {
            snapshot.batteryPercent = Math.round(100f * level / scale);
        }
        int tempTenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        if (tempTenths != Integer.MIN_VALUE) {
            snapshot.batteryTempC = tempTenths / 10f;
        }
        int status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        snapshot.isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
    }

    /**
     * Charger type, battery voltage and current. BATTERY_PROPERTY_CURRENT_NOW is meant to be µA, but some
     * phones (e.g. many OnePlus/Oppo builds) report mA. Once a value too big to be mA is seen, the device is
     * remembered as a µA device.
     */
    private static void readCharging(Context context, Snapshot snapshot) {
        Intent batteryIntent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (batteryIntent != null) {
            snapshot.batteryVoltageMV = batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
            switch (batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                case BatteryManager.BATTERY_PLUGGED_AC: snapshot.plugType = "AC charger"; break;
                case BatteryManager.BATTERY_PLUGGED_USB: snapshot.plugType = "USB (PC)"; break;
                case BatteryManager.BATTERY_PLUGGED_WIRELESS: snapshot.plugType = "Wireless"; break;
                case 8: snapshot.plugType = "Dock"; break; // BATTERY_PLUGGED_DOCK (API 33)
                default: snapshot.plugType = "";
            }
        }
        BatteryManager batteryManager = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
        if (batteryManager == null) {
            return;
        }
        int raw = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        if (raw != Integer.MIN_VALUE && raw != 0) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean isMicro = prefs.getBoolean(PREF_CURRENT_IS_MICRO, false);
            if (!isMicro && Math.abs(raw) > 20_000) {
                isMicro = true;
                prefs.edit().putBoolean(PREF_CURRENT_IS_MICRO, true).apply();
            }
            int milliAmps = isMicro ? raw / 1000 : raw;
            // Most devices: positive while charging. Some report the opposite sign; fix it using the charge state.
            if (snapshot.isCharging && milliAmps < 0 || !snapshot.isCharging && snapshot.plugType.isEmpty() && milliAmps > 0) {
                milliAmps = -milliAmps;
            }
            snapshot.batteryCurrentMA = milliAmps;
            snapshot.isCurrentKnown = true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && snapshot.isCharging) {
            snapshot.chargeTimeRemainingMs = batteryManager.computeChargeTimeRemaining();
        }
    }

    private static void readStorage(Snapshot snapshot) {
        StatFs statFs = new StatFs(Environment.getDataDirectory().getPath());
        snapshot.freeStorageBytes = statFs.getAvailableBytes();
        snapshot.totalStorageBytes = statFs.getTotalBytes();
    }

    private static long readLong(String path) {
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String line = reader.readLine();
            return line == null ? -1 : Long.parseLong(line.trim());
        } catch (Exception e) {
            return -1;
        }
    }

    // ---- formatting helpers shared by the widget and the activity ----

    static String formatGB(long bytes) {
        return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    static String formatGHz(long khz) {
        return String.format(Locale.US, "%.2f GHz", khz / 1_000_000.0);
    }

    static String formatShortGHz(long khz) {
        return String.format(Locale.US, "%.1fG", khz / 1_000_000.0);
    }

    static String formatUptime(long millis) {
        long minutes = millis / 60_000;
        long days = minutes / (60 * 24);
        long hours = (minutes / 60) % 24;
        long mins = minutes % 60;
        return days > 0 ? days + "d " + hours + "h" : hours + "h " + mins + "m";
    }

    static String percentText(int percent) {
        return percent < 0 ? "--" : percent + "%";
    }

    static String coreName(Snapshot s, int core) {
        return "C" + core + (s.isBigCore[core] ? "★" : "");
    }

    /** Green when relaxed, amber when busy, red when maxed out. */
    static int loadColor(int percent) {
        if (percent < 0) {
            return 0x66FFFFFF;
        }
        if (percent < 40) {
            return 0xFF69F0AE;
        }
        if (percent < 75) {
            return 0xFFFFD740;
        }
        return 0xFFFF5252;
    }

    static String batteryLine(Snapshot s) {
        if (s.batteryPercent < 0) {
            return "🔋 --";
        }
        String temp = Float.isNaN(s.batteryTempC) ? "" : String.format(Locale.US, "  🌡 %.0f°C", s.batteryTempC);
        return (s.isCharging ? "⚡ " : "🔋 ") + s.batteryPercent + "%" + temp;
    }

    /** "1.2 MB/s", "340 KB/s", "0 B/s". */
    static String formatSpeed(long bytesPerSec) {
        if (bytesPerSec < 0) {
            return "--";
        }
        if (bytesPerSec >= 1024L * 1024) {
            return String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024));
        }
        if (bytesPerSec >= 1024) {
            return (bytesPerSec / 1024) + " KB/s";
        }
        return bytesPerSec + " B/s";
    }

    static String networkLine(Snapshot s) {
        return "↓ " + formatSpeed(s.rxBytesPerSec) + "  ↑ " + formatSpeed(s.txBytesPerSec);
    }

    /** Widget line: shows watts while charging, temperature otherwise. */
    static String powerLine(Snapshot s) {
        if (s.isCharging && s.isCurrentKnown && s.batteryCurrentMA > 0) {
            return String.format(Locale.US, "⚡ %d%%  ·  %.1f W", s.batteryPercent, s.batteryWatts());
        }
        return batteryLine(s);
    }

    static String formatDuration(long millis) {
        long minutes = Math.max(0, millis / 60_000);
        return minutes >= 60 ? (minutes / 60) + "h " + (minutes % 60) + "m" : minutes + " min";
    }

    static String storageLine(Snapshot s) {
        return "💾 " + formatGB(s.freeStorageBytes) + " free";
    }

    static String RAMDetail(Snapshot s) {
        return formatGB(s.totalRAMBytes - s.availRAMBytes) + " / " + formatGB(s.totalRAMBytes);
    }
}
