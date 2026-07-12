/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.journal.JournalReportScheduler;
import com.bmobile.inboxai.journal.JournalSettings;

public final class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)) {
            SummaryWorkQueue.init(context);
            int retention = InboxSettings.getRetentionDays(context);
            if (JournalSettings.isEnabled(context)) {
                retention = Math.max(retention, JournalSettings.minRetentionDays(context));
                new JournalStore(context).ensureDefaultWords();
                new JournalStore(context).purgeOld(retention);
            }
            new MessageStore(context).purgeOldUnsaved(retention);
            InboxDigestScheduler.reschedule(context);
            InboxCatchupReceiver.InboxCatchupScheduler.reschedule(context);
            JournalReportScheduler.reschedule(context);
            com.bmobile.inboxai.ingest.SentSmsObserver.start(context);
        }
    }
}
