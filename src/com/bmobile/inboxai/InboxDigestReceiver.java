/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageStore;

public final class InboxDigestReceiver extends BroadcastReceiver {

    private static final Handler sMain = new Handler(Looper.getMainLooper());

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !InboxSettings.isEnabled(context)
                || !InboxSettings.digestEnabled(context)) {
            return;
        }
        final Context app = context.getApplicationContext();
        final PendingResult result = goAsync();
        long since = InboxSettings.digestLastRun(app);
        if (since <= 0) {
            since = System.currentTimeMillis() - java.util.concurrent.TimeUnit.HOURS.toMillis(12);
        }
        final long sinceFinal = since;
        int[] buckets = new MessageStore(app).countDigestBuckets(sinceFinal);
        final String slot = intent.getStringExtra("slot");
        if (buckets[0] == 0 && buckets[1] == 0 && buckets[2] == 0) {
            if ("morning".equals(slot)) {
                InboxCatchupReceiver.runCatchup(app);
            }
            InboxSettings.setDigestLastRun(app, System.currentTimeMillis());
            InboxDigestScheduler.reschedule(app);
            result.finish();
            return;
        }
        InboxDigestBuilder.build(app, sinceFinal, text -> {
            sMain.post(() -> {
                if (!TextUtils.isEmpty(text)) {
                    postDigestNotification(app, text);
                }
                if ("morning".equals(slot)) {
                    InboxCatchupReceiver.runCatchup(app);
                }
                InboxSettings.setDigestLastRun(app, System.currentTimeMillis());
                InboxDigestScheduler.reschedule(app);
                result.finish();
            });
        });
    }

    private static void postDigestNotification(Context context, String text) {
        if (!InboxNotifications.shouldPostToShade(context)) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null || TextUtils.isEmpty(text)) {
            return;
        }
        InboxNotifications.ensureChannels(context);
        Intent open = new Intent(context,
                com.bmobile.inboxai.ui.journal.SafetyJournalActivity.class);
        open.putExtra(com.bmobile.inboxai.ui.journal.SafetyJournalActivity.EXTRA_PAGE,
                com.bmobile.inboxai.ui.journal.SafetyJournalActivity.PAGE_REPORTS);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification notification = new android.app.Notification.Builder(context,
                InboxNotifications.CHANNEL_DIGEST)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Inbox AI digest")
                .setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(910001, notification);
    }
}
