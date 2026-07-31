/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.security.InboxAccessGuard;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class InboxFeedProvider extends ContentProvider {

    public static final String AUTHORITY = "com.bmobile.inboxai.feed";
    public static final Uri FEED_URI = Uri.parse("content://" + AUTHORITY + "/messages");

    private static final String[] COLUMNS = {
            "id", "source_type", "sender", "title", "summary", "timestamp", "saved",
            "urgency", "thread_key", "call_count", "handled", "source_label", "display_line",
    };

    private static final String[] COLUMNS_WITH_RAW = {
            "id", "source_type", "sender", "title", "raw_body", "summary", "timestamp", "saved",
            "urgency", "thread_key", "call_count", "handled", "source_label", "display_line",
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
        if (!InboxAccessGuard.allowFeedAccess(getContext())) {
            return new MatrixCursor(COLUMNS);
        }
        boolean savedOnly = "1".equals(uri.getQueryParameter("saved"));
        boolean grouped = "1".equals(uri.getQueryParameter("group"));
        int limit = 20;
        String limitParam = uri.getQueryParameter("limit");
        if (!TextUtils.isEmpty(limitParam)) {
            try {
                limit = Integer.parseInt(limitParam);
            } catch (NumberFormatException ignored) {
            }
        }
        String packageFilter = uri.getQueryParameter("package");
        boolean includeRaw = ("1".equals(uri.getQueryParameter("include_raw"))
                || InboxSettings.diagnostics(getContext()))
                && InboxAccessGuard.allowDebugAccess(getContext());
        MessageStore store = new MessageStore(getContext());
        MessageStore.FeedQuery query = new MessageStore.FeedQuery();
        query.limit = limit;
        query.savedOnly = savedOnly;
        query.queryText = uri.getQueryParameter("q");
        query.sourceType = uri.getQueryParameter("source");
        query.senderLike = uri.getQueryParameter("sender");
        String urgencyMin = uri.getQueryParameter("urgency_min");
        if (!TextUtils.isEmpty(urgencyMin)) {
            try {
                query.urgencyMin = Integer.parseInt(urgencyMin);
            } catch (NumberFormatException ignored) {
            }
        }
        String since = uri.getQueryParameter("since");
        if (!TextUtils.isEmpty(since)) {
            try {
                query.sinceMs = Long.parseLong(since);
            } catch (NumberFormatException ignored) {
            }
        } else if ("1".equals(uri.getQueryParameter("week"))) {
            query.sinceMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7);
        }
        List<MessageRecord> records = new ArrayList<>();
        if (!TextUtils.isEmpty(packageFilter)) {
            MessageRecord match = store.findLatestByPackage(packageFilter,
                    TimeUnit.HOURS.toMillis(6));
            if (match != null) {
                records.add(match);
            }
        } else if (grouped) {
            for (MessageStore.ThreadRollup rollup : store.queryGrouped(query)) {
                records.add(rollup.latest);
                rollup.latest.summary = rollup.combinedSummary;
            }
        } else {
            records = store.queryFeed(query);
        }
        String[] columns = includeRaw ? COLUMNS_WITH_RAW : COLUMNS;
        MatrixCursor cursor = new MatrixCursor(columns);
        DateFormat fmt = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault());
        for (MessageRecord record : records) {
            addRow(cursor, record, fmt, includeRaw);
        }
        return cursor;
    }

    private static void addRow(MatrixCursor cursor, MessageRecord record, DateFormat fmt,
            boolean includeRaw) {
        String chip = InboxSourceLabel.chipLabel(record);
        String line = fmt.format(new Date(record.timestamp)) + " · " + chip + " · "
                + record.summary;
        if (record.saved) {
            line = "★ " + line;
        }
        if (record.urgency >= MessageRecord.URGENCY_URGENT) {
            line = "!! " + line;
        }
        if (includeRaw) {
            cursor.addRow(new Object[] {
                    record.id, record.sourceType, record.sender, record.title, record.rawBody,
                    record.summary, record.timestamp, record.saved ? 1 : 0, record.urgency,
                    record.threadKey, record.callCount, record.handled ? 1 : 0, chip, line,
            });
        } else {
            cursor.addRow(new Object[] {
                    record.id, record.sourceType, record.sender, record.title, record.summary,
                    record.timestamp, record.saved ? 1 : 0, record.urgency, record.threadKey,
                    record.callCount, record.handled ? 1 : 0, chip, line,
            });
        }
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

    @Override
    public android.os.Bundle call(String method, String arg, android.os.Bundle extras) {
        if (!"message_action".equals(method) || getContext() == null || extras == null) {
            return null;
        }
        if (!InboxAccessGuard.allowFeedAccess(getContext())) {
            return null;
        }
        long id = extras.getLong("id", -1L);
        String action = extras.getString("action");
        if (id < 0 || TextUtils.isEmpty(action)) {
            return null;
        }
        MessageRecord record = new MessageStore(getContext()).getById(id);
        if (record == null) {
            return null;
        }
        Context context = getContext();
        switch (action) {
            case "open":
                InboxMessageActions.openSource(context, record);
                break;
            case "remind":
                InboxMessageActions.remindInOneHour(context, record);
                break;
            case "done":
                InboxMessageActions.markHandled(context, record);
                break;
            case "save":
                InboxMessageActions.toggleSaved(context, record);
                break;
            case "show":
                InboxMessageActions.showOverlayAgain(context, record);
                break;
            case "snooze_15m":
                InboxMessageActions.snooze(context, record,
                        java.util.concurrent.TimeUnit.MINUTES.toMillis(15));
                break;
            case "snooze_1h":
                InboxMessageActions.snooze(context, record,
                        java.util.concurrent.TimeUnit.HOURS.toMillis(1));
                break;
            case "snooze_tonight":
                InboxMessageActions.snoozeTonight(context, record);
                break;
            default:
                return null;
        }
        android.os.Bundle result = new android.os.Bundle();
        result.putBoolean("ok", true);
        return result;
    }
}
