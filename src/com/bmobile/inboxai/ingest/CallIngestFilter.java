/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CallIngestFilter {

    private static final Pattern MISSED = Pattern.compile("missed", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOICEMAIL = Pattern.compile("voicemail", Pattern.CASE_INSENSITIVE);
    private static final Pattern INCOMING = Pattern.compile("incoming", Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM_WHO = Pattern.compile("(?i)from\\s+([^\\[,.\\n]+)");
    private static final Pattern COUNT_MISSED =
            Pattern.compile("(?i)(\\d+)\\s+missed\\s+calls?");
    private static final Pattern GENERIC_CALL_TITLE =
            Pattern.compile("(?i)^(missed call|incoming call|call|voicemail|phone|\\d+\\s+missed.*)$");

    private CallIngestFilter() {}

    public static boolean isDialerPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        String pkg = packageName.toLowerCase(Locale.US);
        return pkg.contains("dialer") || pkg.contains("incallui") || pkg.equals("com.android.phone");
    }

    public static boolean isCallNotification(String packageName, android.app.Notification notification,
            String title, String text) {
        if (notification != null && android.app.Notification.CATEGORY_CALL.equals(notification.category)) {
            return true;
        }
        if (isDialerPackage(packageName)) {
            String combined = safe(title) + " " + safe(text);
            return MISSED.matcher(combined).find()
                    || VOICEMAIL.matcher(combined).find()
                    || INCOMING.matcher(combined).find()
                    || combined.toLowerCase(Locale.US).contains("call");
        }
        String combined = safe(title) + " " + safe(text);
        return MISSED.matcher(combined).find() || VOICEMAIL.matcher(combined).find();
    }

    public static boolean shouldIngest(String title, String text, boolean ingestIncoming) {
        String combined = safe(title) + " " + safe(text);
        if (INCOMING.matcher(combined).find() && !MISSED.matcher(combined).find()) {
            return ingestIncoming;
        }
        return MISSED.matcher(combined).find()
                || VOICEMAIL.matcher(combined).find()
                || combined.toLowerCase(Locale.US).contains("missed call");
    }

    public static int parseCallCount(String title, String text) {
        String combined = safe(title) + " " + safe(text);
        Matcher count = COUNT_MISSED.matcher(combined);
        if (count.find()) {
            try {
                return Integer.parseInt(count.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return MISSED.matcher(combined).find() ? 1 : 0;
    }

    public static String heuristicSummary(String title, String text) {
        String who = resolveCaller(title, text);
        String combined = safe(title) + " " + safe(text);
        int count = parseCallCount(title, text);
        if (MISSED.matcher(combined).find()) {
            if (count > 1) {
                return count + " missed calls from " + who;
            }
            return "Missed call from " + who;
        }
        if (VOICEMAIL.matcher(combined).find()) {
            return "Voicemail from " + who;
        }
        return "Call from " + who;
    }

    private static String resolveCaller(String title, String text) {
        if (!TextUtils.isEmpty(title) && !GENERIC_CALL_TITLE.matcher(title.trim()).matches()) {
            return title.trim();
        }
        Matcher from = FROM_WHO.matcher(safe(text));
        if (from.find()) {
            return from.group(1).trim();
        }
        return !TextUtils.isEmpty(title) ? title.trim() : "Unknown caller";
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
