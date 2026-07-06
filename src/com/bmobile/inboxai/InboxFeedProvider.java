/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class InboxFeedProvider extends ContentProvider {

    public static final String AUTHORITY = "com.bmobile.inboxai.feed";
    public static final Uri FEED_URI = Uri.parse("content://" + AUTHORITY + "/messages");

    private static final String[] COLUMNS = {
            "id",
            "source_type",
            "sender",
            "title",
            "summary",
            "timestamp",
            "saved",
            "display_line",
    };

    private static final String[] COLUMNS_WITH_RAW = {
            "id",
            "source_type",
            "sender",
            "title",
            "raw_body",
            "summary",
            "timestamp",
            "saved",
            "display_line",
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        if (getContext() == null) {
            return null;
        }
        boolean savedOnly = "1".equals(uri.getQueryParameter("saved"));
        int limit = 20;
        String limitParam = uri.getQueryParameter("limit");
        if (!TextUtils.isEmpty(limitParam)) {
            try {
                limit = Integer.parseInt(limitParam);
            } catch (NumberFormatException ignored) {
            }
        }
        String packageFilter = uri.getQueryParameter("package");
        boolean includeRaw = "1".equals(uri.getQueryParameter("include_raw"))
                || InboxSettings.diagnostics(getContext());
        MessageStore store = new MessageStore(getContext());
        List<MessageRecord> records;
        if (!TextUtils.isEmpty(packageFilter)) {
            records = new ArrayList<>();
            MessageRecord match = store.findLatestByPackage(packageFilter,
                    java.util.concurrent.TimeUnit.HOURS.toMillis(6));
            if (match != null) {
                records.add(match);
            }
        } else {
            records = store.queryRecent(limit, savedOnly);
        }
        String[] columns = includeRaw ? COLUMNS_WITH_RAW : COLUMNS;
        MatrixCursor cursor = new MatrixCursor(columns);
        DateFormat fmt = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault());
        for (MessageRecord record : records) {
            String line = fmt.format(new Date(record.timestamp)) + " · " + record.summary;
            if (record.saved) {
                line = "★ " + line;
            }
            if (includeRaw) {
                cursor.addRow(new Object[] {
                        record.id,
                        record.sourceType,
                        record.sender,
                        record.title,
                        record.rawBody,
                        record.summary,
                        record.timestamp,
                        record.saved ? 1 : 0,
                        line,
                });
            } else {
                cursor.addRow(new Object[] {
                        record.id,
                        record.sourceType,
                        record.sender,
                        record.title,
                        record.summary,
                        record.timestamp,
                        record.saved ? 1 : 0,
                        line,
                });
            }
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd." + AUTHORITY + ".messages";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
