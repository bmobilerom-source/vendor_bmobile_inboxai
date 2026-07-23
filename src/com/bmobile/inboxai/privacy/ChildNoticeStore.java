/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.privacy;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Child-facing monitoring notice — shown once per install (until app data clear).
 * Uses commit() so activity recreation cannot re-show before apply() flushes.
 */
public final class ChildNoticeStore {

    private static final String PREFS = "inbox_privacy_notice";
    private static final String KEY_SHOWN = "child_notice_shown_v1";

    private ChildNoticeStore() {}

    public static boolean wasShown(Context context) {
        return prefs(context).getBoolean(KEY_SHOWN, false);
    }

    /** Persist immediately — call when the one-time dialog is presented. */
    public static void markShown(Context context) {
        prefs(context).edit().putBoolean(KEY_SHOWN, true).commit();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
