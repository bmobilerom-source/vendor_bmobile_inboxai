/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.provider.Settings;

import java.util.Calendar;

/** Suppress overlay popups during configured sleep hours. */
public final class InboxQuietHours {

    public static final String KEY_ENABLED = "bmobile_inboxai_quiet_hours_enabled";
    public static final String KEY_START_HOUR = "bmobile_inboxai_quiet_start_hour";
    public static final String KEY_END_HOUR = "bmobile_inboxai_quiet_end_hour";

    public static final int DEFAULT_START_HOUR = 22;
    public static final int DEFAULT_END_HOUR = 7;

    private InboxQuietHours() {}

    public static boolean enabled(Context context) {
        // Default off — overnight silence hid popups with no fallback for many users.
        return Settings.System.getInt(context.getContentResolver(), KEY_ENABLED, 0) == 1;
    }

    public static int startHour(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_START_HOUR,
                DEFAULT_START_HOUR);
    }

    public static int endHour(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_END_HOUR,
                DEFAULT_END_HOUR);
    }

    /** True when overlay/toast summaries should be deferred (messages still logged). */
    public static boolean isActive(Context context) {
        if (!enabled(context)) {
            return false;
        }
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int start = startHour(context);
        int end = endHour(context);
        if (start == end) {
            return false;
        }
        if (start < end) {
            return hour >= start && hour < end;
        }
        return hour >= start || hour < end;
    }
}
