package com.local.sysmonitor;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lists which apps use the most RAM.
 *
 * Android does not let normal apps see other apps' memory. This works only after the DUMP permission
 * has been granted once over ADB:  adb shell pm grant com.local.sysmonitor android.permission.DUMP
 * It then runs "dumpsys meminfo" and adds up every process of each app.
 */
final class AppMemoryReader {

    static final String GRANT_COMMAND = "adb shell pm grant com.local.sysmonitor android.permission.DUMP";
    private static final int MAX_LINES = 4000;
    // e.g. "    273,818K: com.instagram.android (pid 32119 / activities)"
    private static final Pattern PROCESS_LINE = Pattern.compile("^\\s*([\\d,]+)K: ([^\\s(]+) \\(pid \\d+");

    static final class AppUsage {
        final String packageName;
        final String label;
        final long kiloBytes;
        final boolean isSystem;

        AppUsage(String packageName, String label, long kiloBytes, boolean isSystem) {
            this.packageName = packageName;
            this.label = label;
            this.kiloBytes = kiloBytes;
            this.isSystem = isSystem;
        }
    }

    static final class Result {
        final List<AppUsage> apps;
        final String error; // null when OK

        Result(List<AppUsage> apps, String error) {
            this.apps = apps;
            this.error = error;
        }
    }

    // "  *APP* UID 10159 ProcessRecord{cf7e6cc 29539:com.google.android.youtube/u0a159}"
    private static final Pattern RECORD_LINE = Pattern.compile("ProcessRecord\\{\\S+ \\d+:([^/\\s}]+)/([^}\\s]+)\\}");
    // Android 16: "    lastRss=276MB lastCachedRss=276MB"
    // Android 14: "    lastPss=18MB lastSwapPss=16MB ... lastRss=52MB"
    private static final Pattern RSS_LINE = Pattern.compile("(?<![A-Za-z])lastRss=([\\d.]+)([KMG]?B)?");
    private static final int MAX_ACTIVITY_LINES = 60_000;

    private AppMemoryReader() {}

    /** Parses "dumpsys activity processes": one ProcessRecord header, then a "lastRss=" line per process. */
    /** Returns the first output lines (for diagnostics). */
    private static String readFromActivityDump(Map<String, Long> byPackage) {
        StringBuilder head = new StringBuilder();
        try {
            Process process = new ProcessBuilder("dumpsys", "activity", "processes").redirectErrorStream(true).start();
            String currentPackage = null;
            int lineCount = 0;
            java.util.Set<String> seenRecords = new java.util.HashSet<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null && lineCount++ < MAX_ACTIVITY_LINES) {
                    if (lineCount <= 2) {
                        head.append(line.trim()).append(" | ");
                    }
                    Matcher record = RECORD_LINE.matcher(line);
                    if (record.find()) {
                        String user = record.group(2);
                        boolean isMainUser = user.startsWith("u0") || user.matches("\\d+"); // skip work profile (u10...)
                        // Each process can be listed in several sections; count it once.
                        currentPackage = isMainUser && seenRecords.add(record.group(0)) ? stripProcessSuffix(record.group(1)) : null;
                        continue;
                    }
                    if (currentPackage == null) {
                        continue;
                    }
                    Matcher rss = RSS_LINE.matcher(line);
                    if (rss.find()) {
                        long kb = toKiloBytes(rss.group(1), rss.group(2));
                        if (kb > 0) {
                            Long previous = byPackage.get(currentPackage);
                            byPackage.put(currentPackage, (previous == null ? 0 : previous) + kb);
                        }
                        currentPackage = null;
                    }
                }
            }
            process.destroy();
        } catch (Exception e) {
            head.append(e.getMessage());
        }
        return head.toString();
    }

    private static String stripProcessSuffix(String processName) {
        int colon = processName.indexOf(':');
        return colon > 0 ? processName.substring(0, colon) : processName;
    }

    private static long toKiloBytes(String number, String unit) {
        double value;
        try {
            value = Double.parseDouble(number);
        } catch (NumberFormatException e) {
            return 0;
        }
        if (unit == null || unit.equals("B")) {
            return (long) (value / 1024);
        }
        switch (unit) {
            case "GB": return (long) (value * 1024 * 1024);
            case "MB": return (long) (value * 1024);
            default: return (long) value; // KB
        }
    }

    static boolean hasPermission(Context context) {
        return context.checkSelfPermission(android.Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED;
    }

    /** "Usage access" special permission (Settings → Apps → Special app access → Usage access). */
    static boolean hasUsageAccess(Context context) {
        android.app.AppOpsManager appOps = context.getSystemService(android.app.AppOpsManager.class);
        if (appOps == null) {
            return false;
        }
        int mode = appOps.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), context.getPackageName());
        return mode == android.app.AppOpsManager.MODE_ALLOWED;
    }

    /** Slow (about a second): call from a background thread. */
    static Result read(Context context, int limit) {
        if (!hasPermission(context)) {
            return new Result(Collections.emptyList(), "permission");
        }
        if (!hasUsageAccess(context)) {
            return new Result(Collections.emptyList(), "usage");
        }
        Map<String, Long> byPackage = new LinkedHashMap<>();
        StringBuilder head = new StringBuilder(); // first lines, shown if parsing finds nothing
        // Many phones block the "meminfo" service for apps, but "activity" still reports each process's RSS.
        head.append("activity: ").append(readFromActivityDump(byPackage)).append(" || meminfo: ");
        if (byPackage.isEmpty()) try {
            Process process = new ProcessBuilder("dumpsys", "meminfo").redirectErrorStream(true).start();
            boolean isInSection = false;
            int lineCount = 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null && lineCount++ < MAX_LINES) {
                    if (lineCount <= 3) {
                        head.append(line.trim()).append(" | ");
                    }
                    if (line.startsWith("Total PSS by process") || line.startsWith("Total RSS by process")) {
                        isInSection = true;
                        continue;
                    }
                    if (!isInSection) {
                        continue;
                    }
                    if (line.trim().isEmpty() || line.startsWith("Total ")) {
                        break; // end of the per-process section
                    }
                    Matcher matcher = PROCESS_LINE.matcher(line);
                    if (matcher.find()) {
                        long kb = Long.parseLong(matcher.group(1).replace(",", ""));
                        String packageName = matcher.group(2);
                        int colon = packageName.indexOf(':');
                        if (colon > 0) {
                            packageName = packageName.substring(0, colon); // "com.app:service" -> "com.app"
                        }
                        Long previous = byPackage.get(packageName);
                        byPackage.put(packageName, (previous == null ? 0 : previous) + kb);
                    }
                }
            }
            process.destroy();
        } catch (Exception e) {
            return new Result(Collections.emptyList(), "dumpsys: " + e.getMessage());
        }
        if (byPackage.isEmpty()) {
            return new Result(Collections.emptyList(), "empty: " + head);
        }

        PackageManager packageManager = context.getPackageManager();
        List<AppUsage> apps = new ArrayList<>();
        for (Map.Entry<String, Long> entry : byPackage.entrySet()) {
            String packageName = entry.getKey();
            String label = packageName;
            boolean isSystem = true; // native daemons (surfaceflinger, zygote...) count as system
            try {
                ApplicationInfo info = packageManager.getApplicationInfo(packageName, 0);
                label = String.valueOf(packageManager.getApplicationLabel(info));
                isSystem = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            } catch (PackageManager.NameNotFoundException ignored) {
                // not an app package
            }
            apps.add(new AppUsage(packageName, label, entry.getValue(), isSystem));
        }
        apps.sort((a, b) -> Long.compare(b.kiloBytes, a.kiloBytes));
        return new Result(apps.subList(0, Math.min(limit, apps.size())), null);
    }
}
