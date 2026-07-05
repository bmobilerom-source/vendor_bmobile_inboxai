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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class MessageStore {

    private final MessageDatabaseHelper mHelper;

    public MessageStore(Context context) {
        mHelper = new MessageDatabaseHelper(context.getApplicationContext());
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
        SQLiteDatabase db = mHelper.getReadableDatabase();
        String selection = savedOnly ? "saved = 1" : null;
        List<MessageRecord> out = new ArrayList<>();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null, selection, null, null, null,
                "timestamp DESC", Integer.toString(limit))) {
            while (c.moveToNext()) {
                out.add(fromCursor(c));
            }
        }
        return out;
    }

    public MessageRecord findLatestByPackage(String packageName, long maxAgeMs) {
        if (packageName == null || packageName.isEmpty()) {
            return null;
        }
        long cutoff = System.currentTimeMillis() - maxAgeMs;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        try (Cursor c = db.query(MessageDatabaseHelper.TABLE, null,
                "package_name = ? AND timestamp >= ? AND summary IS NOT NULL AND summary != ''",
                new String[] {packageName, Long.toString(cutoff)},
                null, null, "timestamp DESC", "1")) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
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

    public void eraseAll() {
        mHelper.getWritableDatabase().delete(MessageDatabaseHelper.TABLE, null, null);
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
        return record;
    }
}
