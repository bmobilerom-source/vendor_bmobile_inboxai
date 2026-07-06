/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageStore;

public final class InboxDigestReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !InboxSettings.isEnabled(context)
                || !InboxSettings.digestEnabled(context)) {
            return;
        }
        long since = InboxSettings.digestLastRun(context);
        if (since <= 0) {
            since = System.currentTimeMillis() - java.util.concurrent.TimeUnit.HOURS.toMillis(12);
        }
        int[] buckets = new MessageStore(context).countDigestBuckets(since);
        int action = buckets[0];
        int calls = buckets[1];
        int low = buckets[2];
        if (action == 0 && calls == 0 && low == 0) {
            InboxSettings.setDigestLastRun(context, System.currentTimeMillis());
            InboxDigestScheduler.reschedule(context);
            return;
        }
        String text = action + " need reply · " + calls + " missed calls · " + low + " low priority";
        postDigestNotification(context, text);
        InboxSettings.setDigestLastRun(context, System.currentTimeMillis());
        InboxDigestScheduler.reschedule(context);
    }

    private static void postDigestNotification(Context context, String text) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null || TextUtils.isEmpty(text)) {
            return;
        }
        String channelId = "inbox_ai_digest";
        NotificationChannel channel = new NotificationChannel(channelId, "Inbox AI digests",
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
        Intent open = new Intent();
        open.setClassName("com.android.settings",
                "com.android.settings.SubSettings");
        open.putExtra(":settings:show_fragment",
                "com.bmobile.fragments.InboxAiFeedFragment");
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification notification = new android.app.Notification.Builder(context,
                channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Inbox AI digest")
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setSilent(true)
                .build();
        nm.notify(910001, notification);
    }
}
