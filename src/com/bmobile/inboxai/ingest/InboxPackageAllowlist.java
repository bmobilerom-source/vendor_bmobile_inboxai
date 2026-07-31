/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.InboxSystemSettings;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Package filter for notification ingest — SMS and calls bypass when enabled. */
public final class InboxPackageAllowlist {

    public static final String KEY_ALLOWLIST_ENABLED = "bmobile_inboxai_allowlist_enabled";
    public static final String KEY_PACKAGE_ALLOWLIST = "bmobile_inboxai_package_allowlist";

    private static final String PREFS = "inbox_package_allowlist";

    /** Default when allowlist is on and list is empty — SMS + major messengers/social. */
    public static final String DEFAULT_PACKAGES =
            "org.fossify.messages,"
                    + "dev.octoshrimpy.quik.fdroid,"
                    + "dev.octoshrimpy.quik,"
                    + "com.android.messaging,"
                    + "com.android.mms,"
                    + "com.google.android.apps.messaging,"
                    + "com.android.apps.messaging,"
                    + "com.whatsapp,"
                    + "com.whatsapp.w4b,"
                    + "com.android.dialer,"
                    + "com.google.android.dialer,"
                    + "com.android.email,"
                    + "com.google.android.gm,"
                    + "org.telegram.messenger,"
                    + "org.telegram.messenger.web,"
                    + "org.thunderdog.challegram,"
                    + "org.thoughtcrime.securesms,"
                    + "com.discord,"
                    + "com.snapchat.android,"
                    + "com.facebook.orca,"
                    + "com.facebook.mlite,"
                    + "com.facebook.katana,"
                    + "com.instagram.android,"
                    + "com.instagram.barcelona,"
                    + "com.twitter.android,"
                    + "com.zhiliaoapp.musically,"
                    + "com.ss.android.ugc.trill,"
                    + "com.reddit.frontpage,"
                    + "com.viber.voip,"
                    + "com.skype.raider,"
                    + "com.microsoft.teams,"
                    + "com.google.android.apps.dynamite,"
                    + "com.google.android.apps.messaging,"
                    + "com.tencent.mm,"
                    + "jp.naver.line.android,"
                    + "com.imo.android.imoim,"
                    + "com.kakao.talk,"
                    + "com.pinterest,"
                    + "com.linkedin.android";

    private InboxPackageAllowlist() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isAllowlistEnabled(Context context) {
        SharedPreferences p = prefs(context);
        if (p.contains(KEY_ALLOWLIST_ENABLED)) {
            return p.getInt(KEY_ALLOWLIST_ENABLED, 1) == 1;
        }
        return Settings.System.getInt(context.getContentResolver(), KEY_ALLOWLIST_ENABLED, 1) == 1;
    }

    public static Set<String> getAllowedPackages(Context context) {
        SharedPreferences p = prefs(context);
        String raw = null;
        if (p.contains(KEY_PACKAGE_ALLOWLIST)) {
            raw = p.getString(KEY_PACKAGE_ALLOWLIST, null);
        }
        if (TextUtils.isEmpty(raw)) {
            raw = Settings.System.getString(context.getContentResolver(), KEY_PACKAGE_ALLOWLIST);
        }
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

    /** Packages we may hide from the shade after showing a summary overlay. */
    public static boolean isMessagingPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        if (InboxSettings.SOURCE_SMS.equals(packageName) || "sms".equals(packageName)) {
            return true;
        }
        return getDefaultMessagingPackages().contains(packageName.toLowerCase(Locale.US));
    }

    private static Set<String> getDefaultMessagingPackages() {
        Set<String> out = new HashSet<>();
        for (String part : DEFAULT_PACKAGES.split("[,\\s]+")) {
            String pkg = part.trim().toLowerCase(Locale.US);
            if (!pkg.isEmpty()) {
                out.add(pkg);
            }
        }
        return out;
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
            case "com.android.packageinstaller":
            case "com.google.android.packageinstaller":
            case "com.android.providers.downloads":
            case "com.android.providers.downloads.ui":
            case "com.google.android.apps.nbu.files":
            case "com.android.documentsui":
            case "com.google.android.documentsui":
            case "com.android.chrome":
            case "com.chrome.beta":
            case "com.android.browser":
            case "org.mozilla.firefox":
            // ROM siblings — never treat as messaging (SafeAlert FGS / Study Helper overlay).
            case "com.bmobile.safealert":
            case "com.bmobile.tutor":
            case "com.bmobile.photocheck":
                return true;
            default:
                if (pkg.contains("download")) {
                    return true;
                }
                return pkg.startsWith("com.android.internal");
        }
    }

    public static String formatDefaultList() {
        return DEFAULT_PACKAGES.replace(',', '\n');
    }

    public static void setAllowlistEnabled(Context context, boolean enabled) {
        prefs(context).edit().putInt(KEY_ALLOWLIST_ENABLED, enabled ? 1 : 0).commit();
        InboxSystemSettings.putInt(context, KEY_ALLOWLIST_ENABLED, enabled ? 1 : 0);
    }

    public static void setAllowedPackages(Context context, Set<String> packages) {
        TreeSet<String> sorted = new TreeSet<>();
        if (packages != null) {
            for (String pkg : packages) {
                if (!TextUtils.isEmpty(pkg)) {
                    sorted.add(pkg.trim().toLowerCase(Locale.US));
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String pkg : sorted) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(pkg);
        }
        String value = sb.toString();
        prefs(context).edit().putString(KEY_PACKAGE_ALLOWLIST, value).commit();
        InboxSystemSettings.putString(context, KEY_PACKAGE_ALLOWLIST, value);
    }

    public static void togglePackage(Context context, String packageName, boolean allowed) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        Set<String> set = getAllowedPackages(context);
        String pkg = packageName.toLowerCase(Locale.US);
        if (allowed) {
            set.add(pkg);
        } else {
            set.remove(pkg);
        }
        setAllowedPackages(context, set);
        if (!isAllowlistEnabled(context)) {
            setAllowlistEnabled(context, true);
        }
    }
}
