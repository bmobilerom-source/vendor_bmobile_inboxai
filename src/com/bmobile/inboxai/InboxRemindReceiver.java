/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.overlay.InboxSummaryOverlay;

public final class InboxRemindReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        long id = intent.getLongExtra(InboxNotificationActionReceiver.EXTRA_MESSAGE_ID, -1L);
        if (id < 0) {
            return;
        }
        MessageRecord record = new MessageStore(context).getById(id);
        if (record == null || record.handled) {
            return;
        }
        new MessageStore(context).setSnoozedUntil(id, 0);
        if (InboxSettings.isOutputOverlay(context)) {
            InboxSummaryOverlay.show(context, record);
        } else if (InboxNotifications.shouldPostToShade(context)) {
            SummaryNotifier.post(context, record, id);
        }
    }
}
