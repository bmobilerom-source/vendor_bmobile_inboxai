/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.bmobile.inboxai.InboxCatchupReceiver;
import com.bmobile.inboxai.InboxDigestScheduler;
import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;

public final class ModelDownloadReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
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
            com.bmobile.inboxai.journal.JournalReportScheduler.reschedule(context);
            return;
        }
        if (InboxSettings.ACTION_ERASE_ALL.equals(action)) {
            ModelDownloadService.stopDownload(context);
            if (intent.getBooleanExtra("delete_models", false)) {
                ModelStorage.deleteAllModels(context);
            }
            ModelDownloadProgress.reset(context);
            new com.bmobile.inboxai.database.MessageStore(context).eraseAll();
            new com.bmobile.inboxai.database.JournalStore(context).eraseAll();
            com.bmobile.inboxai.inference.InboxLlamaRuntime.getInstance().unload();
            context.sendBroadcast(new android.content.Intent(
                    com.bmobile.inboxai.InboxSettings.ACTION_FEED_CHANGED)
                    .setPackage(com.bmobile.inboxai.InboxSettings.PACKAGE_NAME));
            context.sendBroadcast(new android.content.Intent(
                    com.bmobile.inboxai.journal.JournalSettings.ACTION_JOURNAL_CHANGED)
                    .setPackage(com.bmobile.inboxai.InboxSettings.PACKAGE_NAME));
        }
    }
}
