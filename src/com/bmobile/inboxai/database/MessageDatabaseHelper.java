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
    private static final int DB_VERSION = 2;

    static final String TABLE = "message_records";

    MessageDatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        createV2(db);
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
                + "call_count INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE INDEX idx_message_ts ON " + TABLE + "(timestamp DESC)");
        db.execSQL("CREATE INDEX idx_message_dedupe ON " + TABLE
                + "(source_key, content_hash, timestamp)");
        db.execSQL("CREATE INDEX idx_message_thread ON " + TABLE + "(thread_key, timestamp DESC)");
        db.execSQL("CREATE INDEX idx_message_urgency ON "
                + TABLE + "(urgency DESC, timestamp DESC)");
    }
}
