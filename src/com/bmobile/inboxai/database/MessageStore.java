/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class MessageStore {

    public static final class FeedQuery {
        public int limit = 20;
        public boolean savedOnly;
        public String queryText;
        public String sourceType;
        public int urgencyMin = -1;
        public long sinceMs;
        public String senderLike;
        public boolean hideHandled = true;
        public boolean hideSnoozed = true;
    }

    public static final class ThreadRollup {
        public MessageRecord latest;
        public int count;
        public String combinedSummary;
    }

    private final MessageDatabaseHelper mHelper;

    public MessageStore(Context context) {
        mHelper = MessageDatabaseHelper.getInstance(context);
    }

    public long insert(MessageRecord record) {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        ContentValues values = toValues(record);
        return db.insert(MessageDatabaseHelper.TABLE, null, values);
    }

    public boolean hasRecentDuplicate(String sourceKey, String contentHash, long windowMs) {
        long cutoff = System.currentTimeMillis() - windowMs;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE,
                new String[] {"id"},
                "source_key = ? AND content_hash = ? AND timestamp >= ?",
                new String[] {sourceKey, contentHash, Long.toString(cutoff)},
                null, null, null, "1")) {
            return c.moveToFirst();
        }
    }

    public List<MessageRecord> queryRecent(int limit, boolean savedOnly) {
        FeedQuery q = new FeedQuery();
        q.limit = limit;
        q.savedOnly = savedOnly;
        return queryFeed(q);
    }

    public List<MessageRecord> queryFeed(FeedQuery query) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        StringBuilder selection = new StringBuilder("1=1");
        List<String> args = new ArrayList<>();
        if (query.savedOnly) {
            selection.append(" AND saved = 1");
        }
        if (query.hideHandled) {
            selection.append(" AND handled = 0");
        }
        if (query.hideSnoozed) {
            selection.append(" AND snoozed_until <= ?");
            args.add(Long.toString(System.currentTimeMillis()));
        }
        if (query.sinceMs > 0) {
            selection.append(" AND timestamp >= ?");
            args.add(Long.toString(query.sinceMs));
        }
        if (!TextUtils.isEmpty(query.sourceType)) {
            selection.append(" AND source_type = ?");
            args.add(query.sourceType);
        }
        if (query.urgencyMin >= 0) {
            selection.append(" AND urgency >= ?");
            args.add(Integer.toString(query.urgencyMin));
        }
        if (!TextUtils.isEmpty(query.senderLike)) {
            selection.append(" AND (sender LIKE ? OR title LIKE ?)");
            String like = "%" + query.senderLike + "%";
            args.add(like);
            args.add(like);
        }
        if (!TextUtils.isEmpty(query.queryText)) {
            selection.append(" AND (summary LIKE ? OR sender LIKE ? OR title LIKE ?"
                    + " OR raw_body LIKE ?)");
            String like = "%" + query.queryText + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        List<MessageRecord> out = new ArrayList<>();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                selection.toString(), args.toArray(new String[0]),
                null, null, "timestamp DESC", Integer.toString(query.limit))) {
            while (c.moveToNext()) {
                out.add(fromCursor(c));
            }
        }
        return out;
    }

    public List<ThreadRollup> queryGrouped(FeedQuery query) {
        List<MessageRecord> rows = queryFeed(query);
        Map<String, ThreadRollup> map = new LinkedHashMap<>();
        for (MessageRecord record : rows) {
            String key = TextUtils.isEmpty(record.threadKey) ? Long.toString(record.id)
                    : record.threadKey;
            ThreadRollup rollup = map.get(key);
            if (rollup == null) {
                rollup = new ThreadRollup();
                rollup.latest = record;
                rollup.count = 1;
                rollup.combinedSummary = record.summary;
                map.put(key, rollup);
            } else {
                rollup.count++;
            }
        }
        for (ThreadRollup rollup : map.values()) {
            if (rollup.count > 1) {
                String who = !TextUtils.isEmpty(rollup.latest.sender) ? rollup.latest.sender
                        : rollup.latest.title;
                rollup.combinedSummary = who + " (" + rollup.count + "): " + rollup.latest.summary;
            }
        }
        return new ArrayList<>(map.values());
    }

    /** Recent diary lines for morning/evening digest rollups. */
    public List<MessageRecord> queryDigestRecords(long sinceMs, int limit) {
        FeedQuery q = new FeedQuery();
        q.sinceMs = sinceMs;
        q.limit = limit;
        q.hideHandled = true;
        q.hideSnoozed = true;
        return queryFeed(q);
    }

    public List<MessageRecord> queryByThread(String threadKey, long sinceMs) {
        if (TextUtils.isEmpty(threadKey)) {
            return new ArrayList<>();
        }
        FeedQuery q = new FeedQuery();
        q.limit = 10;
        q.sinceMs = sinceMs;
        q.hideHandled = false;
        q.hideSnoozed = false;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        List<MessageRecord> out = new ArrayList<>();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "thread_key = ? AND timestamp >= ?",
                new String[] {threadKey, Long.toString(sinceMs)},
                null, null, "timestamp DESC", "10")) {
            while (c.moveToNext()) {
                out.add(fromCursor(c));
            }
        }
        return out;
    }

    public int[] countDigestBuckets(long sinceMs) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        int action = 0;
        int calls = 0;
        int low = 0;
        String base = "timestamp >= ? AND handled = 0 AND snoozed_until <= ?";
        String[] args = new String[] {Long.toString(sinceMs),
                Long.toString(System.currentTimeMillis())};
        action = countWhere(db, base + " AND urgency >= ? AND source_type != ?",
                concat(args, Integer.toString(MessageRecord.URGENCY_ACTION),
                        InboxSettings.SOURCE_CALL));
        calls = countWhere(db, base + " AND source_type = ?",
                concat(args, InboxSettings.SOURCE_CALL));
        low = countWhere(db, base + " AND urgency = ?",
                concat(args, Integer.toString(MessageRecord.URGENCY_LOW)));
        return new int[] {action, calls, low};
    }

    private static int countWhere(SQLiteDatabase db, String where, String[] args) {
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE
                + " WHERE " + where, args)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    private static String[] concat(String[] base, String... extra) {
        String[] out = new String[base.length + extra.length];
        System.arraycopy(base, 0, out, 0, base.length);
        System.arraycopy(extra, 0, out, base.length, extra.length);
        return out;
    }

    public MessageRecord findLatestByPackage(String packageName, long maxAgeMs) {
        if (packageName == null || packageName.isEmpty()) {
            return null;
        }
        long cutoff = System.currentTimeMillis() - maxAgeMs;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "package_name = ? AND timestamp >= ? AND summary IS NOT NULL AND summary != ''"
                        + " AND handled = 0",
                new String[] {packageName, Long.toString(cutoff)},
                null, null, "timestamp DESC", "1")) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public MessageRecord findBySourceKey(String sourceKey, long maxAgeMs) {
        if (sourceKey == null || sourceKey.isEmpty()) {
            return null;
        }
        long cutoff = System.currentTimeMillis() - maxAgeMs;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "source_key = ? AND timestamp >= ?",
                new String[] {sourceKey, Long.toString(cutoff)},
                null, null, "timestamp DESC", "1")) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public MessageRecord findLatestUrgentForAod(long maxAgeMs) {
        long cutoff = System.currentTimeMillis() - maxAgeMs;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "timestamp >= ? AND urgency >= ? AND handled = 0 AND snoozed_until <= ?",
                new String[] {Long.toString(cutoff),
                        Integer.toString(MessageRecord.URGENCY_ACTION),
                        Long.toString(System.currentTimeMillis())},
                null, null, "urgency DESC, timestamp DESC", "1")) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    /** Unhandled items that need a reply or action, newest/highest urgency first. */
    public List<MessageRecord> queryUnhandledAction(int limit, long sinceMs) {
        int capped = Math.max(1, Math.min(limit, 20));
        long since = sinceMs > 0 ? sinceMs : 0L;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        List<MessageRecord> out = new ArrayList<>();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "timestamp >= ? AND urgency >= ? AND handled = 0 AND snoozed_until <= ?",
                new String[] {
                        Long.toString(since),
                        Integer.toString(MessageRecord.URGENCY_ACTION),
                        Long.toString(System.currentTimeMillis())
                },
                null, null, "urgency DESC, timestamp DESC", Integer.toString(capped))) {
            while (c.moveToNext()) {
                out.add(fromCursor(c));
            }
        }
        return out;
    }

    public int countToday() {
        long start = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1);
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE + " WHERE timestamp >= ?",
                new String[] {Long.toString(start)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public MessageRecord getById(long id) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null, "id = ?",
                new String[] {Long.toString(id)}, null, null, null, "1")) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public void setSaved(long id, boolean saved) {
        ContentValues values = new ContentValues();
        values.put("saved", saved ? 1 : 0);
        values.put("saved_at", saved ? System.currentTimeMillis() : 0);
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE, values,
                "id = ?", new String[] {Long.toString(id)});
    }

    public void setHandled(long id, boolean handled) {
        ContentValues values = new ContentValues();
        values.put("handled", handled ? 1 : 0);
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE, values,
                "id = ?", new String[] {Long.toString(id)});
    }

    public void setSnoozedUntil(long id, long untilMs) {
        ContentValues values = new ContentValues();
        values.put("snoozed_until", untilMs);
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE, values,
                "id = ?", new String[] {Long.toString(id)});
    }

    public void eraseAll() {
        mHelper.getWritableDatabase().delete(MessageDatabaseHelper.TABLE, null, null);
    }

    /** Drop rows for packages that must never appear in the feed (e.g. SafeAlert noise). */
    public int deleteByPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return 0;
        }
        return mHelper.getWritableDatabase().delete(MessageDatabaseHelper.TABLE,
                "package_name = ?", new String[] {packageName});
    }

    public void purgeOldUnsaved(int retentionDays) {
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);
        mHelper.getWritableDatabase().delete(MessageDatabaseHelper.TABLE,
                "saved = 0 AND timestamp < ?", new String[] {Long.toString(cutoff)});
    }

    private static ContentValues toValues(MessageRecord record) {
        ContentValues values = new ContentValues();
        values.put("source_type", record.sourceType);
        values.put("package_name", record.packageName);
        values.put("sender", record.sender);
        values.put("title", record.title);
        values.put("raw_body", record.rawBody);
        values.put("summary", record.summary);
        values.put("timestamp", record.timestamp);
        values.put("source_key", record.sourceKey);
        values.put("content_hash", record.contentHash);
        values.put("saved", record.saved ? 1 : 0);
        values.put("saved_at", record.savedAt);
        values.put("urgency", record.urgency);
        values.put("thread_key", record.threadKey);
        values.put("notification_key", record.notificationKey);
        values.put("handled", record.handled ? 1 : 0);
        values.put("snoozed_until", record.snoozedUntil);
        values.put("call_count", record.callCount);
        values.put("direction", TextUtils.isEmpty(record.direction)
                ? MessageRecord.DIRECTION_IN : record.direction);
        return values;
    }

    private static MessageRecord fromCursor(Cursor c) {
        MessageRecord record = new MessageRecord();
        record.id = c.getLong(c.getColumnIndexOrThrow("id"));
        record.sourceType = c.getString(c.getColumnIndexOrThrow("source_type"));
        record.packageName = c.getString(c.getColumnIndexOrThrow("package_name"));
        record.sender = c.getString(c.getColumnIndexOrThrow("sender"));
        record.title = c.getString(c.getColumnIndexOrThrow("title"));
        record.rawBody = c.getString(c.getColumnIndexOrThrow("raw_body"));
        record.summary = c.getString(c.getColumnIndexOrThrow("summary"));
        record.timestamp = c.getLong(c.getColumnIndexOrThrow("timestamp"));
        record.sourceKey = c.getString(c.getColumnIndexOrThrow("source_key"));
        record.contentHash = c.getString(c.getColumnIndexOrThrow("content_hash"));
        record.saved = c.getInt(c.getColumnIndexOrThrow("saved")) == 1;
        record.savedAt = c.getLong(c.getColumnIndexOrThrow("saved_at"));
        record.urgency = columnInt(c, "urgency", MessageRecord.URGENCY_NORMAL);
        record.threadKey = columnString(c, "thread_key");
        record.notificationKey = columnString(c, "notification_key");
        record.handled = columnInt(c, "handled", 0) == 1;
        record.snoozedUntil = columnLong(c, "snoozed_until", 0L);
        record.callCount = columnInt(c, "call_count", 0);
        String dir = columnString(c, "direction");
        record.direction = TextUtils.isEmpty(dir) ? MessageRecord.DIRECTION_IN : dir;
        return record;
    }

    private static int columnInt(Cursor c, String name, int fallback) {
        int idx = c.getColumnIndex(name);
        return idx >= 0 ? c.getInt(idx) : fallback;
    }

    private static long columnLong(Cursor c, String name, long fallback) {
        int idx = c.getColumnIndex(name);
        return idx >= 0 ? c.getLong(idx) : fallback;
    }

    private static String columnString(Cursor c, String name) {
        int idx = c.getColumnIndex(name);
        return idx >= 0 ? c.getString(idx) : null;
    }
}
