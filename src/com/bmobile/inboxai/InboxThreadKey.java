/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.text.TextUtils;

import java.util.Locale;

public final class InboxThreadKey {

    private InboxThreadKey() {}

    public static String forMessage(String packageName, String sender, String title) {
        String who = normalizeWho(sender, title);
        String pkg = TextUtils.isEmpty(packageName) ? "unknown" : packageName.toLowerCase(Locale.US);
        return pkg + ":" + who;
    }

    private static String normalizeWho(String sender, String title) {
        String who = !TextUtils.isEmpty(sender) ? sender : title;
        if (TextUtils.isEmpty(who)) {
            return "unknown";
        }
        return who.trim().toLowerCase(Locale.US).replaceAll("\\s+", " ");
    }
}
