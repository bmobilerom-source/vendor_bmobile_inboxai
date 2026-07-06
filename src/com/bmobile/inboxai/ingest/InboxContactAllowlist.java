/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class InboxContactAllowlist {

    private static final Pattern DIGITS = Pattern.compile("\\d{7,}");
    private static long sCacheAt;
    private static Set<String> sStarredNames = new HashSet<>();
    private static Set<String> sStarredPhones = new HashSet<>();
    private static final long CACHE_MS = 60_000L;

    private InboxContactAllowlist() {}

    public static boolean contactsOnlyEnabled(Context context) {
        return Settings.System.getInt(context.getContentResolver(),
                InboxSettings.KEY_ALLOWLIST_CONTACTS, 0) == 1;
    }

    public static boolean isAllowed(Context context, String sourceType, String packageName,
            String sender, String title, String body) {
        if (!contactsOnlyEnabled(context)) {
            return true;
        }
        if (InboxSettings.SOURCE_NOTIFICATION.equals(sourceType)) {
            return InboxPackageAllowlist.isAllowed(context, packageName, sourceType);
        }
        return isStarredSender(context, sender, title, body);
    }

    public static boolean isStarredSender(Context context, String sender, String title,
            String body) {
        refreshCache(context);
        String combined = safe(sender) + " " + safe(title) + " " + safe(body);
        String lower = combined.toLowerCase(Locale.US);
        for (String name : sStarredNames) {
            if (!TextUtils.isEmpty(name) && lower.contains(name)) {
                return true;
            }
        }
        java.util.regex.Matcher m = DIGITS.matcher(combined);
        while (m.find()) {
            String digits = m.group();
            for (String phone : sStarredPhones) {
                if (digits.endsWith(phone) || phone.endsWith(digits)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void refreshCache(Context context) {
        long now = System.currentTimeMillis();
        if (now - sCacheAt < CACHE_MS) {
            return;
        }
        sCacheAt = now;
        sStarredNames = new HashSet<>();
        sStarredPhones = new HashSet<>();
        try (Cursor c = context.getContentResolver().query(
                ContactsContract.Contacts.CONTENT_URI,
                new String[] {ContactsContract.Contacts.DISPLAY_NAME},
                ContactsContract.Contacts.STARRED + "=1",
                null, null)) {
            if (c == null) {
                return;
            }
            while (c.moveToNext()) {
                String name = c.getString(0);
                if (!TextUtils.isEmpty(name)) {
                    sStarredNames.add(name.trim().toLowerCase(Locale.US));
                }
            }
        } catch (SecurityException ignored) {
        }
        Uri phones = ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
        try (Cursor c = context.getContentResolver().query(
                phones,
                new String[] {ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.STARRED + "=1",
                null, null)) {
            if (c == null) {
                return;
            }
            while (c.moveToNext()) {
                String num = c.getString(0);
                if (!TextUtils.isEmpty(num)) {
                    sStarredPhones.add(digitsOnly(num));
                }
            }
        } catch (SecurityException ignored) {
        }
    }

    private static String digitsOnly(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isDigit(ch)) {
                out.append(ch);
            }
        }
        return out.toString();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
