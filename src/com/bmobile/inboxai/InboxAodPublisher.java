/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

import java.util.concurrent.TimeUnit;

public final class InboxAodPublisher {

    private InboxAodPublisher() {}

    public static void publish(Context context, MessageRecord record) {
        if (!InboxSettings.isOutputAod(context) || record == null) {
            return;
        }
        if (record.urgency < MessageRecord.URGENCY_ACTION || record.handled) {
            refresh(context);
            return;
        }
        String line = InboxSourceLabel.chipLabel(record) + " · " + record.summary;
        InboxAodStore.setLine(context, line);
    }

    public static void refresh(Context context) {
        MessageRecord latest = new MessageStore(context).findLatestUrgentForAod(
                TimeUnit.HOURS.toMillis(6));
        if (latest == null) {
            InboxAodStore.clear(context);
            return;
        }
        publish(context, latest);
    }
}
