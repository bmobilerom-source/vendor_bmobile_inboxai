/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.provider.Settings;

/** Settings.System keys shared with Settings app. */
public final class InboxSettings {

    public static final String PACKAGE_NAME = "com.bmobile.inboxai";

    public static final String ACTION_DEBUG_INGEST = "com.bmobile.inboxai.action.DEBUG_INGEST";
    public static final String ACTION_ERASE_ALL = "com.bmobile.inboxai.action.ERASE_ALL";
    public static final String ACTION_FEED_CHANGED = "com.bmobile.inboxai.action.FEED_CHANGED";
    public static final String ACTION_MODEL_DOWNLOAD_COMPLETE =
            "com.bmobile.inboxai.action.MODEL_DOWNLOAD_COMPLETE";
    public static final String ACTION_SETTINGS_CHANGED =
            "com.bmobile.inboxai.action.SETTINGS_CHANGED";
    public static final String ACTION_SHOW_OVERLAY = "com.bmobile.inboxai.action.SHOW_OVERLAY";

    public static final String KEY_ENABLED = "bmobile_inboxai_enabled";
    public static final String KEY_OUT_NOTIF = "bmobile_inboxai_out_notif";
    public static final String KEY_OUT_FEED = "bmobile_inboxai_out_feed";
    public static final String KEY_OUT_AOD = "bmobile_inboxai_out_aod";
    public static final String KEY_OUT_OVERLAY = "bmobile_inboxai_out_overlay";
    public static final String KEY_INGEST_CALLS = "bmobile_inboxai_ingest_calls";
    public static final String KEY_INGEST_INCOMING = "bmobile_inboxai_ingest_incoming";
    public static final String KEY_DIAGNOSTICS = "bmobile_inboxai_diagnostics";
    public static final String KEY_RETENTION_DAYS = "bmobile_inboxai_retention_days";
    public static final String KEY_FEED_SAVED_ONLY = "bmobile_inboxai_feed_saved_only";
    public static final String KEY_ERASE_DELETE_MODELS = "bmobile_inboxai_erase_delete_models";

    public static final String SOURCE_SMS = "sms";
    public static final String SOURCE_NOTIFICATION = "notification";
    public static final String SOURCE_CALL = "call";

    public static final int DEFAULT_RETENTION_DAYS = 30;

    private InboxSettings() {}

    public static boolean isEnabled(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_ENABLED, 0) == 1;
    }

    public static boolean isOutputNotif(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_OUT_NOTIF, 1) == 1;
    }

    public static boolean isOutputFeed(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_OUT_FEED, 1) == 1;
    }

    public static boolean isOutputOverlay(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_OUT_OVERLAY, 0) == 1;
    }

    public static boolean isOutputAod(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_OUT_AOD, 0) == 1;
    }

    public static boolean ingestCalls(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_INGEST_CALLS, 1) == 1;
    }

    public static boolean diagnostics(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_DIAGNOSTICS, 0) == 1;
    }

    public static int getRetentionDays(android.content.Context context) {
        int days = Settings.System.getInt(context.getContentResolver(),
                KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS);
        return days >= 1 ? days : DEFAULT_RETENTION_DAYS;
    }

    public static boolean ingestIncoming(android.content.Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_INGEST_INCOMING, 0) == 1;
    }
}
