/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.SummaryPipeline;
import com.bmobile.inboxai.SummaryWorkQueue;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.security.InboxAccessGuard;
import com.bmobile.inboxai.tuning.InboxDiagnostics;

public final class DebugIngestReceiver extends BroadcastReceiver {

    private static final String TAG = "InboxDebugIngest";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        if (!InboxDiagnostics.debugSurfacesEnabled(context)
                || !InboxAccessGuard.allowDebugAccess(context)) {
            Log.w(TAG, "Blocked debug ingest (not debuggable or untrusted caller)");
            return;
        }
        String action = intent.getAction();
        if (!InboxSettings.ACTION_DEBUG_INGEST.equals(action)) {
            return;
        }
        String source = intent.getStringExtra("source");
        if (TextUtils.isEmpty(source)) {
            source = InboxSettings.SOURCE_NOTIFICATION;
        }
        String direction = intent.getStringExtra("direction");
        if (TextUtils.isEmpty(direction)) {
            direction = MessageRecord.DIRECTION_IN;
        } else {
            direction = direction.trim().toUpperCase(java.util.Locale.US);
            if (!MessageRecord.DIRECTION_OUT.equals(direction)) {
                direction = MessageRecord.DIRECTION_IN;
            }
        }
        String pkg = intent.getStringExtra("package");
        if (TextUtils.isEmpty(pkg)) {
            pkg = MessageRecord.DIRECTION_OUT.equals(direction) ? "sms" : "com.debug.inboxai";
        }
        SummaryWorkQueue.init(context);
        SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                source,
                pkg,
                intent.getStringExtra("sender"),
                intent.getStringExtra("title"),
                intent.getStringExtra("body"),
                "debug:" + direction.toLowerCase(java.util.Locale.US) + ":"
                        + System.currentTimeMillis(),
                null,
                System.currentTimeMillis(),
                direction));
        if (MessageRecord.DIRECTION_OUT.equals(direction)
                && context.checkSelfPermission(android.Manifest.permission.READ_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.i(TAG, "OUT ingest via debug (READ_SMS not granted — SentSmsObserver inactive)");
        }
    }
}
