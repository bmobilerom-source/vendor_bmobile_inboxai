/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.ui.InboxSummaryDetailActivity;

final class SummaryNotifier {

    private SummaryNotifier() {}

    static void post(Context context, MessageRecord record, long id) {
        postInternal(context, record, id);
    }

    private static void postInternal(Context context, MessageRecord record, long id) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        InboxNotifications.ensureChannels(context);
        int notifId = (int) (id & 0xFFFF);
        Intent detail = new Intent(context, InboxSummaryDetailActivity.class);
        detail.putExtra(InboxSummaryDetailActivity.EXTRA_MESSAGE_ID, id);
        detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, notifId, detail,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent remindPending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_REMIND, notifId + 1);
        PendingIntent donePending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_DONE, notifId + 2);
        PendingIntent savePending = actionPending(context, notifId, id,
                InboxNotificationActionReceiver.ACTION_SAVE, notifId + 3);

        String title = record.summary;
        if (UrgencyScorer.needsReply(record.urgency)) {
            title = context.getString(R.string.inbox_ai_needs_reply) + " · " + title;
        }

        Notification.Builder builder =
                new Notification.Builder(context, InboxNotifications.CHANNEL_SUMMARY)
                        .setSmallIcon(android.R.drawable.ic_dialog_email)
                        .setContentTitle(title)
                        .setContentText(record.title)
                        .setContentIntent(contentIntent)
                        .setAutoCancel(true)
                        .setOnlyAlertOnce(true)
                        .setSilent(true)
                        .setLocalOnly(true)
                        .setCategory(Notification.CATEGORY_STATUS)
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_remind_1h),
                                remindPending).build())
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_mark_done),
                                donePending).build())
                        .addAction(new Notification.Action.Builder(
                                null, context.getString(R.string.inbox_ai_save_summary),
                                savePending).build());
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
