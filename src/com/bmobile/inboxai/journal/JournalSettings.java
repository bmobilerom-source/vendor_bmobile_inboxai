/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.content.Context;
import android.provider.Settings;

import com.bmobile.inboxai.InboxSystemSettings;

/** Parent Safety Journal prefs (Settings.System). */
public final class JournalSettings {

    public static final String KEY_ENABLED = "bmobile_inboxai_journal_enabled";
    public static final String KEY_WEEKLY = "bmobile_inboxai_journal_weekly";
    public static final String KEY_MONTHLY = "bmobile_inboxai_journal_monthly";
    public static final String KEY_WEEKDAY = "bmobile_inboxai_journal_weekday";
    public static final String KEY_HOUR = "bmobile_inboxai_journal_hour";
    public static final String KEY_LAST_WEEKLY = "bmobile_inboxai_journal_last_weekly";
    public static final String KEY_LAST_MONTHLY = "bmobile_inboxai_journal_last_monthly";
    public static final String KEY_INCLUDE_SNIPPETS = "bmobile_inboxai_journal_snippets";
    public static final String KEY_MIN_RETENTION = "bmobile_inboxai_journal_min_retention";
    public static final String KEY_INGEST_OUTGOING = "bmobile_inboxai_journal_outgoing";

    public static final String ACTION_JOURNAL_ALARM = "com.bmobile.inboxai.action.JOURNAL_ALARM";
    public static final String ACTION_JOURNAL_CHANGED =
            "com.bmobile.inboxai.action.JOURNAL_CHANGED";
    public static final String EXTRA_KIND = "kind";

    public static final int DEFAULT_WEEKDAY = 1; // Monday
    public static final int DEFAULT_HOUR = 9;
    public static final int DEFAULT_MIN_RETENTION = 31;

    private JournalSettings() {}

    public static boolean isEnabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_ENABLED, 1) == 1;
    }

    public static void setEnabled(Context context, boolean enabled) {
        InboxSystemSettings.putInt(context, KEY_ENABLED, enabled ? 1 : 0);
    }

    public static boolean weeklyEnabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_WEEKLY, 1) == 1;
    }

    public static boolean monthlyEnabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_MONTHLY, 1) == 1;
    }

    public static int weekday(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_WEEKDAY, DEFAULT_WEEKDAY);
    }

    public static int hour(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_HOUR, DEFAULT_HOUR);
    }

    public static boolean includeSnippets(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_INCLUDE_SNIPPETS, 0) == 1;
    }

    /** Watch SMS Sent box and outbound cues from scoped messaging apps. */
    public static boolean ingestOutgoing(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_INGEST_OUTGOING, 1) == 1;
    }

    public static int minRetentionDays(Context context) {
        int days = Settings.System.getInt(context.getContentResolver(), KEY_MIN_RETENTION,
                DEFAULT_MIN_RETENTION);
        return days >= 7 ? days : DEFAULT_MIN_RETENTION;
    }

    public static long lastWeekly(Context context) {
        return Settings.System.getLong(context.getContentResolver(), KEY_LAST_WEEKLY, 0L);
    }

    public static long lastMonthly(Context context) {
        return Settings.System.getLong(context.getContentResolver(), KEY_LAST_MONTHLY, 0L);
    }

    public static void setLastWeekly(Context context, long when) {
        InboxSystemSettings.putLong(context, KEY_LAST_WEEKLY, when);
    }

    public static void setLastMonthly(Context context, long when) {
        InboxSystemSettings.putLong(context, KEY_LAST_MONTHLY, when);
    }
}
