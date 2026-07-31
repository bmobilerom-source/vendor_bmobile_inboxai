/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui.journal;

import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.ReviewReport;
import com.bmobile.inboxai.journal.JournalFactPackBuilder;
import com.bmobile.inboxai.ui.InboxExportHelper;
import com.bmobile.inboxai.ui.InboxTheme;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Parent-facing safety review: big figures first, then apps / people / hits / summary.
 * Rebuilds the period fact pack so numbers stay scannable (not a wall of text).
 */
public final class JournalReportReaderActivity extends AppCompatActivity {

    public static final String EXTRA_REPORT_ID = "report_id";

    private ReviewReport mReport;
    private JournalFactPackBuilder.FactPack mPack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        InboxTheme.applyActivityTheme(this);
        setContentView(R.layout.activity_journal_report_reader);
        MaterialToolbar toolbar = findViewById(R.id.report_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        long id = getIntent().getLongExtra(EXTRA_REPORT_ID, -1);
        mReport = new JournalStore(this).getReport(id);
        MaterialButton export = findViewById(R.id.report_export);
        MaterialButton pin = findViewById(R.id.report_pin);

        TextView title = findViewById(R.id.report_title);
        TextView meta = findViewById(R.id.report_meta);
        TextView period = findViewById(R.id.report_period);

        if (mReport == null) {
            title.setText(R.string.inbox_journal_empty_reports);
            meta.setText("");
            period.setText("");
            export.setEnabled(false);
            pin.setEnabled(false);
            hideSections();
            return;
        }

        mPack = JournalFactPackBuilder.build(this, mReport.kind,
                mReport.periodStart, mReport.periodEnd);

        title.setText(mReport.title);
        String source = ReviewReport.SOURCE_AI.equals(mReport.source)
                ? getString(R.string.inbox_journal_source_ai)
                : getString(R.string.inbox_journal_source_heuristic);
        meta.setText(source + (mReport.pinned ? " · pinned" : ""));
        SimpleDateFormat df = new SimpleDateFormat("d MMM yyyy", Locale.getDefault());
        period.setText(df.format(new Date(mReport.periodStart))
                + " – " + df.format(new Date(mReport.periodEnd)));

        bindMetrics();
        bindFlags();
        setOrEmpty(R.id.report_attention, mPack.attentionBlock, "No attention items");
        bindApps();
        setOrEmpty(R.id.report_received, mPack.receivedFromBlock, "No received contacts");
        setOrEmpty(R.id.report_sent, mPack.sentToBlock, "No sent contacts yet");
        setOrEmpty(R.id.report_language,
                TextUtils.isEmpty(mPack.hitsSummaryBlock) ? mPack.hitsBlock : mPack.hitsSummaryBlock,
                "None");
        setOrEmpty(R.id.report_flagged_out, mPack.flaggedOutBlock, "• None sent");
        setOrEmpty(R.id.report_flagged_in, mPack.flaggedInBlock, "• None received");
        setOrEmpty(R.id.report_daily, mPack.dailyBlock, "No daily activity");
        setOrEmpty(R.id.report_threads, mPack.threadsBlock, "No thread summaries yet");

        TextView summary = findViewById(R.id.report_summary);
        summary.setText(JournalFactPackBuilder.extractNarrative(mReport.body, mPack));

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

    private void hideSections() {
        int[] ids = {
                R.id.report_metrics, R.id.report_section_flags, R.id.report_flags,
                R.id.report_section_attention, R.id.report_attention,
                R.id.report_section_apps, R.id.report_apps, R.id.report_received,
                R.id.report_sent, R.id.report_language,
                R.id.report_section_flagged_out, R.id.report_flagged_out,
                R.id.report_section_flagged_in, R.id.report_flagged_in,
                R.id.report_daily, R.id.report_summary, R.id.report_threads
        };
        for (int id : ids) {
            View v = findViewById(id);
            if (v != null) {
                v.setVisibility(View.GONE);
            }
        }
    }

    private void bindMetrics() {
        LinearLayout metrics = findViewById(R.id.report_metrics);
        metrics.removeAllViews();

        float hitRate = mPack.totalMessages > 0
                ? (100f * mPack.hitCount / mPack.totalMessages) : 0f;
        float outShare = mPack.totalMessages > 0
                ? (100f * mPack.outCount / mPack.totalMessages) : 0f;

        LinearLayout row1 = metricRow();
        row1.addView(metricTile(getString(R.string.inbox_journal_metric_total),
                String.valueOf(mPack.totalMessages)));
        row1.addView(metricTile(getString(R.string.inbox_journal_metric_in),
                String.valueOf(mPack.inCount)));
        row1.addView(metricTile(getString(R.string.inbox_journal_metric_out),
                String.valueOf(mPack.outCount)));
        metrics.addView(row1);

        LinearLayout row2 = metricRow();
        row2.setPadding(0, dp(8), 0, 0);
        row2.addView(metricTile(getString(R.string.inbox_journal_metric_attention),
                String.valueOf(mPack.urgentCount)));
        row2.addView(metricTile(getString(R.string.inbox_journal_metric_hits_sent),
                String.valueOf(mPack.hitOut)));
        row2.addView(metricTile(getString(R.string.inbox_journal_metric_hits_in),
                String.valueOf(mPack.hitIn)));
        metrics.addView(row2);

        LinearLayout row3 = metricRow();
        row3.setPadding(0, dp(8), 0, 0);
        row3.addView(metricTile(getString(R.string.inbox_journal_metric_hits),
                String.valueOf(mPack.hitCount)));
        row3.addView(metricTile(getString(R.string.inbox_journal_metric_apps),
                String.valueOf(mPack.appCount)));
        row3.addView(metricTile(getString(R.string.inbox_journal_metric_sent_share),
                String.format(Locale.US, "%.0f%%", outShare)));
        metrics.addView(row3);

        LinearLayout row4 = metricRow();
        row4.setPadding(0, dp(8), 0, 0);
        row4.addView(metricTile(getString(R.string.inbox_journal_metric_hit_rate),
                String.format(Locale.US, "%.1f%%", hitRate)));
        String busy = TextUtils.isEmpty(mPack.busiestDay)
                ? "—"
                : mPack.busiestDayCount + "";
        row4.addView(metricTile(getString(R.string.inbox_journal_metric_busiest), busy));
        row4.addView(metricTile(getString(R.string.inbox_journal_metric_words),
                String.valueOf(mPack.wordsWatched)));
        metrics.addView(row4);

        TextView busiest = new TextView(this);
        busiest.setPadding(0, dp(10), 0, 0);
        busiest.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        busiest.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_on_surface_variant));
        if (TextUtils.isEmpty(mPack.busiestDay)) {
            busiest.setText(R.string.inbox_journal_no_busiest);
        } else {
            busiest.setText(getString(R.string.inbox_journal_busiest,
                    mPack.busiestDay, mPack.busiestDayCount));
        }
        metrics.addView(busiest);
    }

    private LinearLayout metricRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private View metricTile(String label, String value) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        card.setLayoutParams(lp);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.inbox_journal_surface));
        card.setRadius(dp(16));
        card.setCardElevation(0);
        card.setStrokeWidth(0);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(8), dp(14), dp(8), dp(14));

        TextView valueTv = new TextView(this);
        valueTv.setText(value);
        valueTv.setTypeface(Typeface.DEFAULT_BOLD);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        valueTv.setGravity(Gravity.CENTER_HORIZONTAL);
        valueTv.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_on_surface));

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        labelTv.setGravity(Gravity.CENTER_HORIZONTAL);
        labelTv.setPadding(0, dp(2), 0, 0);
        labelTv.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_on_surface_variant));

        box.addView(valueTv);
        box.addView(labelTv);
        card.addView(box);
        return card;
    }

    private void bindFlags() {
        TextView flags = findViewById(R.id.report_flags);
        flags.setText(mPack.flagsBlock);
    }

    private void bindApps() {
        LinearLayout apps = findViewById(R.id.report_apps);
        apps.removeAllViews();
        List<JournalStore.AppCount> list = new JournalStore(this)
                .queryTopApps(mReport.periodStart, 10);
        PackageManager pm = getPackageManager();
        if (list == null || list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No scoped app activity");
            empty.setPadding(dp(8), dp(8), dp(8), dp(8));
            empty.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_on_surface_variant));
            apps.addView(empty);
            return;
        }
        int max = 1;
        for (JournalStore.AppCount a : list) {
            if (a.count > max) {
                max = a.count;
            }
        }
        for (JournalStore.AppCount a : list) {
            String detail = a.count + "  ·  in " + a.inCount + "  ·  out " + a.outCount;
            if (a.hitCount > 0) {
                detail += "  ·  hits " + a.hitCount;
            }
            apps.addView(rankRow(
                    JournalFactPackBuilder.labelForPackage(pm, a.packageName),
                    detail, a.count, max));
        }
    }

    private View rankRow(String label, String detail, int count, int max) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_on_surface));
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        name.setLayoutParams(nameLp);

        TextView countTv = new TextView(this);
        countTv.setText(detail);
        countTv.setTypeface(Typeface.DEFAULT_BOLD);
        countTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        countTv.setTextColor(ContextCompat.getColor(this, R.color.inbox_journal_primary));

        top.addView(name);
        top.addView(countTv);
        row.addView(top);

        float weight = Math.max(0.04f, count / (float) max);
        View fill = new View(this);
        fill.setBackgroundColor(ContextCompat.getColor(this, R.color.inbox_journal_primary));
        LinearLayout.LayoutParams fillLp = new LinearLayout.LayoutParams(0, dp(6), weight);
        fill.setLayoutParams(fillLp);
        View spacer = new View(this);
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, dp(6), 1f - weight);
        spacer.setLayoutParams(spacerLp);

        LinearLayout barHost = new LinearLayout(this);
        barHost.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        barLp.topMargin = dp(6);
        barHost.setLayoutParams(barLp);
        barHost.setBackgroundColor(ContextCompat.getColor(this, R.color.inbox_journal_surface_variant));
        barHost.addView(fill);
        barHost.addView(spacer);
        row.addView(barHost);
        return row;
    }

    private View rankRow(String label, int count, int max) {
        return rankRow(label, String.valueOf(count), count, max);
    }

    private void setOrEmpty(int id, String text, String empty) {
        TextView tv = findViewById(id);
        tv.setText(TextUtils.isEmpty(text) ? empty : text);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
