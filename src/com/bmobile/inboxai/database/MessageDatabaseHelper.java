/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class MessageDatabaseHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "inbox_ai.db";
    private static final int DB_VERSION = 4;

    static final String TABLE = "message_records";
    static final String TABLE_DAILY = "daily_rollups";
    static final String TABLE_HITS = "offensive_hits";
    static final String TABLE_WORDS = "word_list";
    static final String TABLE_REPORTS = "review_reports";

    private static MessageDatabaseHelper sInstance;

    static synchronized MessageDatabaseHelper getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new MessageDatabaseHelper(context.getApplicationContext());
        }
        return sInstance;
    }

    private MessageDatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        createV2(db);
        createJournalTables(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN urgency INTEGER DEFAULT 1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN thread_key TEXT");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN notification_key TEXT");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN handled INTEGER DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN snoozed_until INTEGER DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN call_count INTEGER DEFAULT 0");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_message_thread ON "
                    + TABLE + "(thread_key, timestamp DESC)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_message_urgency ON "
                    + TABLE + "(urgency DESC, timestamp DESC)");
        }
        if (oldVersion < 3) {
            createJournalTables(db);
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN direction TEXT DEFAULT 'IN'");
        }
    }

    private static void createV2(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "source_type TEXT,"
                + "package_name TEXT,"
                + "sender TEXT,"
                + "title TEXT,"
                + "raw_body TEXT,"
                + "summary TEXT,"
                + "timestamp INTEGER,"
                + "source_key TEXT,"
                + "content_hash TEXT,"
                + "saved INTEGER DEFAULT 0,"
                + "saved_at INTEGER DEFAULT 0,"
                + "urgency INTEGER DEFAULT 1,"
                + "thread_key TEXT,"
                + "notification_key TEXT,"
                + "handled INTEGER DEFAULT 0,"
                + "snoozed_until INTEGER DEFAULT 0,"
                + "call_count INTEGER DEFAULT 0,"
                + "direction TEXT DEFAULT 'IN'"
                + ")");
        db.execSQL("CREATE INDEX idx_message_ts ON " + TABLE + "(timestamp DESC)");
        db.execSQL("CREATE INDEX idx_message_dedupe ON " + TABLE
                + "(source_key, content_hash, timestamp)");
        db.execSQL("CREATE INDEX idx_message_thread ON " + TABLE + "(thread_key, timestamp DESC)");
        db.execSQL("CREATE INDEX idx_message_urgency ON "
                + TABLE + "(urgency DESC, timestamp DESC)");
    }

    private static void createJournalTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_DAILY + " ("
                + "day_key TEXT NOT NULL,"
                + "package_name TEXT NOT NULL DEFAULT '',"
                + "in_count INTEGER DEFAULT 0,"
                + "out_count INTEGER DEFAULT 0,"
                + "urgent_count INTEGER DEFAULT 0,"
                + "hit_count INTEGER DEFAULT 0,"
                + "PRIMARY KEY(day_key, package_name)"
                + ")");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_HITS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "timestamp INTEGER,"
                + "word TEXT,"
                + "package_name TEXT,"
                + "sender TEXT,"
                + "direction TEXT,"
                + "message_id INTEGER,"
                + "snippet TEXT"
                + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_hits_ts ON " + TABLE_HITS
                + "(timestamp DESC)");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_WORDS + " ("
                + "word TEXT PRIMARY KEY,"
                + "enabled INTEGER DEFAULT 1,"
                + "match_mode INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_REPORTS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "kind TEXT,"
                + "period_start INTEGER,"
                + "period_end INTEGER,"
                + "title TEXT,"
                + "body TEXT,"
                + "source TEXT,"
                + "created_at INTEGER,"
                + "pinned INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reports_created ON " + TABLE_REPORTS
                + "(created_at DESC)");
    }
}
