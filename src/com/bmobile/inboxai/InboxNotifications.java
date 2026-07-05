/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

public final class InboxNotifications {

    private static final String CHANNEL_DOWNLOAD = "inbox_ai_download";

    private InboxNotifications() {}

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_DOWNLOAD,
                context.getString(R.string.inbox_ai_download_channel),
                NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(channel);
    }

    public static Notification buildDownloadForeground(Context context, int progress) {
        ensureChannels(context);
        Notification.Builder builder = new Notification.Builder(context, CHANNEL_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(context.getString(R.string.inbox_ai_download_notification))
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (progress > 0) {
            builder.setContentText(progress + "%");
        }
        return builder.build();
    }
}
