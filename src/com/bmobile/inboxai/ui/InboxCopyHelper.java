/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.ingest.PrivacyFilter;

public final class InboxCopyHelper {

    private InboxCopyHelper() {}

    public static void copySummary(Context context, MessageRecord record) {
        copy(context, record.summary, R.string.inbox_ai_copied_summary);
    }

    public static void copyMessage(Context context, MessageRecord record) {
        copy(context, PrivacyFilter.redactForCopy(record.rawBody), R.string.inbox_ai_copied_message);
    }

    public static void copyPhoneNumber(Context context, MessageRecord record) {
        String phone = InboxCallActions.extractPhoneNumber(record);
        if (phone == null || phone.isEmpty()) {
            Toast.makeText(context, R.string.inbox_ai_no_phone, Toast.LENGTH_SHORT).show();
            return;
        }
        copy(context, phone, R.string.inbox_ai_copied_number);
    }

    private static void copy(Context context, String text, int toastRes) {
        if (text == null || text.isEmpty()) {
            return;
        }
        ClipboardManager cm = context.getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Inbox AI", text));
        }
        Toast.makeText(context, toastRes, Toast.LENGTH_SHORT).show();
    }
}
