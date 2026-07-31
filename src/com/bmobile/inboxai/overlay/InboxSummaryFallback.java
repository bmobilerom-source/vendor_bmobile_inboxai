/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;

/** Bottom toast when overlay windows are blocked (Settings, etc.). */
public final class InboxSummaryFallback {

    private InboxSummaryFallback() {}

    public static void showToastSummary(Context context, MessageRecord record) {
        if (record == null) {
            return;
        }
        String text = !TextUtils.isEmpty(record.summary) ? record.summary
                : !TextUtils.isEmpty(record.title) ? record.title : null;
        if (TextUtils.isEmpty(text)) {
            return;
        }
        Context app = context.getApplicationContext();
        app.getMainExecutor().execute(() ->
                Toast.makeText(app, text, Toast.LENGTH_LONG).show());
    }
}
