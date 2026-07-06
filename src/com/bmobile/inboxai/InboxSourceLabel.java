/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;

public final class InboxSourceLabel {

    private InboxSourceLabel() {}

    public static String chipLabel(MessageRecord record) {
        if (record == null) {
            return "";
        }
        if (InboxSettings.SOURCE_SMS.equals(record.sourceType)) {
            return "SMS";
        }
        if (InboxSettings.SOURCE_CALL.equals(record.sourceType)) {
            return "Call";
        }
        if (!TextUtils.isEmpty(record.packageName) && record.packageName.contains("whatsapp")) {
            return "WhatsApp";
        }
        if (!TextUtils.isEmpty(record.packageName) && record.packageName.contains("messaging")) {
            return "Msg";
        }
        if (!TextUtils.isEmpty(record.packageName) && record.packageName.contains("gmail")) {
            return "Mail";
        }
        return "App";
    }
}
