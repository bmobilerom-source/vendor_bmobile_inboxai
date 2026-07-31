/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

/**
 * Best-effort {@link Settings.System} access.
 * Non-privileged apps cannot write custom System keys (IllegalArgumentException:
 * "You cannot keep your settings in the secure settings") — always fall back to
 * app SharedPreferences so Journal / allowlist toggles never FC.
 */
public final class InboxSystemSettings {

    private static final String TAG = "InboxSystemSettings";
    private static final String PREFS = "inbox_system_settings_mirror";

    private InboxSystemSettings() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void putString(Context context, String key, String value) {
        prefs(context).edit().putString(key, value == null ? "" : value).apply();
        try {
            Settings.System.putString(context.getContentResolver(), key, value);
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "Settings.System putString blocked for " + key + ": " + e.getMessage());
        } catch (RuntimeException e) {
            Log.w(TAG, "Settings.System putString failed for " + key, e);
        }
    }

    public static void putLong(Context context, String key, long value) {
        prefs(context).edit().putLong(key, value).apply();
        try {
            Settings.System.putLong(context.getContentResolver(), key, value);
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "Settings.System putLong blocked for " + key + ": " + e.getMessage());
        } catch (RuntimeException e) {
            Log.w(TAG, "Settings.System putLong failed for " + key, e);
        }
    }

    public static void putInt(Context context, String key, int value) {
        prefs(context).edit().putInt(key, value).apply();
        try {
            Settings.System.putInt(context.getContentResolver(), key, value);
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "Settings.System putInt blocked for " + key + ": " + e.getMessage());
        } catch (RuntimeException e) {
            Log.w(TAG, "Settings.System putInt failed for " + key, e);
        }
    }

    public static String getString(Context context, String key, String def) {
        SharedPreferences p = prefs(context);
        if (p.contains(key)) {
            return p.getString(key, def);
        }
        String value = Settings.System.getString(context.getContentResolver(), key);
        return value != null ? value : def;
    }

    public static long getLong(Context context, String key, long def) {
        SharedPreferences p = prefs(context);
        if (p.contains(key)) {
            return p.getLong(key, def);
        }
        return Settings.System.getLong(context.getContentResolver(), key, def);
    }

    public static int getInt(Context context, String key, int def) {
        SharedPreferences p = prefs(context);
        if (p.contains(key)) {
            return p.getInt(key, def);
        }
        return Settings.System.getInt(context.getContentResolver(), key, def);
    }
}
