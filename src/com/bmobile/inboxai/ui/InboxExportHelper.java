/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.text.TextUtils;
import android.widget.Toast;

import com.bmobile.inboxai.R;

/** Offline export of starred summaries to clipboard. */
public final class InboxExportHelper {

    private static final Uri SAVED_FEED =
            Uri.parse("content://com.bmobile.inboxai.feed/messages?saved=1&limit=200");

    private InboxExportHelper() {}

    public static boolean exportSaved(Context context) {
        StringBuilder out = new StringBuilder();
        try (Cursor c = context.getContentResolver().query(SAVED_FEED, null, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    if (out.length() > 0) {
                        out.append("\n\n---\n\n");
                    }
                    String summary = c.getString(c.getColumnIndexOrThrow("summary"));
                    String sender = c.getString(c.getColumnIndexOrThrow("sender"));
                    String title = c.getString(c.getColumnIndexOrThrow("title"));
                    if (!TextUtils.isEmpty(sender)) {
                        out.append(sender).append('\n');
                    } else if (!TextUtils.isEmpty(title)) {
                        out.append(title).append('\n');
                    }
                    out.append(summary);
                }
            }
        } catch (Exception e) {
            Toast.makeText(context, R.string.inbox_ai_export_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        if (out.length() == 0) {
            Toast.makeText(context, R.string.inbox_ai_export_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        ClipboardManager cm = context.getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Inbox AI saved", out.toString()));
        }
        Toast.makeText(context, R.string.inbox_ai_export_done, Toast.LENGTH_SHORT).show();
        return true;
    }
}
