/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui.journal;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.ReviewReport;
import com.bmobile.inboxai.ui.InboxExportHelper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

/** Full-screen reader for a saved 7-day or 30-day safety review. */
public final class JournalReportReaderActivity extends AppCompatActivity {

    public static final String EXTRA_REPORT_ID = "report_id";

    private ReviewReport mReport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_journal_report_reader);
        MaterialToolbar toolbar = findViewById(R.id.report_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        long id = getIntent().getLongExtra(EXTRA_REPORT_ID, -1);
        mReport = new JournalStore(this).getReport(id);
        TextView title = findViewById(R.id.report_title);
        TextView meta = findViewById(R.id.report_meta);
        TextView body = findViewById(R.id.report_body);
        MaterialButton export = findViewById(R.id.report_export);
        MaterialButton pin = findViewById(R.id.report_pin);
        if (mReport == null) {
            title.setText(R.string.inbox_journal_empty_reports);
            body.setText("");
            export.setEnabled(false);
            pin.setEnabled(false);
            return;
        }
        title.setText(mReport.title);
        String source = ReviewReport.SOURCE_AI.equals(mReport.source)
                ? getString(R.string.inbox_journal_source_ai)
                : getString(R.string.inbox_journal_source_heuristic);
        meta.setText(source + (mReport.pinned ? " · pinned" : ""));
        body.setText(TextUtils.isEmpty(mReport.body) ? "" : mReport.body);
        export.setOnClickListener(v -> InboxExportHelper.exportReport(this, mReport));
        pin.setText(mReport.pinned ? R.string.inbox_journal_unpin : R.string.inbox_journal_pin);
        pin.setOnClickListener(v -> {
            boolean next = !mReport.pinned;
            new JournalStore(this).setReportPinned(mReport.id, next);
            mReport.pinned = next;
            pin.setText(next ? R.string.inbox_journal_unpin : R.string.inbox_journal_pin);
            meta.setText(source + (next ? " · pinned" : ""));
            Toast.makeText(this, next ? R.string.inbox_journal_pinned
                    : R.string.inbox_journal_unpinned, Toast.LENGTH_SHORT).show();
        });
    }
}
