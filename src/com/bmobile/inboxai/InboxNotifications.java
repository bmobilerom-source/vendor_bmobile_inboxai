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
import android.util.Log;

/** Creates Inbox AI notification channels with production-safe importance. */
public final class InboxNotifications {

    private static final String TAG = "InboxNotif";
    private static final String CHANNEL_DOWNLOAD = "inbox_ai_download";
    public static final String CHANNEL_SUMMARY = "inbox_ai_summary";
    public static final String CHANNEL_DIGEST = "inbox_ai_digest";
    public static final String CHANNEL_CATCHUP = "inbox_ai_catchup";
    public static final String CHANNEL_JOURNAL = "inbox_journal_reviews";

    private static final String GROUP_SERVICE = "inbox_ai_service";

    private InboxNotifications() {}

    /** Parent opt-in for any user-facing shade post (summary, digest, catch-up, journal). */
    public static boolean shouldPostToShade(Context context) {
        return InboxSettings.isOutputNotif(context);
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        // Silent progress — keep quiet.
        create(nm, CHANNEL_DOWNLOAD,
                context.getString(R.string.inbox_ai_download_channel),
                context.getString(R.string.inbox_ai_download_channel_desc),
                NotificationManager.IMPORTANCE_MIN, false);
        // Per-message shade summaries stay low-noise.
        create(nm, CHANNEL_SUMMARY,
                context.getString(R.string.inbox_ai_channel_name),
                context.getString(R.string.inbox_ai_channel_desc),
                NotificationManager.IMPORTANCE_LOW, false);
        // Parent-facing digests / catch-up / journal must be visible.
        create(nm, CHANNEL_DIGEST,
                context.getString(R.string.inbox_ai_digest_channel),
                context.getString(R.string.inbox_ai_digest_channel_desc),
                NotificationManager.IMPORTANCE_DEFAULT, true);
        create(nm, CHANNEL_CATCHUP,
                context.getString(R.string.inbox_ai_catchup_channel),
                context.getString(R.string.inbox_ai_catchup_channel_desc),
                NotificationManager.IMPORTANCE_DEFAULT, true);
        create(nm, CHANNEL_JOURNAL,
                context.getString(R.string.inbox_journal_channel),
                context.getString(R.string.inbox_journal_notif_body),
                NotificationManager.IMPORTANCE_DEFAULT, true);

        if (!nm.areNotificationsEnabled()) {
            Log.w(TAG, "App notifications disabled — digests/catch-up will not show until enabled");
        }
    }

    /** Dismiss every posted Inbox AI notification (summaries, digests, journal, …). */
    public static void cancelAll(Context context) {
        if (context == null) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        nm.cancelAll();
    }

    private static void create(NotificationManager nm, String id, String name, String desc,
            int importance, boolean badge) {
        NotificationChannel existing = nm.getNotificationChannel(id);
        // Upgrade parent-facing channels that were created too quiet on earlier builds.
        if (existing != null && existing.getImportance() < importance
                && importance >= NotificationManager.IMPORTANCE_DEFAULT) {
            nm.deleteNotificationChannel(id);
            existing = null;
        }
        if (existing != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(id, name, importance);
        channel.setDescription(desc);
        channel.setShowBadge(badge);
        if (importance <= NotificationManager.IMPORTANCE_LOW) {
            channel.enableVibration(false);
            channel.setSound(null, null);
            channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
            channel.setShowBadge(false);
        }
        nm.createNotificationChannel(channel);
    }

    public static Notification buildDownloadForeground(Context context, int progress) {
        ensureChannels(context);
        Notification.Builder builder = new Notification.Builder(context, CHANNEL_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(context.getString(R.string.inbox_ai_download_notification))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setLocalOnly(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setPriority(Notification.PRIORITY_MIN)
                .setGroup(GROUP_SERVICE)
                .setGroupSummary(false);
        if (progress > 0) {
            builder.setContentText(progress + "%");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setAllowSystemGeneratedContextualActions(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED);
        }
        return builder.build();
    }
}
