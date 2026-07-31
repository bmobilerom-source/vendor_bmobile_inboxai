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
import com.bmobile.inboxai.ui.InboxCopyHelper;

public final class InboxCopyReceiver extends BroadcastReceiver {

    public static final String EXTRA_MESSAGE_ID = "message_id";
    public static final String EXTRA_COPY_SUMMARY = "copy_summary";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        long id = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L);
        MessageRecord record = new MessageStore(context).getById(id);
        if (record == null) {
            return;
        }
        if (intent.getBooleanExtra(EXTRA_COPY_SUMMARY, true)) {
            InboxCopyHelper.copySummary(context, record);
        } else {
            InboxCopyHelper.copyMessage(context, record);
        }
    }
}
