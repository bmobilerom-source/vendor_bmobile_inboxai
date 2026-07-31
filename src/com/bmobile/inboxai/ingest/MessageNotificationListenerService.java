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
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.journal.JournalSettings;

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
        cancelNotificationKey(context, notificationKey, null);
    }

    public static void cancelNotificationKey(Context context, String notificationKey,
            String packageName) {
        if (TextUtils.isEmpty(notificationKey) || sInstance == null) {
            return;
        }
        if (com.bmobile.inboxai.overlay.InboxMediaGuard.shouldDeferNotificationCancel(context)) {
            if (InboxSettings.diagnostics(context)) {
                Log.d(TAG, "Defer cancel while media playing key=" + notificationKey);
            }
            return;
        }
        if (!TextUtils.isEmpty(packageName)
                && !InboxPackageAllowlist.isMessagingPackage(packageName)) {
            if (InboxSettings.diagnostics(context)) {
                Log.d(TAG, "Skip cancel non-messaging pkg=" + packageName);
            }
            return;
        }
        try {
            StatusBarNotification sbn = findActiveNotification(notificationKey);
            if (sbn != null && NotificationNoiseFilter.isMediaOrTransport(sbn.getNotification())) {
                if (InboxSettings.diagnostics(context)) {
                    Log.d(TAG, "Skip cancel media/transport key=" + notificationKey);
                }
                return;
            }
            sInstance.cancelNotification(notificationKey);
        } catch (SecurityException ignored) {
        }
    }

    private static StatusBarNotification findActiveNotification(String key) {
        if (sInstance == null || TextUtils.isEmpty(key)) {
            return null;
        }
        try {
            StatusBarNotification[] active = sInstance.getActiveNotifications();
            if (active == null) {
                return null;
            }
            for (StatusBarNotification sbn : active) {
                if (sbn != null && key.equals(sbn.getKey())) {
                    return sbn;
                }
            }
        } catch (SecurityException ignored) {
        }
        return null;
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

        if (NotificationNoiseFilter.isMediaOrTransport(n)) {
            if (InboxSettings.diagnostics(this)) {
                Log.d(TAG, "Skip media/transport from " + pkg);
            }
            return;
        }

        if (NotificationNoiseFilter.isProgressOrDownloadNoise(n, title, text)) {
            if (InboxSettings.diagnostics(this)) {
                Log.d(TAG, "Skip download/progress noise from " + pkg + " title=" + title);
            }
            return;
        }

        if (NotificationNoiseFilter.isPromoOrSpam(n, title, text)) {
            if (InboxSettings.diagnostics(this)) {
                Log.d(TAG, "Skip promo/spam from " + pkg + " title=" + title);
            }
            return;
        }

        if (InboxSettings.diagnostics(this)) {
            Log.d(TAG, "Ingest " + sourceType + " from " + pkg + " title=" + title);
        }

        String direction = MessageRecord.DIRECTION_IN;
        String peer = title;
        String bodyText = text;
        if (JournalSettings.ingestOutgoing(this)
                && InboxSettings.SOURCE_NOTIFICATION.equals(sourceType)) {
            OutgoingCue cue = detectOutgoing(this, n, title, text);
            if (cue != null && cue.outgoing) {
                direction = MessageRecord.DIRECTION_OUT;
                if (!TextUtils.isEmpty(cue.peer)) {
                    peer = cue.peer;
                }
                if (!TextUtils.isEmpty(cue.body)) {
                    bodyText = cue.body;
                }
            }
        }

        SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                sourceType,
                pkg,
                peer,
                title,
                bodyText,
                pkg + ":" + sbn.getKey() + (MessageRecord.DIRECTION_OUT.equals(direction)
                        ? ":out" : ""),
                sbn.getKey(),
                sbn.getPostTime(),
                direction));
    }

    private static final class OutgoingCue {
        final boolean outgoing;
        final String peer;
        final String body;

        OutgoingCue(boolean outgoing, String peer, String body) {
            this.outgoing = outgoing;
            this.peer = peer;
            this.body = body;
        }
    }

    /**
     * Best-effort outbound detection for scoped chat apps (MessagingStyle self / "You:" cues).
     * Full app send capture needs SMS Sent box or OEM APIs — this covers visible notif paths.
     * Uses Builder.recoverBuilder (platform has no extractMessagingStyleFromNotification).
     */
    private static OutgoingCue detectOutgoing(Context context, android.app.Notification n,
            String title, String text) {
        try {
            android.app.Notification.Style recovered =
                    android.app.Notification.Builder.recoverBuilder(context, n).getStyle();
            if (recovered instanceof android.app.Notification.MessagingStyle) {
                android.app.Notification.MessagingStyle style =
                        (android.app.Notification.MessagingStyle) recovered;
                android.app.Person user = style.getUser();
                java.util.List<android.app.Notification.MessagingStyle.Message> messages =
                        style.getMessages();
                if (messages != null && !messages.isEmpty()) {
                    android.app.Notification.MessagingStyle.Message last =
                            messages.get(messages.size() - 1);
                    // Null senderPerson means current user (platform MessagingStyle contract).
                    android.app.Person sender = last.getSenderPerson();
                    boolean self = sender == null
                            || (user != null && !TextUtils.isEmpty(user.getKey())
                                    && TextUtils.equals(user.getKey(), sender.getKey()))
                            || (user != null && sender.getName() != null
                                    && user.getName() != null
                                    && user.getName().toString().equalsIgnoreCase(
                                            sender.getName().toString()));
                    if (self) {
                        String peer = !TextUtils.isEmpty(title) ? title : "Chat";
                        CharSequence body = last.getText();
                        return new OutgoingCue(true, peer,
                                body == null ? text : body.toString());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        String combined = ((title == null ? "" : title) + "\n" + (text == null ? "" : text))
                .trim();
        String lower = combined.toLowerCase(java.util.Locale.US);
        if (lower.startsWith("you:") || lower.startsWith("you —") || lower.startsWith("you -")
                || lower.contains("\nyou:") || "you".equalsIgnoreCase(title)) {
            String peer = "Chat";
            String body = text;
            if (text != null && text.toLowerCase(java.util.Locale.US).startsWith("you:")) {
                body = text.substring(4).trim();
            }
            return new OutgoingCue(true, peer, body);
        }
        return null;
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
