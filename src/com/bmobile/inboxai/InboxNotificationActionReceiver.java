/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.overlay.InboxSummaryOverlay;
import com.bmobile.inboxai.ui.InboxCopyHelper;

/** Notification quick actions: save, dismiss, copy, remind, done. */
public final class InboxNotificationActionReceiver extends BroadcastReceiver {

    public static final String EXTRA_MESSAGE_ID = "message_id";
    public static final String EXTRA_NOTIFICATION_ID = "notification_id";
    public static final String EXTRA_ACTION = "action";

    public static final String ACTION_SAVE = "save";
    public static final String ACTION_DISMISS = "dismiss";
    public static final String ACTION_COPY = "copy";
    public static final String ACTION_REMIND = "remind";
    public static final String ACTION_DONE = "done";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getStringExtra(EXTRA_ACTION);
        long id = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L);
        int notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1);
        if (ACTION_DISMISS.equals(action)) {
            cancelNotif(context, notifId);
            InboxSummaryOverlay.dismiss();
            return;
        }
        MessageRecord record = new MessageStore(context).getById(id);
        if (record == null) {
            return;
        }
        if (ACTION_SAVE.equals(action)) {
            MessageStore store = new MessageStore(context);
            boolean next = !record.saved;
            store.setSaved(id, next);
            Toast.makeText(context, next ? R.string.inbox_ai_saved : R.string.inbox_ai_unsaved,
                    Toast.LENGTH_SHORT).show();
            context.sendBroadcast(new Intent(InboxSettings.ACTION_FEED_CHANGED)
                    .setPackage(InboxSettings.PACKAGE_NAME));
            return;
        }
        if (ACTION_COPY.equals(action)) {
            InboxCopyHelper.copySummary(context, record);
            return;
        }
        if (ACTION_REMIND.equals(action)) {
            InboxMessageActions.remindInOneHour(context, record);
            cancelNotif(context, notifId);
            Toast.makeText(context, R.string.inbox_ai_remind_1h, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ACTION_DONE.equals(action)) {
            InboxMessageActions.markHandled(context, record);
            cancelNotif(context, notifId);
            Toast.makeText(context, R.string.inbox_ai_mark_done, Toast.LENGTH_SHORT).show();
        }
    }

    private static void cancelNotif(Context context, int notifId) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null && notifId >= 0) {
            nm.cancel(notifId);
        }
    }
}
