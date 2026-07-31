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
            MessageStore store = new MessageStore(context);
            store.purgeOldUnsaved(retention);
            // One-shot cleanup: SafeAlert / Study Helper must never sit in the feed.
            store.deleteByPackage("com.bmobile.safealert");
            store.deleteByPackage("com.bmobile.tutor");
            store.deleteByPackage("com.bmobile.photocheck");
            // Product default: no shade digests (feed stays). Migrate once so dogfood
            // devices that inherited digest=1 stop posting morning/evening noise.
            android.content.SharedPreferences bootPrefs = context.getApplicationContext()
                    .getSharedPreferences("inbox_boot_migrate", Context.MODE_PRIVATE);
            if (!bootPrefs.getBoolean("digest_off_v1", false)) {
                InboxSystemSettings.putInt(context, InboxSettings.KEY_DIGEST_ENABLED, 0);
                bootPrefs.edit().putBoolean("digest_off_v1", true).apply();
            }
            // Per-message LLM summaries disabled — diary/heuristic only.
            if (!bootPrefs.getBoolean("heuristic_summaries_v1", false)) {
                InboxSystemSettings.putInt(context, InboxModelSettings.KEY_MODEL_MODE,
                        InboxModelSettings.MODE_NONE);
                bootPrefs.edit().putBoolean("heuristic_summaries_v1", true).apply();
            }
            InboxNotifications.cancelAll(context);
            InboxDigestScheduler.reschedule(context);
            InboxCatchupReceiver.InboxCatchupScheduler.reschedule(context);
            JournalReportScheduler.reschedule(context);
            com.bmobile.inboxai.ingest.SentSmsObserver.start(context);
        }
    }
}
