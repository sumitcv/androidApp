package com.local.sysmonitor;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Keeps the last {@link #MAX_POINTS} once-a-minute CPU % samples (about 2 hours of screen-on time),
 * stored as "timestamp:percent" pairs in SharedPreferences.
 */
final class HistoryStore {

    static final int MAX_POINTS = 120;
    private static final String PREFS_NAME = "cpuHistory";
    private static final String KEY_POINTS = "points";

    private HistoryStore() {}

    static synchronized void add(Context context, long timeMillis, int CPUPercent) {
        if (CPUPercent < 0) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String existing = prefs.getString(KEY_POINTS, "");
        String[] parts = existing.isEmpty() ? new String[0] : existing.split(",");
        StringBuilder builder = new StringBuilder();
        int start = Math.max(0, parts.length - (MAX_POINTS - 1));
        for (int i = start; i < parts.length; i++) {
            builder.append(parts[i]).append(',');
        }
        builder.append(timeMillis).append(':').append(CPUPercent);
        prefs.edit().putString(KEY_POINTS, builder.toString()).apply();
    }

    /** Returns {times[], percents[]} oldest first. */
    static synchronized long[][] load(Context context) {
        String existing = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_POINTS, "");
        if (existing.isEmpty()) {
            return new long[][] {new long[0], new long[0]};
        }
        String[] parts = existing.split(",");
        long[] times = new long[parts.length];
        long[] values = new long[parts.length];
        int count = 0;
        for (String part : parts) {
            int colon = part.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            try {
                times[count] = Long.parseLong(part.substring(0, colon));
                values[count] = Long.parseLong(part.substring(colon + 1));
                count++;
            } catch (NumberFormatException ignored) {
                // skip a damaged entry
            }
        }
        return new long[][] {java.util.Arrays.copyOf(times, count), java.util.Arrays.copyOf(values, count)};
    }
}
