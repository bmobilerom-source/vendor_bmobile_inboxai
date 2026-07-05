/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.app.Notification;
import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Pattern;

public final class CallIngestFilter {

    private static final Pattern MISSED = Pattern.compile("missed", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOICEMAIL = Pattern.compile("voicemail", Pattern.CASE_INSENSITIVE);
    private static final Pattern INCOMING = Pattern.compile("incoming", Pattern.CASE_INSENSITIVE);

    private CallIngestFilter() {}

    public static boolean isDialerPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        String pkg = packageName.toLowerCase(Locale.US);
        return pkg.contains("dialer") || pkg.contains("incallui") || pkg.equals("com.android.phone");
    }

    public static boolean isCallNotification(String packageName, Notification notification,
            String title, String text) {
        if (notification != null && Notification.CATEGORY_CALL.equals(notification.category)) {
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

    public static String heuristicSummary(String title, String text) {
        String who = !TextUtils.isEmpty(title) ? title : "Unknown caller";
        if (MISSED.matcher(safe(title) + " " + safe(text)).find()) {
            return "Missed call from " + who;
        }
        if (VOICEMAIL.matcher(safe(title) + " " + safe(text)).find()) {
            return "Voicemail from " + who;
        }
        return "Call from " + who;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
