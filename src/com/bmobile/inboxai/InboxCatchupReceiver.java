/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.overlay.InboxSummaryOverlay;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * After quiet hours end, surface unhandled ACTION/URGENT messages so parents catch up.
 */
public final class InboxCatchupReceiver extends BroadcastReceiver {

    private static final String TAG = "InboxCatchup";
    private static final int REQ_CATCHUP = 7003;
    private static final int NOTIF_ID = 910002;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !InboxSettings.isEnabled(context)) {
            return;
        }
        if (InboxSettings.ACTION_CATCHUP_ALARM.equals(intent.getAction())) {
            runCatchup(context.getApplicationContext());
        }
        InboxCatchupScheduler.reschedule(context.getApplicationContext());
    }

    static void runCatchup(Context context) {
        if (InboxQuietHours.isActive(context)) {
            return;
        }
        long since = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(14);
        List<MessageRecord> items = new MessageStore(context).queryUnhandledAction(5, since);
        if (items.isEmpty()) {
            Log.d(TAG, "No catch-up items");
            return;
        }
        postCatchupNotification(context, items);
        MessageRecord top = items.get(0);
        if (InboxSettings.isOutputOverlay(context)
                && android.provider.Settings.canDrawOverlays(context)
                && !com.bmobile.inboxai.overlay.InboxMediaGuard.shouldAvoidOverlay(context)) {
            InboxSummaryOverlay.show(context, top);
        }
    }

    private static void postCatchupNotification(Context context, List<MessageRecord> items) {
        // Catch-up shade posts follow the same parent "notifications" toggle as summaries.
        if (!InboxSettings.isOutputNotif(context)) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        InboxNotifications.ensureChannels(context);

        StringBuilder body = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            MessageRecord r = items.get(i);
            String who = !TextUtils.isEmpty(r.sender) ? r.sender
                    : !TextUtils.isEmpty(r.title) ? r.title : "Someone";
            if (i > 0) {
                body.append('\n');
            }
            body.append("• ").append(who).append(" — ").append(r.summary);
        }
        Intent open = new Intent(context,
                com.bmobile.inboxai.ui.journal.SafetyJournalActivity.class);
        open.putExtra(com.bmobile.inboxai.ui.journal.SafetyJournalActivity.EXTRA_PAGE,
                com.bmobile.inboxai.ui.journal.SafetyJournalActivity.PAGE_URGENT);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        android.app.Notification notification = new android.app.Notification.Builder(context,
                InboxNotifications.CHANNEL_CATCHUP)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.inbox_ai_catchup_title)
                        + " (" + items.size() + ")")

                .setContentText(items.get(0).summary)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(body.toString()))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(NOTIF_ID, notification);
    }

    /** Schedules daily catch-up at quiet-hours end. */
    public static final class InboxCatchupScheduler {
        private InboxCatchupScheduler() {}

        public static void reschedule(Context context) {
            cancel(context);
            if (!InboxSettings.isEnabled(context) || !InboxQuietHours.enabled(context)) {
                return;
            }
            int hour = InboxQuietHours.endHour(context);
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, 5);
            cal.set(Calendar.SECOND, 0);
            if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
                cal.add(Calendar.DAY_OF_YEAR, 1);
            }
            Intent intent = new Intent(context, InboxCatchupReceiver.class);
            intent.setAction(InboxSettings.ACTION_CATCHUP_ALARM);
            PendingIntent pi = PendingIntent.getBroadcast(context, REQ_CATCHUP, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = context.getSystemService(AlarmManager.class);
            if (am == null) {
                return;
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY, pi);
            Log.d(TAG, "Scheduled catch-up at hour " + hour);
        }

        public static void cancel(Context context) {
            AlarmManager am = context.getSystemService(AlarmManager.class);
            if (am == null) {
                return;
            }
            Intent intent = new Intent(context, InboxCatchupReceiver.class);
            intent.setAction(InboxSettings.ACTION_CATCHUP_ALARM);
            PendingIntent pi = PendingIntent.getBroadcast(context, REQ_CATCHUP, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
        }
    }
}
