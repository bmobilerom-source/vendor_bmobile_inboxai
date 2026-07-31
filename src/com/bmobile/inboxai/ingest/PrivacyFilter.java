/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.text.TextUtils;

import java.util.regex.Pattern;

public final class PrivacyFilter {

    private static final Pattern OTP_PATTERN = Pattern.compile(
            "\\b\\d{4,8}\\b.*(code|otp|verify|verification|pin)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CARD_PATTERN = Pattern.compile(
            "\\b\\d{4}[ -]?\\d{4}[ -]?\\d{4}[ -]?\\d{4}\\b");

    private PrivacyFilter() {}

    public static boolean shouldSkip(String title, String body) {
        String combined = safe(title) + " " + safe(body);
        if (OTP_PATTERN.matcher(combined).find()) {
            return false; // ingest but redact — do not skip entirely
        }
        return false;
    }

    public static String redactForStorage(String body) {
        if (TextUtils.isEmpty(body)) {
            return body;
        }
        String redacted = body;
        if (OTP_PATTERN.matcher(redacted).find()) {
            redacted = "Verification code received";
        }
        redacted = CARD_PATTERN.matcher(redacted).replaceAll("[card]");
        return redacted;
    }

    public static String redactForCopy(String body) {
        return redactForStorage(body);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
