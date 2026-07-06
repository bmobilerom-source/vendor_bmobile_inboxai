/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Package filter for notification ingest — SMS and calls bypass when enabled. */
public final class InboxPackageAllowlist {

    public static final String KEY_ALLOWLIST_ENABLED = "bmobile_inboxai_allowlist_enabled";
    public static final String KEY_PACKAGE_ALLOWLIST = "bmobile_inboxai_package_allowlist";

    /** Default when allowlist is on and list is empty. */
    public static final String DEFAULT_PACKAGES =
            "com.android.mms,"
                    + "com.google.android.apps.messaging,"
                    + "com.whatsapp,"
                    + "com.android.dialer,"
                    + "com.google.android.dialer,"
                    + "com.android.email,"
                    + "com.google.android.gm,"
                    + "org.telegram.messenger,"
                    + "org.thoughtcrime.securesms";

    private InboxPackageAllowlist() {}

    public static boolean isAllowlistEnabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(), KEY_ALLOWLIST_ENABLED, 0) == 1;
    }

    public static Set<String> getAllowedPackages(Context context) {
        String raw = Settings.System.getString(context.getContentResolver(), KEY_PACKAGE_ALLOWLIST);
        if (TextUtils.isEmpty(raw)) {
            raw = DEFAULT_PACKAGES;
        }
        Set<String> out = new HashSet<>();
        for (String part : raw.split("[,\\s]+")) {
            String pkg = part.trim().toLowerCase(Locale.US);
            if (!pkg.isEmpty()) {
                out.add(pkg);
            }
        }
        return out;
    }

    public static boolean isAllowed(Context context, String packageName, String sourceType) {
        if (InboxSettings.SOURCE_SMS.equals(sourceType)) {
            return true;
        }
        if (InboxSettings.SOURCE_CALL.equals(sourceType)) {
            return InboxSettings.ingestCalls(context);
        }
        if (isNoisePackage(packageName)) {
            return false;
        }
        if (!isAllowlistEnabled(context)) {
            return true;
        }
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        return getAllowedPackages(context).contains(packageName.toLowerCase(Locale.US));
    }

    /** System / ROM noise — never summarize even when allowlist is off. */
    public static boolean isNoisePackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return true;
        }
        String pkg = packageName.toLowerCase(Locale.US);
        if (InboxSettings.PACKAGE_NAME.equals(pkg)) {
            return true;
        }
        switch (pkg) {
            case "android":
            case "com.android.systemui":
            case "com.android.settings":
            case "com.android.server.telecom":
            case "com.android.vending":
                return true;
            default:
                return pkg.startsWith("com.android.internal");
        }
    }

    public static String formatDefaultList() {
        return DEFAULT_PACKAGES.replace(',', '\n');
    }
}
