/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.ingest.CallIngestFilter;
import com.bmobile.inboxai.ingest.InboxContactAllowlist;

import java.util.Locale;
import java.util.regex.Pattern;

public final class UrgencyScorer {

    private static final Pattern PROMO = Pattern.compile(
            "(?i)\\b(sale|promo|discount|unsubscribe|offer|deal|marketing|newsletter)\\b");
    private static final Pattern URGENT = Pattern.compile(
            "(?i)\\b(otp|verify|verification|bank|payment|fraud|urgent|security|alert|"
                    + "password|locked|expire|deadline|asap)\\b");

    private UrgencyScorer() {}

    public static int score(android.content.Context context, String sourceType, String sender,
            String title, String body, int callCount) {
        String combined = safe(sender) + " " + safe(title) + " " + safe(body);
        if (InboxSettings.SOURCE_CALL.equals(sourceType)) {
            int base = callCount > 1 ? MessageRecord.URGENCY_URGENT : MessageRecord.URGENCY_ACTION;
            if (InboxContactAllowlist.isStarredSender(context, sender, title, body)) {
                return Math.min(MessageRecord.URGENCY_URGENT, base + 1);
            }
            return base;
        }
        if (URGENT.matcher(combined).find()) {
            return MessageRecord.URGENCY_URGENT;
        }
        if (PROMO.matcher(combined).find()) {
            return MessageRecord.URGENCY_LOW;
        }
        if (InboxContactAllowlist.isStarredSender(context, sender, title, body)) {
            return MessageRecord.URGENCY_ACTION;
        }
        if (combined.contains("?") || combined.toLowerCase(Locale.US).contains("please")) {
            return MessageRecord.URGENCY_ACTION;
        }
        return MessageRecord.URGENCY_NORMAL;
    }

    public static String urgencyLabel(int urgency) {
        switch (urgency) {
            case MessageRecord.URGENCY_URGENT:
                return "urgent";
            case MessageRecord.URGENCY_ACTION:
                return "action";
            case MessageRecord.URGENCY_LOW:
                return "low";
            default:
                return "normal";
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
