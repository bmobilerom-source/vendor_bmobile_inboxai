/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.ui.InboxSummaryDetailActivity;

final class SummaryNotifier {

    private static final String CHANNEL_ID = "inbox_ai_summary";

    private SummaryNotifier() {}

    static void post(Context context, MessageRecord record, long id) {
        postWithImportance(context, record, id, record != null
                && record.urgency >= com.bmobile.inboxai.database.MessageRecord.URGENCY_URGENT
                ? NotificationManager.IMPORTANCE_DEFAULT
                : NotificationManager.IMPORTANCE_LOW);
    }

    static void postWithImportance(Context context, MessageRecord record, long id, int importance) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.inbox_ai_channel_name),
                    importance);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        int notifId = (int) (id & 0xFFFF);
        Intent detail = new Intent(context, InboxSummaryDetailActivity.class);
        detail.putExtra(InboxSummaryDetailActivity.EXTRA_MESSAGE_ID, id);
        detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, notifId, detail,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent copyPending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_COPY, notifId + 1);
        PendingIntent savePending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_SAVE, notifId + 2);
        PendingIntent dismissPending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_DISMISS, notifId + 3);

        Notification.Builder builder =
                new Notification.Builder(context, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_dialog_email)
                        .setContentTitle(record.summary)
                        .setContentText(record.title)
                        .setContentIntent(contentIntent)
                        .setAutoCancel(true)
                        .setOnlyAlertOnce(true)
                        .setSilent(true)
                        .setLocalOnly(true)
                        .setCategory(Notification.CATEGORY_STATUS)
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_copy_summary),
                                copyPending).build())
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_save_summary),
                                savePending).build())
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_dismiss),
                                dismissPending).build());
        nm.notify(notifId, builder.build());
    }

    private static PendingIntent actionPending(Context context, int notifId, long messageId,
            String action, int requestCode) {
        Intent intent = new Intent(context, InboxNotificationActionReceiver.class);
        intent.putExtra(InboxNotificationActionReceiver.EXTRA_MESSAGE_ID, messageId);
        intent.putExtra(InboxNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId);
        intent.putExtra(InboxNotificationActionReceiver.EXTRA_ACTION, action);
        return PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
