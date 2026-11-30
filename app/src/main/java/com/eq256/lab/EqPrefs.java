package com.eq256.lab;

import android.content.Context;
import android.content.SharedPreferences;

final class EqPrefs {
    static final int BAND_COUNT = 256;
    private static final String FILE = "eq256_state";
    private static final String KEY_PREAMP = "preamp_db";
    private static final String KEY_LAST_STATUS = "last_status";
    private static final String KEY_MEDIA_SUMMARY = "media_summary";

    private EqPrefs() { }

    static float[] readGains(Context context) {
        SharedPreferences p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        float[] values = new float[BAND_COUNT];
        for (int i = 0; i < BAND_COUNT; i++) {
            values[i] = clamp(p.getFloat("band_" + i, 0f), -12f, 12f);
        }
        return values;
    }

    static void writeGain(Context context, int index, float gain) {
        if (index < 0 || index >= BAND_COUNT) return;
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putFloat("band_" + index, clamp(gain, -12f, 12f)).apply();
    }

    static void reset(Context context) {
        SharedPreferences.Editor editor = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit();
        for (int i = 0; i < BAND_COUNT; i++) editor.putFloat("band_" + i, 0f);
        editor.apply();
    }

    static float readPreamp(Context context) {
        return clamp(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getFloat(KEY_PREAMP, 0f), -24f, 6f);
    }

    static void writePreamp(Context context, float value) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putFloat(KEY_PREAMP, clamp(value, -24f, 6f)).apply();
    }

    static void writeStatus(Context context, String value) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_STATUS, value).apply();
    }

    static String readStatus(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .getString(KEY_LAST_STATUS, "No audio-session event received yet.");
    }

    static void writeMediaSummary(Context context, String value) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putString(KEY_MEDIA_SUMMARY, value).apply();
    }

    static String readMediaSummary(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .getString(KEY_MEDIA_SUMMARY, "Notification Listener access has not been enabled.");
    }

    static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
