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
    private static final int DB_VERSION = 1;

    static final String TABLE = "message_records";

    MessageDatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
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
                + "saved_at INTEGER DEFAULT 0"
                + ")");
        db.execSQL("CREATE INDEX idx_message_ts ON " + TABLE + "(timestamp DESC)");
        db.execSQL("CREATE INDEX idx_message_dedupe ON " + TABLE
                + "(source_key, content_hash, timestamp)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future migrations
    }
}
