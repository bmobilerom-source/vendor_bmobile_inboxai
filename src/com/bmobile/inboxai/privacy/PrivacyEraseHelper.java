/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.privacy;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import com.bmobile.inboxai.InboxAodStore;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.download.ModelDownloadProgress;
import com.bmobile.inboxai.download.ModelDownloadService;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.journal.JournalSettings;
import com.bmobile.inboxai.tuning.InboxDiagnostics;

/**
 * Complete on-device erase for Inbox AI personal data.
 * Does not delete parent-chosen Downloads/share export copies (out of process).
 */
public final class PrivacyEraseHelper {

    private static final String TAG = "InboxPrivacyErase";

    private PrivacyEraseHelper() {}

    public static void eraseAll(Context context, boolean deleteModels) {
        Context app = context.getApplicationContext();
        Log.i(TAG, "Erasing Inbox AI data deleteModels=" + deleteModels);
        ModelDownloadService.stopDownload(app);
        if (deleteModels) {
            ModelStorage.deleteAllModels(app);
        }
        ModelDownloadProgress.reset(app);
        new MessageStore(app).eraseAll();
        new JournalStore(app).eraseAll();
        InboxAodStore.clear(app);
        clearSmsObserverPrefs(app);
        app.getSharedPreferences("inbox_journal_settings", Context.MODE_PRIVATE).edit().clear()
                .apply();
        InboxDiagnostics.reset();
        InboxLlamaRuntime.getInstance().unload();
        try {
            android.provider.Settings.System.putLong(app.getContentResolver(),
                    InboxSettings.KEY_LAST_ERASE_MS, System.currentTimeMillis());
        } catch (Exception e) {
            Log.w(TAG, "Could not stamp last erase time", e);
        }
        // Child notice is one-time; do not re-prompt after erase.
        app.sendBroadcast(new Intent(InboxSettings.ACTION_FEED_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
        app.sendBroadcast(new Intent(JournalSettings.ACTION_JOURNAL_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
    }

    private static void clearSmsObserverPrefs(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("inbox_sent_sms",
                Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
    }
}
