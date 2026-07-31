/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.app.Activity;
import android.os.Bundle;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

/** Bottom sheet opened from summary notification tap. */
public final class InboxSummaryDetailActivity extends Activity {

    public static final String EXTRA_MESSAGE_ID = "message_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.inbox_summary_sheet);
        long id = getIntent().getLongExtra(EXTRA_MESSAGE_ID, -1L);
        MessageRecord record = new MessageStore(this).getById(id);
        if (record == null) {
            finish();
            return;
        }
        InboxSummaryCardView card = findViewById(R.id.inbox_summary_card);
        card.bind(record);
        card.setStartExpanded(true);
        card.setCallback(this::finish);
    }
}
