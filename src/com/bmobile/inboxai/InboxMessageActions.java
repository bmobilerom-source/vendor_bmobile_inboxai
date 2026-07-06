/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.ingest.MessageNotificationListenerService;
import com.bmobile.inboxai.overlay.InboxSummaryOverlay;
import com.bmobile.inboxai.ui.InboxCallActions;

import java.util.concurrent.TimeUnit;

public final class InboxMessageActions {

    private InboxMessageActions() {}

    public static void openSource(Context context, MessageRecord record) {
        if (record == null) {
            return;
        }
        Intent launch;
        if (InboxSettings.SOURCE_CALL.equals(record.sourceType)) {
            launch = InboxCallActions.dialIntent(record);
        } else if (TextUtils.isEmpty(record.packageName)
                || InboxSettings.SOURCE_SMS.equals(record.sourceType)
                || "sms".equals(record.packageName)) {
            launch = context.getPackageManager().getLaunchIntentForPackage(
                    "com.google.android.apps.messaging");
            if (launch == null) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_APP_MESSAGING);
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            launch = context.getPackageManager().getLaunchIntentForPackage(record.packageName);
            if (launch == null) {
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(launch);
    }

    public static void snooze(Context context, MessageRecord record, long durationMs) {
        if (record == null) {
            return;
        }
        new MessageStore(context).setSnoozedUntil(record.id,
                System.currentTimeMillis() + durationMs);
        InboxSummaryOverlay.dismiss();
        context.sendBroadcast(new Intent(InboxSettings.ACTION_FEED_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
    }

    public static void remindInOneHour(Context context, MessageRecord record) {
        snooze(context, record, TimeUnit.HOURS.toMillis(1));
        Intent intent = new Intent(context, InboxRemindReceiver.class);
        intent.setAction(InboxSettings.ACTION_REMIND);
        intent.putExtra(InboxNotificationActionReceiver.EXTRA_MESSAGE_ID, record.id);
        android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(context,
                (int) record.id, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        | android.app.PendingIntent.FLAG_IMMUTABLE);
        android.app.AlarmManager am = context.getSystemService(android.app.AlarmManager.class);
        if (am != null) {
            am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1), pi);
        }
    }

    public static void markHandled(Context context, MessageRecord record) {
        if (record == null) {
            return;
        }
        new MessageStore(context).setHandled(record.id, true);
        if (!TextUtils.isEmpty(record.notificationKey)) {
            MessageNotificationListenerService.cancelNotificationKey(context,
                    record.notificationKey);
        }
        InboxSummaryOverlay.dismiss();
        InboxAodPublisher.refresh(context);
        context.sendBroadcast(new Intent(InboxSettings.ACTION_FEED_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
    }
}
