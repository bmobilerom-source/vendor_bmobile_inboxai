/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.Context;
import android.content.SharedPreferences;

/** Live download state exposed to Settings via TutorStatusProvider. */
public final class ModelDownloadProgress {

    public static final int STATE_IDLE = 0;
    public static final int STATE_DOWNLOADING = 1;
    public static final int STATE_COMPLETE = 2;
    public static final int STATE_FAILED = 3;

    private static final String PREFS = "bmobile_inboxai_download_progress";
    private static final String KEY_STATE = "state";
    private static final String KEY_PROGRESS = "progress";
    private static final String KEY_MODE = "mode";
    private static final String KEY_ERROR = "error";
    private static final String KEY_LABEL = "label";
    private static final String KEY_STARTED_AT = "started_at";
    private static final String KEY_LAST_PROGRESS_AT = "last_progress_at";
    private static final String KEY_ENTRY_ID = "entry_id";

    /** No progress for this long → treat as interrupted (allows retry). */
    private static final long STALE_MS = 120_000L;

    private ModelDownloadProgress() {}

    public static void start(Context context, int mode, String label, String entryId) {
        long now = System.currentTimeMillis();
        prefs(context).edit()
                .putInt(KEY_STATE, STATE_DOWNLOADING)
                .putInt(KEY_PROGRESS, 0)
                .putInt(KEY_MODE, mode)
                .putString(KEY_LABEL, label != null ? label : "")
                .putString(KEY_ENTRY_ID, entryId != null ? entryId : "")
                .putString(KEY_ERROR, "")
                .putLong(KEY_STARTED_AT, now)
                .putLong(KEY_LAST_PROGRESS_AT, now)
                .apply();
    }

    public static void update(Context context, int progress) {
        int clamped = Math.max(0, Math.min(100, progress));
        SharedPreferences.Editor editor = prefs(context).edit()
                .putInt(KEY_PROGRESS, clamped)
                .putLong(KEY_LAST_PROGRESS_AT, System.currentTimeMillis());
        // Keep state in sync when a live download thread updates progress after erase/reset.
        if (clamped < 100 && getState(context) != STATE_FAILED) {
            editor.putInt(KEY_STATE, STATE_DOWNLOADING);
        }
        editor.apply();
    }

    public static void complete(Context context) {
        prefs(context).edit()
                .putInt(KEY_STATE, STATE_IDLE)
                .putInt(KEY_PROGRESS, 100)
                .putString(KEY_ERROR, "")
                .apply();
    }

    public static void fail(Context context, String error) {
        prefs(context).edit()
                .putInt(KEY_STATE, STATE_FAILED)
                .putString(KEY_ERROR, error != null ? error : "Unknown error")
                .apply();
    }

    public static void reset(Context context) {
        prefs(context).edit()
                .putInt(KEY_STATE, STATE_IDLE)
                .putInt(KEY_PROGRESS, 0)
                .putInt(KEY_MODE, -1)
                .putString(KEY_ERROR, "")
                .putString(KEY_LABEL, "")
                .putString(KEY_ENTRY_ID, "")
                .putLong(KEY_STARTED_AT, 0L)
                .putLong(KEY_LAST_PROGRESS_AT, 0L)
                .apply();
    }

    /**
     * Returns true only if a download is actively running (not stuck after a crash or
     * network drop).
     */
    public static boolean isActiveDownload(Context context) {
        if (getState(context) != STATE_DOWNLOADING) {
            return false;
        }
        long last = getLastProgressAt(context);
        if (last <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - last < STALE_MS;
    }

    public static int getState(Context context) {
        return prefs(context).getInt(KEY_STATE, STATE_IDLE);
    }

    public static int getProgress(Context context) {
        return prefs(context).getInt(KEY_PROGRESS, 0);
    }

    public static int getMode(Context context) {
        return prefs(context).getInt(KEY_MODE, -1);
    }

    public static String getError(Context context) {
        return prefs(context).getString(KEY_ERROR, "");
    }

    public static String getLabel(Context context) {
        return prefs(context).getString(KEY_LABEL, "");
    }

    public static String getEntryId(Context context) {
        return prefs(context).getString(KEY_ENTRY_ID, "");
    }

    public static long getLastProgressAt(Context context) {
        return prefs(context).getLong(KEY_LAST_PROGRESS_AT, 0L);
    }

    /** Clear stuck "downloading" state left when the service was killed. */
    public static void reconcileStale(Context context) {
        if (getState(context) != STATE_DOWNLOADING) {
            return;
        }
        if (isActiveDownload(context)) {
            return;
        }
        fail(context, "Download interrupted. Tap Download again — it will resume.");
    }

    public static boolean isDownloading(Context context) {
        return isActiveDownload(context);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
