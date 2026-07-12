/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.provider.Settings;

/** Best-effort Settings.System access; never throws on product builds. */
public final class InboxSystemSettings {

    private InboxSystemSettings() {}

    /**
     * Best-effort Settings.System writes. Prefer {@link Settings.System#canWrite} when available;
     * still attempt put and swallow SecurityException for legacy paths.
     */
    public static void putString(Context context, String key, String value) {
        try {
            Settings.System.putString(context.getContentResolver(), key, value);
        } catch (SecurityException ignored) {
        }
    }

    public static void putLong(Context context, String key, long value) {
        try {
            Settings.System.putLong(context.getContentResolver(), key, value);
        } catch (SecurityException ignored) {
        }
    }

    public static void putInt(Context context, String key, int value) {
        try {
            Settings.System.putInt(context.getContentResolver(), key, value);
        } catch (SecurityException ignored) {
        }
    }

    public static String getString(Context context, String key, String def) {
        String value = Settings.System.getString(context.getContentResolver(), key);
        return value != null ? value : def;
    }

    public static long getLong(Context context, String key, long def) {
        return Settings.System.getLong(context.getContentResolver(), key, def);
    }
}
