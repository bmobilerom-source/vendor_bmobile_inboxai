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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Parent journal rollups, offensive hits, word list, and review reports. */
public final class JournalStore {

    public static final class WordEntry {
        public String word;
        public boolean enabled;
        public int matchMode; // 0 = contains, 1 = whole word
    }

    public static final class AppCount {
        public String packageName;
        public int count;
        public int inCount;
        public int outCount;
        public int hitCount;
    }

    public static final class DayCount {
        public String dayKey;
        public int count;
        public int hitCount;
        public int urgentCount;
    }

    private final MessageDatabaseHelper mHelper;

    public JournalStore(Context context) {
        mHelper = MessageDatabaseHelper.getInstance(context);
    }

    public void ensureDefaultWords() {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE_WORDS,
                null)) {
            if (c.moveToFirst() && c.getInt(0) > 0) {
                return;
            }
        }
        String[] defaults = new String[] {
                "hate", "kill", "stupid", "idiot", "slut", "whore", "bitch", "asshole",
                "fuck", "shit", "damn", "bastard", "retard", "nigger", "faggot"
        };
        db.beginTransaction();
        try {
            for (String word : defaults) {
                ContentValues values = new ContentValues();
                values.put("word", word.toLowerCase(Locale.US));
                values.put("enabled", 1);
                values.put("match_mode", 0);
                db.insertWithOnConflict(MessageDatabaseHelper.TABLE_WORDS, null, values,
                        SQLiteDatabase.CONFLICT_IGNORE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public List<WordEntry> getWords() {
        ensureDefaultWords();
        List<WordEntry> out = new ArrayList<>();
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_WORDS, null, null, null, null, null,
                "word ASC")) {
            while (c.moveToNext()) {
                WordEntry e = new WordEntry();
                e.word = c.getString(c.getColumnIndexOrThrow("word"));
                e.enabled = c.getInt(c.getColumnIndexOrThrow("enabled")) == 1;
                e.matchMode = c.getInt(c.getColumnIndexOrThrow("match_mode"));
                out.add(e);
            }
        }
        return out;
    }

    public List<String> getEnabledWords() {
        List<String> out = new ArrayList<>();
        for (WordEntry e : getWords()) {
            if (e.enabled && !TextUtils.isEmpty(e.word)) {
                out.add(e.word);
            }
        }
        return out;
    }

    public void addWord(String word) {
        if (TextUtils.isEmpty(word)) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put("word", word.trim().toLowerCase(Locale.US));
        values.put("enabled", 1);
        values.put("match_mode", 0);
        mHelper.getWritableDatabase().insertWithOnConflict(
                MessageDatabaseHelper.TABLE_WORDS, null, values,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removeWord(String word) {
        if (TextUtils.isEmpty(word)) {
            return;
        }
        mHelper.getWritableDatabase().delete(MessageDatabaseHelper.TABLE_WORDS, "word = ?",
                new String[] {word.toLowerCase(Locale.US)});
    }

    public void setWordEnabled(String word, boolean enabled) {
        if (TextUtils.isEmpty(word)) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put("enabled", enabled ? 1 : 0);
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE_WORDS, values, "word = ?",
                new String[] {word.toLowerCase(Locale.US)});
    }

    public void recordMessage(MessageRecord record, int hitCount) {
        if (record == null) {
            return;
        }
        String day = dayKey(record.timestamp);
        String pkg = TextUtils.isEmpty(record.packageName) ? "" : record.packageName;
        boolean outgoing = MessageRecord.DIRECTION_OUT.equals(record.direction);
        int urgentInc = record.urgency >= MessageRecord.URGENCY_ACTION ? 1 : 0;
        int hitInc = Math.max(0, hitCount);
        SQLiteDatabase db = mHelper.getWritableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_DAILY,
                new String[] {"in_count", "out_count", "urgent_count", "hit_count"},
                "day_key = ? AND package_name = ?",
                new String[] {day, pkg}, null, null, null, "1")) {
            if (c.moveToFirst()) {
                ContentValues values = new ContentValues();
                values.put("in_count", c.getInt(0) + (outgoing ? 0 : 1));
                values.put("out_count", c.getInt(1) + (outgoing ? 1 : 0));
                values.put("urgent_count", c.getInt(2) + urgentInc);
                values.put("hit_count", c.getInt(3) + hitInc);
                db.update(MessageDatabaseHelper.TABLE_DAILY, values,
                        "day_key = ? AND package_name = ?", new String[] {day, pkg});
            } else {
                ContentValues values = new ContentValues();
                values.put("day_key", day);
                values.put("package_name", pkg);
                values.put("in_count", outgoing ? 0 : 1);
                values.put("out_count", outgoing ? 1 : 0);
                values.put("urgent_count", urgentInc);
                values.put("hit_count", hitInc);
                db.insert(MessageDatabaseHelper.TABLE_DAILY, null, values);
            }
        }
    }

    public long insertHit(OffensiveHit hit) {
        ContentValues values = new ContentValues();
        values.put("timestamp", hit.timestamp);
        values.put("word", hit.word);
        values.put("package_name", hit.packageName);
        values.put("sender", hit.sender);
        values.put("direction", hit.direction);
        values.put("message_id", hit.messageId);
        values.put("snippet", hit.snippet);
        return mHelper.getWritableDatabase().insert(MessageDatabaseHelper.TABLE_HITS, null, values);
    }

    public List<OffensiveHit> queryHits(long sinceMs, int limit) {
        List<OffensiveHit> out = new ArrayList<>();
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_HITS, null,
                "timestamp >= ?", new String[] {Long.toString(sinceMs)},
                null, null, "timestamp DESC", Integer.toString(Math.max(1, limit)))) {
            while (c.moveToNext()) {
                out.add(hitFromCursor(c));
            }
        }
        return out;
    }

    public int countHits(long sinceMs) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE_HITS
                        + " WHERE timestamp >= ?",
                new String[] {Long.toString(sinceMs)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public List<DayCount> queryDayCounts(long sinceMs, long untilMs) {
        Map<String, DayCount> map = new LinkedHashMap<>();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(sinceMs);
        truncateDay(cal);
        while (cal.getTimeInMillis() < untilMs) {
            String key = dayKey(cal.getTimeInMillis());
            DayCount dc = new DayCount();
            dc.dayKey = key;
            map.put(key, dc);
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT day_key, SUM(in_count + out_count), SUM(hit_count), SUM(urgent_count)"
                        + " FROM " + MessageDatabaseHelper.TABLE_DAILY
                        + " WHERE day_key >= ? AND day_key <= ?"
                        + " GROUP BY day_key ORDER BY day_key ASC",
                new String[] {dayKey(sinceMs), dayKey(untilMs - 1)})) {
            while (c.moveToNext()) {
                String key = c.getString(0);
                DayCount dc = map.get(key);
                if (dc == null) {
                    dc = new DayCount();
                    dc.dayKey = key;
                    map.put(key, dc);
                }
                dc.count = c.getInt(1);
                dc.hitCount = c.getInt(2);
                dc.urgentCount = c.getInt(3);
            }
        }
        return new ArrayList<>(map.values());
    }

    public List<AppCount> queryTopApps(long sinceMs, int limit) {
        List<AppCount> out = new ArrayList<>();
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT package_name,"
                        + " SUM(in_count) AS cin,"
                        + " SUM(out_count) AS cout,"
                        + " SUM(hit_count) AS chits,"
                        + " SUM(in_count + out_count) AS total FROM "
                        + MessageDatabaseHelper.TABLE_DAILY
                        + " WHERE day_key >= ? GROUP BY package_name"
                        + " ORDER BY total DESC LIMIT ?",
                new String[] {dayKey(sinceMs), Integer.toString(Math.max(1, limit))})) {
            while (c.moveToNext()) {
                AppCount a = new AppCount();
                a.packageName = c.getString(0);
                a.inCount = c.isNull(1) ? 0 : c.getInt(1);
                a.outCount = c.isNull(2) ? 0 : c.getInt(2);
                a.hitCount = c.isNull(3) ? 0 : c.getInt(3);
                a.count = c.isNull(4) ? (a.inCount + a.outCount) : c.getInt(4);
                if (!TextUtils.isEmpty(a.packageName) && a.count > 0) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    public int[] countInOut(long sinceMs) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT SUM(in_count), SUM(out_count) FROM " + MessageDatabaseHelper.TABLE_DAILY
                        + " WHERE day_key >= ?",
                new String[] {dayKey(sinceMs)})) {
            if (c.moveToFirst()) {
                return new int[] {c.isNull(0) ? 0 : c.getInt(0), c.isNull(1) ? 0 : c.getInt(1)};
            }
        }
        return new int[] {0, 0};
    }

    public List<AppCount> queryTopContacts(long sinceMs, String direction, int limit) {
        List<AppCount> out = new ArrayList<>();
        SQLiteDatabase db = mHelper.getReadableDatabase();
        String where = "timestamp >= ?";
        List<String> args = new ArrayList<>();
        args.add(Long.toString(sinceMs));
        if (!TextUtils.isEmpty(direction)) {
            where += " AND direction = ?";
            args.add(direction);
        }
        try (Cursor c = db.rawQuery(
                "SELECT CASE WHEN sender IS NOT NULL AND sender != '' THEN sender ELSE title END,"
                        + " COUNT(*) AS total FROM " + MessageDatabaseHelper.TABLE
                        + " WHERE " + where
                        + " GROUP BY 1 ORDER BY total DESC LIMIT ?",
                concat(args.toArray(new String[0]), Integer.toString(Math.max(1, limit))))) {
            while (c.moveToNext()) {
                AppCount a = new AppCount();
                a.packageName = c.getString(0);
                a.count = c.getInt(1);
                if (!TextUtils.isEmpty(a.packageName) && a.count > 0) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    public int countHitsDirection(long sinceMs, String direction) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE_HITS
                        + " WHERE timestamp >= ? AND direction = ?",
                new String[] {Long.toString(sinceMs), direction})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    private static String[] concat(String[] base, String... extra) {
        String[] out = new String[base.length + extra.length];
        System.arraycopy(base, 0, out, 0, base.length);
        System.arraycopy(extra, 0, out, base.length, extra.length);
        return out;
    }

    public int totalMessages(long sinceMs) {
        int fromRollups = 0;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT SUM(in_count + out_count) FROM " + MessageDatabaseHelper.TABLE_DAILY
                        + " WHERE day_key >= ?",
                new String[] {dayKey(sinceMs)})) {
            if (c.moveToFirst()) {
                fromRollups = c.getInt(0);
            }
        }
        if (fromRollups > 0) {
            return fromRollups;
        }
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE + " WHERE timestamp >= ?",
                new String[] {Long.toString(sinceMs)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public int urgentCount(long sinceMs) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT SUM(urgent_count) FROM " + MessageDatabaseHelper.TABLE_DAILY
                        + " WHERE day_key >= ?",
                new String[] {dayKey(sinceMs)})) {
            if (c.moveToFirst() && !c.isNull(0)) {
                return c.getInt(0);
            }
        }
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + MessageDatabaseHelper.TABLE
                        + " WHERE timestamp >= ? AND urgency >= ?",
                new String[] {Long.toString(sinceMs),
                        Integer.toString(MessageRecord.URGENCY_ACTION)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public long insertReport(ReviewReport report) {
        ContentValues values = new ContentValues();
        values.put("kind", report.kind);
        values.put("period_start", report.periodStart);
        values.put("period_end", report.periodEnd);
        values.put("title", report.title);
        values.put("body", report.body);
        values.put("source", report.source);
        values.put("created_at", report.createdAt > 0 ? report.createdAt
                : System.currentTimeMillis());
        values.put("pinned", report.pinned ? 1 : 0);
        return mHelper.getWritableDatabase().insert(MessageDatabaseHelper.TABLE_REPORTS, null,
                values);
    }

    public List<ReviewReport> queryReports(int limit) {
        List<ReviewReport> out = new ArrayList<>();
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_REPORTS, null, null, null, null, null,
                "pinned DESC, created_at DESC", Integer.toString(Math.max(1, limit)))) {
            while (c.moveToNext()) {
                out.add(reportFromCursor(c));
            }
        }
        return out;
    }

    public ReviewReport getReport(long id) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_REPORTS, null, "id = ?",
                new String[] {Long.toString(id)}, null, null, null, "1")) {
            if (c.moveToFirst()) {
                return reportFromCursor(c);
            }
        }
        return null;
    }

    public ReviewReport latestReport(String kind) {
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE_REPORTS, null, "kind = ?",
                new String[] {kind}, null, null, "created_at DESC", "1")) {
            if (c.moveToFirst()) {
                return reportFromCursor(c);
            }
        }
        return null;
    }

    public void setReportPinned(long id, boolean pinned) {
        ContentValues values = new ContentValues();
        values.put("pinned", pinned ? 1 : 0);
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE_REPORTS, values, "id = ?",
                new String[] {Long.toString(id)});
    }

    public void eraseAll() {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.delete(MessageDatabaseHelper.TABLE_DAILY, null, null);
        db.delete(MessageDatabaseHelper.TABLE_HITS, null, null);
        db.delete(MessageDatabaseHelper.TABLE_REPORTS, null, null);
        // Keep custom word list (parent configuration, not message content).
    }

    /** Wipe stored hit snippets when the parent turns snippets off. */
    public void clearAllSnippets() {
        ContentValues values = new ContentValues();
        values.put("snippet", "");
        mHelper.getWritableDatabase().update(MessageDatabaseHelper.TABLE_HITS, values, null, null);
    }

    public void purgeOld(int retentionDays) {
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);
        String dayCutoff = dayKey(cutoff);
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.delete(MessageDatabaseHelper.TABLE_DAILY, "day_key < ?", new String[] {dayCutoff});
        db.delete(MessageDatabaseHelper.TABLE_HITS, "timestamp < ?",
                new String[] {Long.toString(cutoff)});
        // Keep pinned reports; purge old unpinned.
        db.delete(MessageDatabaseHelper.TABLE_REPORTS, "pinned = 0 AND created_at < ?",
                new String[] {Long.toString(cutoff)});
    }

    public static String dayKey(long timestampMs) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(timestampMs));
    }

    public static String shortDayLabel(String dayKey) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayKey);
            if (d != null) {
                return new SimpleDateFormat("EEE", Locale.getDefault()).format(d);
            }
        } catch (Exception ignored) {
        }
        return dayKey;
    }

    private static void truncateDay(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    private static OffensiveHit hitFromCursor(Cursor c) {
        OffensiveHit hit = new OffensiveHit();
        hit.id = c.getLong(c.getColumnIndexOrThrow("id"));
        hit.timestamp = c.getLong(c.getColumnIndexOrThrow("timestamp"));
        hit.word = c.getString(c.getColumnIndexOrThrow("word"));
        hit.packageName = c.getString(c.getColumnIndexOrThrow("package_name"));
        hit.sender = c.getString(c.getColumnIndexOrThrow("sender"));
        hit.direction = c.getString(c.getColumnIndexOrThrow("direction"));
        hit.messageId = c.getLong(c.getColumnIndexOrThrow("message_id"));
        hit.snippet = c.getString(c.getColumnIndexOrThrow("snippet"));
        return hit;
    }

    private static ReviewReport reportFromCursor(Cursor c) {
        ReviewReport r = new ReviewReport();
        r.id = c.getLong(c.getColumnIndexOrThrow("id"));
        r.kind = c.getString(c.getColumnIndexOrThrow("kind"));
        r.periodStart = c.getLong(c.getColumnIndexOrThrow("period_start"));
        r.periodEnd = c.getLong(c.getColumnIndexOrThrow("period_end"));
        r.title = c.getString(c.getColumnIndexOrThrow("title"));
        r.body = c.getString(c.getColumnIndexOrThrow("body"));
        r.source = c.getString(c.getColumnIndexOrThrow("source"));
        r.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        r.pinned = c.getInt(c.getColumnIndexOrThrow("pinned")) == 1;
        return r;
    }
}
