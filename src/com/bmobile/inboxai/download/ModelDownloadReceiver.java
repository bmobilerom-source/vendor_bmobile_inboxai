/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.bmobile.inboxai.InboxCatchupReceiver;
import com.bmobile.inboxai.InboxDigestScheduler;
import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxNotifications;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.journal.JournalReportScheduler;
import com.bmobile.inboxai.privacy.PrivacyEraseHelper;
import com.bmobile.inboxai.security.InboxAccessGuard;

public final class ModelDownloadReceiver extends BroadcastReceiver {

    private static final String TAG = "InboxModelRx";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        if (!InboxAccessGuard.allowControl(context)) {
            Log.w(TAG, "Blocked control action from untrusted caller");
            return;
        }
        String action = intent.getAction();
        if (InboxModelSettings.ACTION_DOWNLOAD_MODEL.equals(action)) {
            int mode = intent.getIntExtra(ModelDownloadService.EXTRA_MODEL_MODE,
                    InboxModelSettings.getModelMode(context));
            ModelDownloadService.startDownload(context, mode);
            return;
        }
        if (InboxSettings.ACTION_SETTINGS_CHANGED.equals(action)) {
            InboxLlamaRuntime.getInstance().unload();
            InboxDigestScheduler.reschedule(context);
            InboxCatchupReceiver.InboxCatchupScheduler.reschedule(context);
            JournalReportScheduler.reschedule(context);
            com.bmobile.inboxai.ingest.SentSmsObserver.start(context);
            if (intent.getBooleanExtra("clear_snippets", false)) {
                new com.bmobile.inboxai.database.JournalStore(context).clearAllSnippets();
            }
            if (!InboxNotifications.shouldPostToShade(context)
                    || intent.getBooleanExtra("clear_notifications", false)) {
                InboxNotifications.cancelAll(context);
            }
            com.bmobile.inboxai.journal.JournalSettings.mirrorFromSystem(context);
            return;
        }
        if (InboxSettings.ACTION_ERASE_ALL.equals(action)) {
            boolean deleteModels = intent.getBooleanExtra("delete_models", false);
            PrivacyEraseHelper.eraseAll(context, deleteModels);
        }
    }
}
