/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.SummaryPipeline;
import com.bmobile.inboxai.SummaryWorkQueue;

public final class MessageNotificationListenerService extends NotificationListenerService {

    private static final String TAG = "InboxNLS";
    private static MessageNotificationListenerService sInstance;

    @Override
    public void onListenerConnected() {
        sInstance = this;
    }

    @Override
    public void onListenerDisconnected() {
        sInstance = null;
    }

    public static void cancelNotificationKey(Context context, String notificationKey) {
        if (TextUtils.isEmpty(notificationKey) || sInstance == null) {
            return;
        }
        try {
            sInstance.cancelNotification(notificationKey);
        } catch (SecurityException ignored) {
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !InboxSettings.isEnabled(this)) {
            return;
        }
        if (sbn.isGroup() && sbn.getNotification().isGroupSummary()) {
            return;
        }
        final String pkg = sbn.getPackageName();
        if (TextUtils.isEmpty(pkg) || InboxSettings.PACKAGE_NAME.equals(pkg)) {
            return;
        }
        final android.app.Notification n = sbn.getNotification();
        final String title = n.extras.getString(android.app.Notification.EXTRA_TITLE, "");
        final String text = firstNonEmpty(
                n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT),
                n.extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT),
                n.extras.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT));
        final boolean ingestIncoming = InboxSettings.ingestIncoming(this);

        final String sourceType;
        if (CallIngestFilter.isCallNotification(pkg, n, title, text)) {
            if (!InboxSettings.ingestCalls(this)
                    || !CallIngestFilter.shouldIngest(title, text, ingestIncoming)) {
                return;
            }
            sourceType = InboxSettings.SOURCE_CALL;
        } else {
            sourceType = InboxSettings.SOURCE_NOTIFICATION;
        }

        if (!InboxPackageAllowlist.isAllowed(this, pkg, sourceType)) {
            return;
        }

        if (NotificationNoiseFilter.isProgressOrDownloadNoise(n, title, text)) {
            if (InboxSettings.diagnostics(this)) {
                Log.d(TAG, "Skip download/progress noise from " + pkg + " title=" + title);
            }
            return;
        }

        if (InboxSettings.diagnostics(this)) {
            Log.d(TAG, "Ingest " + sourceType + " from " + pkg + " title=" + title);
        }

        SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                sourceType,
                pkg,
                title,
                title,
                text,
                pkg + ":" + sbn.getKey(),
                sbn.getKey(),
                sbn.getPostTime()));
    }

    private static String firstNonEmpty(CharSequence... values) {
        for (CharSequence value : values) {
            if (!TextUtils.isEmpty(value)) {
                return value.toString();
            }
        }
        return "";
    }
}
