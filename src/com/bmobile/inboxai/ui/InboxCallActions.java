/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.database.MessageRecord;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Call-back and copy-number helpers for missed-call summaries. */
public final class InboxCallActions {

    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?:tel:|phone:)?(\\+?[\\d][\\d\\s().\\-]{5,}\\d)");

    private InboxCallActions() {}

    public static boolean isCallRecord(MessageRecord record) {
        return record != null && InboxSettings.SOURCE_CALL.equals(record.sourceType);
    }

    public static String extractPhoneNumber(MessageRecord record) {
        if (record == null) {
            return null;
        }
        String fromBody = findPhone(record.rawBody);
        if (!TextUtils.isEmpty(fromBody)) {
            return normalizePhone(fromBody);
        }
        return findPhone(record.title);
    }

    public static Intent dialIntent(MessageRecord record) {
        String phone = extractPhoneNumber(record);
        if (TextUtils.isEmpty(phone)) {
            return new Intent(Intent.ACTION_DIAL);
        }
        return new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)));
    }

    private static String findPhone(String text) {
        if (TextUtils.isEmpty(text)) {
            return null;
        }
        Matcher m = PHONE_PATTERN.matcher(text);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private static String normalizePhone(String raw) {
        if (raw == null) {
            return null;
        }
        return raw.replaceAll("[^+\\d]", "");
    }
}
