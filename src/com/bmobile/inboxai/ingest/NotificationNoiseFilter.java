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
            Pattern.compile("(?i)^(downloading|download(s|ed)?|download complete|"
                    + "failed to download|download failed|downloads?)\\.?$");
    private static final Pattern DOWNLOAD_BODY =
            Pattern.compile("(?i)(\\bdownload(ing|ed|s)?\\b|"
                    + "failed to download|could not download|unable to download|"
                    + "saving (file|to downloads)|transferring file)");
    private static final Pattern FILE_PROGRESS =
            Pattern.compile("(?i)\\.(mp4|mp3|apk|zip|pdf|jpg|png|gif|mkv|webm|docx?|gguf|"
                    + "rar|7z|tar|gz)\\b");
    private static final Pattern BYTE_PROGRESS =
            Pattern.compile("(?i)(\\d+(\\.\\d+)?\\s*(kb|mb|gb)\\s*/\\s*\\d|"
                    + "\\d+(\\.\\d+)?\\s*(kb|mb|gb)\\s+(downloaded|remaining|left))");
    private static final Pattern INSTALL_UPDATE =
            Pattern.compile("(?i)(installing|installed|update available|updating|"
                    + "app update|system update|software update|downloading update)");
    private static final Pattern MODEL_DOWNLOAD =
            Pattern.compile("(?i)(inbox ai|study helper|model download|downloading model|"
                    + "verifying download|gguf|huggingface|modelscope)");

    private NotificationNoiseFilter() {}

    /** Media / transport controls — never ingest or cancel (kills playback on many players). */
    public static boolean isMediaOrTransport(Notification notification) {
        if (notification == null) {
            return false;
        }
        if (Notification.CATEGORY_TRANSPORT.equals(notification.category)) {
            return true;
        }
        if (notification.extras == null) {
            return false;
        }
        if (notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            return true;
        }
        String template = notification.extras.getString(Notification.EXTRA_TEMPLATE);
        if (template != null && template.contains("MediaStyle")) {
            return true;
        }
        return false;
    }

    /**
     * Marketing / promo / recommendation noise — skip ingest.
     * Do <b>not</b> treat {@link Notification#CATEGORY_SOCIAL} as spam: Messenger,
     * Telegram, Instagram, etc. correctly use SOCIAL for real chat.
     */
    public static boolean isPromoOrSpam(Notification notification, String title, String text) {
        if (notification != null) {
            if (Notification.CATEGORY_PROMO.equals(notification.category)
                    || Notification.CATEGORY_RECOMMENDATION.equals(notification.category)) {
                return true;
            }
        }
        String combined = (safe(title) + " " + safe(text)).trim();
        if (TextUtils.isEmpty(combined)) {
            return false;
        }
        return PROMO_SPAM.matcher(combined).find();
    }

    private static final Pattern PROMO_SPAM = Pattern.compile(
            "(?i)(\\b\\d{1,3}\\s*%\\s*off\\b|sale ends|flash sale|limited.?time|shop now|"
                    + "act now|free shipping|newsletter|unsubscribe|promo code|coupon|"
                    + "daily deal|special offer|don'?t miss|exclusive offer|black friday|"
                    + "cyber monday|verify your account|rate us|review us on)");

    public static boolean isProgressOrDownloadNoise(Notification notification, String title,
            String text) {
        if (notification != null) {
            if (Notification.CATEGORY_SERVICE.equals(notification.category)
                    || Notification.CATEGORY_PROGRESS.equals(notification.category)
                    || Notification.CATEGORY_SYSTEM.equals(notification.category)) {
                return true;
            }
            if (notification.extras != null && notification.extras.getInt(
                    Notification.EXTRA_PROGRESS, -1) >= 0
                    && notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1) > 0) {
                return true;
            }
            String channelId = notification.getChannelId();
            if (channelId != null && channelId.contains("inbox_ai_download")) {
                return true;
            }
        }
        String safeTitle = safe(title).trim();
        String combined = (safeTitle + " " + safe(text)).trim();
        if (TextUtils.isEmpty(combined)) {
            return false;
        }
        if (DOWNLOAD_TITLE.matcher(safeTitle).matches()
                || DOWNLOAD_TITLE.matcher(safeTitle).find()) {
            return true;
        }
        if (INSTALL_UPDATE.matcher(combined).find()) {
            return true;
        }
        if (MODEL_DOWNLOAD.matcher(combined).find()) {
            return true;
        }
        if (PERCENT_PROGRESS.matcher(combined).find()) {
            return true;
        }
        if (BYTE_PROGRESS.matcher(combined).find()) {
            return true;
        }
        if (FILE_PROGRESS.matcher(combined).find()
                && (PERCENT_PROGRESS.matcher(combined).find()
                || BYTE_PROGRESS.matcher(combined).find()
                || DOWNLOAD_BODY.matcher(combined).find())) {
            return true;
        }
        if (DOWNLOAD_BODY.matcher(combined).find()
                && (PERCENT_PROGRESS.matcher(combined).find()
                || BYTE_PROGRESS.matcher(combined).find()
                || DOWNLOAD_TITLE.matcher(safeTitle).find()
                || FILE_PROGRESS.matcher(combined).find()
                || safeTitle.toLowerCase(Locale.US).contains("download"))) {
            return true;
        }
        String lower = combined.toLowerCase(Locale.US);
        if (lower.equals("downloading.") || lower.equals("downloading")
                || lower.startsWith("downloading ")
                || lower.contains(" download ") && lower.contains("%")) {
            return true;
        }
        return false;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
