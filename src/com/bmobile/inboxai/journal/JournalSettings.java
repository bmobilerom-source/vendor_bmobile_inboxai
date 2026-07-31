/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import com.bmobile.inboxai.InboxSystemSettings;
import com.bmobile.inboxai.database.JournalStore;

/** Parent Safety Journal prefs — local prefs are authoritative; Settings.System is best-effort. */
public final class JournalSettings {

    public static final String KEY_ENABLED = "bmobile_inboxai_journal_enabled";
    public static final String KEY_WEEKLY = "bmobile_inboxai_journal_weekly";
    public static final String KEY_MONTHLY = "bmobile_inboxai_journal_monthly";
    public static final String KEY_WEEKDAY = "bmobile_inboxai_journal_weekday";
    public static final String KEY_HOUR = "bmobile_inboxai_journal_hour";
    public static final String KEY_LAST_WEEKLY = "bmobile_inboxai_journal_last_weekly";
    public static final String KEY_LAST_MONTHLY = "bmobile_inboxai_journal_last_monthly";
    public static final String KEY_INCLUDE_SNIPPETS = "bmobile_inboxai_journal_snippets";
    public static final String KEY_PARENT_LOCK = "bmobile_inboxai_journal_parent_lock";
    public static final String KEY_MIN_RETENTION = "bmobile_inboxai_journal_min_retention";
    public static final String KEY_INGEST_OUTGOING = "bmobile_inboxai_journal_outgoing";

    public static final String ACTION_JOURNAL_ALARM = "com.bmobile.inboxai.action.JOURNAL_ALARM";
    public static final String ACTION_JOURNAL_CHANGED =
            "com.bmobile.inboxai.action.JOURNAL_CHANGED";
    public static final String EXTRA_KIND = "kind";

    public static final int DEFAULT_WEEKDAY = 1; // Monday
    public static final int DEFAULT_HOUR = 9;
    public static final int DEFAULT_MIN_RETENTION = 31;
    /** Soft default: parent must opt in (privacy / GDPR). */
    public static final int DEFAULT_ENABLED = 0;
    public static final int DEFAULT_INGEST_OUTGOING = 0;
    /** Soft default: require device credential when journal opens. */
    public static final int DEFAULT_PARENT_LOCK = 1;

    private static final String PREFS = "inbox_journal_settings";

    private JournalSettings() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Read int: local prefs win when set (product apps often lack WRITE_SETTINGS). */
    private static int getInt(Context context, String key, int def) {
        SharedPreferences p = prefs(context);
        if (p.contains(key)) {
            return p.getInt(key, def);
        }
        return Settings.System.getInt(context.getContentResolver(), key, def);
    }

    private static long getLong(Context context, String key, long def) {
        SharedPreferences p = prefs(context);
        if (p.contains(key)) {
            return p.getLong(key, def);
        }
        return Settings.System.getLong(context.getContentResolver(), key, def);
    }

    private static void putInt(Context context, String key, int value) {
        prefs(context).edit().putInt(key, value).commit();
        InboxSystemSettings.putInt(context, key, value);
    }

    private static void putLong(Context context, String key, long value) {
        prefs(context).edit().putLong(key, value).commit();
        InboxSystemSettings.putLong(context, key, value);
    }

    public static boolean isEnabled(Context context) {
        return getInt(context, KEY_ENABLED, DEFAULT_ENABLED) == 1;
    }

    public static void setEnabled(Context context, boolean enabled) {
        putInt(context, KEY_ENABLED, enabled ? 1 : 0);
    }

    public static boolean weeklyEnabled(Context context) {
        return getInt(context, KEY_WEEKLY, 1) == 1;
    }

    public static void setWeeklyEnabled(Context context, boolean enabled) {
        putInt(context, KEY_WEEKLY, enabled ? 1 : 0);
    }

    public static boolean monthlyEnabled(Context context) {
        return getInt(context, KEY_MONTHLY, 1) == 1;
    }

    public static void setMonthlyEnabled(Context context, boolean enabled) {
        putInt(context, KEY_MONTHLY, enabled ? 1 : 0);
    }

    public static int weekday(Context context) {
        return getInt(context, KEY_WEEKDAY, DEFAULT_WEEKDAY);
    }

    public static int hour(Context context) {
        return getInt(context, KEY_HOUR, DEFAULT_HOUR);
    }

    public static boolean includeSnippets(Context context) {
        return getInt(context, KEY_INCLUDE_SNIPPETS, 0) == 1;
    }

    public static void setIncludeSnippets(Context context, boolean include) {
        putInt(context, KEY_INCLUDE_SNIPPETS, include ? 1 : 0);
        if (!include) {
            new JournalStore(context).clearAllSnippets();
        }
    }

    public static boolean parentLockEnabled(Context context) {
        return getInt(context, KEY_PARENT_LOCK, DEFAULT_PARENT_LOCK) == 1;
    }

    public static void setParentLockEnabled(Context context, boolean enabled) {
        putInt(context, KEY_PARENT_LOCK, enabled ? 1 : 0);
    }

    /** Watch SMS Sent box and outbound cues from scoped messaging apps (opt-in). */
    public static boolean ingestOutgoing(Context context) {
        return getInt(context, KEY_INGEST_OUTGOING, DEFAULT_INGEST_OUTGOING) == 1;
    }

    public static void setIngestOutgoing(Context context, boolean enabled) {
        putInt(context, KEY_INGEST_OUTGOING, enabled ? 1 : 0);
    }

    public static int minRetentionDays(Context context) {
        int days = getInt(context, KEY_MIN_RETENTION, DEFAULT_MIN_RETENTION);
        return days >= 7 ? days : DEFAULT_MIN_RETENTION;
    }

    public static long lastWeekly(Context context) {
        return getLong(context, KEY_LAST_WEEKLY, 0L);
    }

    public static long lastMonthly(Context context) {
        return getLong(context, KEY_LAST_MONTHLY, 0L);
    }

    public static void setLastWeekly(Context context, long when) {
        putLong(context, KEY_LAST_WEEKLY, when);
    }

    public static void setLastMonthly(Context context, long when) {
        putLong(context, KEY_LAST_MONTHLY, when);
    }

    /** Sync Settings.System → prefs when an external writer (Settings / adb) changed System. */
    public static void mirrorFromSystem(Context context) {
        SharedPreferences.Editor ed = prefs(context).edit();
        ed.putInt(KEY_ENABLED, Settings.System.getInt(context.getContentResolver(),
                KEY_ENABLED, DEFAULT_ENABLED));
        ed.putInt(KEY_INGEST_OUTGOING, Settings.System.getInt(context.getContentResolver(),
                KEY_INGEST_OUTGOING, DEFAULT_INGEST_OUTGOING));
        ed.putInt(KEY_WEEKLY, Settings.System.getInt(context.getContentResolver(),
                KEY_WEEKLY, 1));
        ed.putInt(KEY_MONTHLY, Settings.System.getInt(context.getContentResolver(),
                KEY_MONTHLY, 1));
        ed.putInt(KEY_INCLUDE_SNIPPETS, Settings.System.getInt(context.getContentResolver(),
                KEY_INCLUDE_SNIPPETS, 0));
        ed.putInt(KEY_PARENT_LOCK, Settings.System.getInt(context.getContentResolver(),
                KEY_PARENT_LOCK, DEFAULT_PARENT_LOCK));
        ed.apply();
    }
}
