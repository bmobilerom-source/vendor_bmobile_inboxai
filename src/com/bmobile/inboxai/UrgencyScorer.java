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
    /** Real urgency — avoid benign "payment received" receipts (see BENIGN_RECEIPT). */
    private static final Pattern URGENT = Pattern.compile(
            "(?i)\\b(otp|verify|verification|fraud|urgent|security alert|security code|"
                    + "password|account locked|locked out|expire|deadline|asap|emergency|"
                    + "unauthorized|suspicious)\\b");
    /** Confirmation/receipt copy that previously over-fired via payment|bank. */
    private static final Pattern BENIGN_RECEIPT = Pattern.compile(
            "(?i)\\b(payment (of|received|successful|confirmed)|thanks for (your )?payment|"
                    + "receipt|order (shipped|delivered)|tracking)\\b");
    private static final Pattern BANK_ACTION = Pattern.compile(
            "(?i)\\b(bank|card ending|declined|overdraft|transfer failed)\\b");
    private static final Pattern NEEDS_REPLY = Pattern.compile(
            "(?i)\\b(can you|could you|would you|please (reply|confirm|call|text|let)|"
                    + "let me know|need you to|need your|confirm|rsvp|pick up|"
                    + "call me|text me|reply|respond|get back to me|are you (free|coming|there)|"
                    + "what time|when (are|can|will)|where (are|should)|"
                    + "coming\\?|available\\?)\\b");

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
        if (BENIGN_RECEIPT.matcher(combined).find()
                && !URGENT.matcher(combined).find()
                && !BANK_ACTION.matcher(combined).find()) {
            return MessageRecord.URGENCY_NORMAL;
        }
        if (URGENT.matcher(combined).find() || BANK_ACTION.matcher(combined).find()) {
            return MessageRecord.URGENCY_URGENT;
        }
        if (PROMO.matcher(combined).find()) {
            return MessageRecord.URGENCY_LOW;
        }
        if (NEEDS_REPLY.matcher(combined).find()
                || combined.contains("?")) {
            int level = MessageRecord.URGENCY_ACTION;
            if (InboxContactAllowlist.isStarredSender(context, sender, title, body)) {
                return MessageRecord.URGENCY_URGENT;
            }
            return level;
        }
        if (InboxContactAllowlist.isStarredSender(context, sender, title, body)) {
            return MessageRecord.URGENCY_ACTION;
        }
        if (combined.toLowerCase(Locale.US).contains("please")) {
            return MessageRecord.URGENCY_ACTION;
        }
        return MessageRecord.URGENCY_NORMAL;
    }

    /** True when a parent should treat this as something to answer or act on. */
    public static boolean needsReply(int urgency) {
        return urgency >= MessageRecord.URGENCY_ACTION;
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
