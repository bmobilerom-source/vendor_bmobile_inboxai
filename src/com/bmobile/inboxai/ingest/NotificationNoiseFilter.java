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

/** Drops download/progress/system notifications before they reach the summarizer. */
public final class NotificationNoiseFilter {

    private static final Pattern PERCENT_PROGRESS =
            Pattern.compile("\\(\\s*\\d{1,3}\\s*%\\s*\\)");
    private static final Pattern DOWNLOAD_TITLE =
            Pattern.compile("(?i)^(downloading|download complete|failed to download|download failed)\\.?$");
    private static final Pattern DOWNLOAD_BODY =
            Pattern.compile("(?i)(download(ing)?\\s+(complete|failed|progress|started|finished)|"
                    + "failed to download|could not download|unable to download)");
    private static final Pattern FILE_PROGRESS =
            Pattern.compile("(?i)\\.(mp4|mp3|apk|zip|pdf|jpg|png|gif|mkv|webm|docx?)\\s*\\(\\s*\\d");

    private NotificationNoiseFilter() {}

    public static boolean isProgressOrDownloadNoise(Notification notification, String title,
            String text) {
        if (notification != null) {
            if (Notification.CATEGORY_PROGRESS.equals(notification.category)) {
                return true;
            }
            if (notification.extras != null && notification.extras.getInt(
                    Notification.EXTRA_PROGRESS, -1) >= 0
                    && notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1) > 0) {
                return true;
            }
        }
        String safeTitle = safe(title).trim();
        String combined = (safeTitle + " " + safe(text)).trim();
        if (TextUtils.isEmpty(combined)) {
            return false;
        }
        if (DOWNLOAD_TITLE.matcher(safeTitle).matches()) {
            return true;
        }
        if (PERCENT_PROGRESS.matcher(combined).find()) {
            return true;
        }
        if (FILE_PROGRESS.matcher(combined).find()) {
            return true;
        }
        if (DOWNLOAD_BODY.matcher(combined).find()
                && (PERCENT_PROGRESS.matcher(combined).find()
                || DOWNLOAD_TITLE.matcher(safeTitle).find()
                || safeTitle.equalsIgnoreCase("downloading"))) {
            return true;
        }
        String lower = combined.toLowerCase(Locale.US);
        if (lower.equals("downloading.") || lower.equals("downloading")) {
            return true;
        }
        return false;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
