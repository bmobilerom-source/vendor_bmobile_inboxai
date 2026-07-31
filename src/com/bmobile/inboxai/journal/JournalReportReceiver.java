/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.database.ReviewReport;

import java.util.concurrent.TimeUnit;

public final class JournalReportReceiver extends BroadcastReceiver {

    private static final String TAG = "InboxJournal";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !JournalSettings.ACTION_JOURNAL_ALARM.equals(intent.getAction())) {
            return;
        }
        if (!JournalSettings.isEnabled(context)) {
            return;
        }
        String rawKind = intent.getStringExtra(JournalSettings.EXTRA_KIND);
        final String kind = TextUtils.isEmpty(rawKind) ? ReviewReport.KIND_WEEK : rawKind;
        long now = System.currentTimeMillis();
        if (ReviewReport.KIND_MONTH.equals(kind)) {
            if (!JournalSettings.monthlyEnabled(context)) {
                return;
            }
            if (now - JournalSettings.lastMonthly(context) < TimeUnit.DAYS.toMillis(25)) {
                Log.d(TAG, "Skip monthly — too soon");
                return;
            }
        } else {
            if (!JournalSettings.weeklyEnabled(context)) {
                return;
            }
            if (now - JournalSettings.lastWeekly(context) < TimeUnit.DAYS.toMillis(5)) {
                Log.d(TAG, "Skip weekly — too soon");
                return;
            }
        }
        final PendingResult pending = goAsync();
        JournalReportBuilder.generate(context, kind, reportId -> {
            Log.i(TAG, "Journal report ready id=" + reportId + " kind=" + kind);
            pending.finish();
        });
    }
}
