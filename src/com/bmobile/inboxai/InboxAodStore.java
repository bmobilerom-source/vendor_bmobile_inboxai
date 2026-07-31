/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

/** AOD line storage — product app cannot rely on WRITE_SETTINGS. */
public final class InboxAodStore {

    private static final String PREFS = "inbox_aod";
    private static final String KEY_LINE = "line";
    private static final String KEY_UPDATED = "updated";

    private InboxAodStore() {}

    public static void setLine(Context context, String line) {
        SharedPreferences prefs = prefs(context);
        prefs.edit()
                .putString(KEY_LINE, line == null ? "" : line)
                .putLong(KEY_UPDATED, System.currentTimeMillis())
                .apply();
        // Prefer Settings.System when WRITE_SETTINGS is granted (AOD consumers).
        if (android.provider.Settings.System.canWrite(context)) {
            InboxSystemSettings.putString(context, InboxSettings.KEY_AOD_LINE, line);
            InboxSystemSettings.putLong(context, InboxSettings.KEY_AOD_UPDATED,
                    System.currentTimeMillis());
        }
    }

    public static String getLine(Context context) {
        String line = prefs(context).getString(KEY_LINE, "");
        if (!TextUtils.isEmpty(line)) {
            return line;
        }
        return InboxSystemSettings.getString(context, InboxSettings.KEY_AOD_LINE, "");
    }

    public static long getUpdated(Context context) {
        long updated = prefs(context).getLong(KEY_UPDATED, 0L);
        if (updated > 0L) {
            return updated;
        }
        return InboxSystemSettings.getLong(context, InboxSettings.KEY_AOD_UPDATED, 0L);
    }

    public static void clear(Context context) {
        setLine(context, "");
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
