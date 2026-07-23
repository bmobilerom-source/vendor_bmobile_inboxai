/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui.journal;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.InboxSystemSettings;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.database.OffensiveHit;
import com.bmobile.inboxai.database.ReviewReport;
import com.bmobile.inboxai.ingest.InboxContactAllowlist;
import com.bmobile.inboxai.ingest.InboxPackageAllowlist;
import com.bmobile.inboxai.journal.JournalFactPackBuilder;
import com.bmobile.inboxai.journal.JournalReportBuilder;
import com.bmobile.inboxai.journal.JournalReportScheduler;
import com.bmobile.inboxai.journal.JournalSettings;
import com.bmobile.inboxai.privacy.JournalParentGate;
import com.bmobile.inboxai.ui.InboxExportHelper;
import com.bmobile.inboxai.ui.InboxTheme;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Parent Safety Journal — Reef-inspired Material layout with charts, reports, scope, words, export.
 */
public final class SafetyJournalActivity extends AppCompatActivity {

    public static final String EXTRA_PAGE = "page";
    public static final String PAGE_REPORTS = "reports";
    public static final String PAGE_MORE = "more";
    public static final String PAGE_URGENT = "urgent";
    public static final String PAGE_WORDS = "words";
    public static final String PAGE_SCOPE = "scope";
    public static final String PAGE_SCHEDULE = "schedule";
    public static final String PAGE_EXPORT = "export";
    public static final String PAGE_DAY = "day";
    public static final String PAGE_ABOUT = "about";

    private FrameLayout mContent;
    private BottomNavigationView mBottomNav;
    private MaterialToolbar mToolbar;
    private int mRangeDays = 7;
    private int mSelectedDay = -1;
    private String mSelectedDayKey = "";
    private String mSubPage = "";
    private boolean mParentUnlocked;
    private boolean mUiReady;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        InboxTheme.applyActivityTheme(this);
        setContentView(R.layout.activity_safety_journal);
        mToolbar = findViewById(R.id.journal_toolbar);
        mToolbar.setNavigationOnClickListener(v -> {
            if (!TextUtils.isEmpty(mSubPage)) {
                mSubPage = "";
                mBottomNav.setSelectedItemId(R.id.journal_nav_more);
                return;
            }
            finish();
        });
        mContent = findViewById(R.id.journal_content);
        mBottomNav = findViewById(R.id.journal_bottom_nav);
        mBottomNav.setOnItemSelectedListener(item -> {
            if (!mUiReady) {
                return false;
            }
            mSubPage = "";
            int id = item.getItemId();
            if (id == R.id.journal_nav_home) {
                setToolbarTitle(R.string.inbox_journal_nav_home);
                showHome();
            } else if (id == R.id.journal_nav_trends) {
                setToolbarTitle(R.string.inbox_journal_nav_trends);
                showTrends();
            } else if (id == R.id.journal_nav_hits) {
                setToolbarTitle(R.string.inbox_journal_nav_hits);
                showHits();
            } else if (id == R.id.journal_nav_reports) {
                setToolbarTitle(R.string.inbox_journal_nav_reports);
                showReports();
            } else if (id == R.id.journal_nav_more) {
                setToolbarTitle(R.string.inbox_journal_nav_more);
                showMoreHub();
            } else {
                return false;
            }
            return true;
        });
        mParentUnlocked = savedInstanceState != null
                && savedInstanceState.getBoolean("parent_unlocked", false);
        if (JournalSettings.parentLockEnabled(this) && !mParentUnlocked) {
            mContent.setVisibility(View.INVISIBLE);
            mBottomNav.setVisibility(View.INVISIBLE);
            requestParentUnlock();
            return;
        }
        finishUnlockAndShow();
    }

    private void requestParentUnlock() {
        Intent confirm = JournalParentGate.createConfirmIntent(this);
        if (confirm != null) {
            try {
                startActivityForResult(confirm, JournalParentGate.REQUEST_CONFIRM);
                return;
            } catch (Exception ignored) {
            }
        }
        // No secure lock screen: warn, then continue (cannot enforce PIN).
        Toast.makeText(this, R.string.inbox_journal_parent_lock_no_credential, Toast.LENGTH_LONG)
                .show();
        finishUnlockAndShow();
    }

    private void finishUnlockAndShow() {
        mParentUnlocked = true;
        mUiReady = true;
        mContent.setVisibility(View.VISIBLE);
        mBottomNav.setVisibility(View.VISIBLE);
        new JournalStore(this).ensureDefaultWords();
        openInitialPage(getIntent());
        maybeShowChildNotice();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != JournalParentGate.REQUEST_CONFIRM) {
            return;
        }
        if (resultCode == Activity.RESULT_OK) {
            finishUnlockAndShow();
        } else {
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("parent_unlocked", mParentUnlocked);
    }

    private void maybeShowChildNotice() {
        if (!JournalSettings.isEnabled(this)) {
            return;
        }
        if (com.bmobile.inboxai.privacy.ChildNoticeStore.wasShown(this)) {
            return;
        }
        // Mark shown immediately so rotation / re-entry cannot show it again.
        com.bmobile.inboxai.privacy.ChildNoticeStore.markShown(this);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.inbox_journal_child_notice_title)
                .setMessage(R.string.inbox_journal_child_notice_body)
                .setCancelable(false)
                .setPositiveButton(R.string.inbox_journal_child_notice_ack, (d, w) -> { })
                .setNeutralButton(R.string.inbox_journal_child_notice_parent, (d, w) -> showAbout())
                .show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (mUiReady) {
            openInitialPage(intent);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 6101 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.inbox_journal_sms_permission_granted, Toast.LENGTH_SHORT)
                    .show();
            com.bmobile.inboxai.ingest.SentSmsObserver.start(this);
            if (PAGE_SCHEDULE.equals(mSubPage)) {
                showSchedule();
            }
        }
    }

    private void openInitialPage(Intent intent) {
        String page = intent != null ? intent.getStringExtra(EXTRA_PAGE) : null;
        if (PAGE_REPORTS.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_reports);
        } else if (PAGE_URGENT.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showUrgent();
        } else if (PAGE_WORDS.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showWords();
        } else if (PAGE_SCOPE.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showScopeApps();
        } else if (PAGE_SCHEDULE.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showSchedule();
        } else if (PAGE_EXPORT.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showExport();
        } else if (PAGE_ABOUT.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
            showAbout();
        } else if (PAGE_MORE.equals(page)) {
            mBottomNav.setSelectedItemId(R.id.journal_nav_more);
        } else {
            mBottomNav.setSelectedItemId(R.id.journal_nav_home);
        }
    }

    private void setToolbarTitle(int resId) {
        mToolbar.setTitle(resId);
    }

    private void setToolbarTitle(String title) {
        mToolbar.setTitle(title);
    }

    private void showHome() {
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        addRangeToggles(root, () -> showHome());
        if (!JournalSettings.isEnabled(this)) {
            root.addView(sectionLabel(getString(R.string.inbox_journal_home_disabled_title)));
            root.addView(bodyText(getString(R.string.inbox_journal_home_disabled_body)));
            MaterialButton enableBtn = primaryButton(
                    getString(R.string.inbox_journal_home_enable_now));
            enableBtn.setOnClickListener(v -> {
                JournalSettings.setEnabled(this, true);
                JournalReportScheduler.reschedule(this);
                maybeShowChildNotice();
                showHome();
            });
            root.addView(enableBtn);
            MaterialButton scheduleBtn = tonalButton(getString(R.string.inbox_journal_page_schedule));
            scheduleBtn.setOnClickListener(v -> showSchedule());
            root.addView(scheduleBtn);
            setPage(scroll);
            return;
        }
        JournalStore store = new JournalStore(this);
        long since = sinceMs(mRangeDays);
        int total = store.totalMessages(since);
        int[] inOut = store.countInOut(since);
        int urgent = store.urgentCount(since);
        int hits = store.countHits(since);

        TextView label = sectionLabel(getString(R.string.inbox_journal_hero_label));
        root.addView(label);
        TextView hero = heroTotal(String.valueOf(total));
        root.addView(hero);
        TextView sub = bodyText(getString(R.string.inbox_journal_hero_inout,
                inOut[0], inOut[1], urgent, hits));
        root.addView(sub);

        List<JournalStore.DayCount> days = store.queryDayCounts(since, System.currentTimeMillis());
        ColumnChartView chart = new ColumnChartView(this);
        chart.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
        List<Float> values = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (JournalStore.DayCount d : days) {
            values.add((float) d.count);
            labels.add(JournalStore.shortDayLabel(d.dayKey));
        }
        chart.setData(values, labels);
        chart.setSelectedIndex(mSelectedDay);
        chart.setOnColumnClickListener(index -> {
            mSelectedDay = index;
            if (index >= 0 && index < days.size()) {
                mSelectedDayKey = days.get(index).dayKey;
                showDayDetail();
            } else {
                mSelectedDayKey = "";
                showHome();
            }
        });
        root.addView(chart);

        if (urgent > 0) {
            MaterialButton urgentBtn = tonalButton(getString(R.string.inbox_journal_open_urgent, urgent));
            urgentBtn.setOnClickListener(v -> showUrgent());
            root.addView(urgentBtn);
        }

        ReviewReport latest = store.latestReport(mRangeDays >= 30
                ? ReviewReport.KIND_MONTH : ReviewReport.KIND_WEEK);
        if (latest != null) {
            root.addView(sectionLabel(getString(R.string.inbox_journal_latest_report)));
            root.addView(reportCard(latest));
        }
        setPage(scroll);
    }

    private void showTrends() {
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        addRangeToggles(root, () -> showTrends());
        JournalStore store = new JournalStore(this);
        long since = sinceMs(mRangeDays);
        List<JournalStore.DayCount> days = store.queryDayCounts(since, System.currentTimeMillis());
        List<Float> values = new ArrayList<>();
        for (JournalStore.DayCount d : days) {
            values.add((float) d.count);
        }
        root.addView(sectionLabel(getString(R.string.inbox_journal_volume_trend)));
        if (mRangeDays <= 7) {
            ColumnChartView chart = new ColumnChartView(this);
            chart.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
            List<String> labels = new ArrayList<>();
            for (JournalStore.DayCount d : days) {
                labels.add(JournalStore.shortDayLabel(d.dayKey));
            }
            chart.setData(values, labels);
            root.addView(chart);
        } else {
            LineChartView chart = new LineChartView(this);
            chart.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
            chart.setData(values);
            root.addView(chart);
        }

        root.addView(sectionLabel(getString(R.string.inbox_journal_app_grid)));
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        List<JournalStore.AppCount> apps = store.queryTopApps(since, 6);
        int max = apps.isEmpty() ? 1 : Math.max(1, apps.get(0).count);
        for (int i = 0; i < apps.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(appTile(apps.get(i), max), new LinearLayout.LayoutParams(0, dp(96), 1f));
            if (i + 1 < apps.size()) {
                row.addView(appTile(apps.get(i + 1), max),
                        new LinearLayout.LayoutParams(0, dp(96), 1f));
            } else {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(96), 1f));
            }
            grid.addView(row);
        }
        root.addView(grid);
        if (apps.isEmpty()) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_usage)));
        }
        setPage(scroll);
    }

    private void showHits() {
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        addRangeToggles(root, () -> showHits());
        JournalStore store = new JournalStore(this);
        long since = sinceMs(mRangeDays);
        List<OffensiveHit> hits = store.queryHits(since, 100);
        root.addView(sectionLabel(getString(R.string.inbox_journal_hits_title,
                store.countHits(since))));
        if (hits.isEmpty()) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_hits)));
        } else {
            int i = 0;
            for (OffensiveHit hit : hits) {
                root.addView(hitRow(hit, i, hits.size()));
                i++;
            }
        }
        MaterialButton export = primaryButton(getString(R.string.inbox_journal_export_hits));
        export.setOnClickListener(v -> InboxExportHelper.exportHits(this, mRangeDays));
        root.addView(export);
        setPage(scroll);
    }

    private void showReports() {
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_reports_title)));
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton week = primaryButton(getString(R.string.inbox_journal_gen_week));
        MaterialButton month = tonalButton(getString(R.string.inbox_journal_gen_month));
        week.setOnClickListener(v -> {
            Toast.makeText(this, R.string.inbox_journal_generating, Toast.LENGTH_SHORT).show();
            JournalReportBuilder.generate(this, ReviewReport.KIND_WEEK, id -> runOnUiThread(() -> {
                Toast.makeText(this, R.string.inbox_journal_ready, Toast.LENGTH_SHORT).show();
                showReports();
            }));
        });
        month.setOnClickListener(v -> {
            Toast.makeText(this, R.string.inbox_journal_generating, Toast.LENGTH_SHORT).show();
            JournalReportBuilder.generate(this, ReviewReport.KIND_MONTH, id -> runOnUiThread(() -> {
                Toast.makeText(this, R.string.inbox_journal_ready, Toast.LENGTH_SHORT).show();
                showReports();
            }));
        });
        actions.addView(week, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actions.addView(month, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(actions);

        List<ReviewReport> reports = new JournalStore(this).queryReports(30);
        if (reports.isEmpty()) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_reports)));
        } else {
            int i = 0;
            for (ReviewReport r : reports) {
                root.addView(reportCard(r));
                i++;
            }
        }
        setPage(scroll);
    }

    private void showMoreHub() {
        mSubPage = "";
        setToolbarTitle(R.string.inbox_journal_nav_more);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_more_hub_title)));
        root.addView(hubCard(R.string.inbox_journal_page_scope,
                R.string.inbox_journal_page_scope_sum, this::showScopeApps));
        root.addView(hubCard(R.string.inbox_journal_page_words,
                R.string.inbox_journal_page_words_sum, this::showWords));
        root.addView(hubCard(R.string.inbox_journal_page_schedule,
                R.string.inbox_journal_page_schedule_sum, this::showSchedule));
        root.addView(hubCard(R.string.inbox_journal_page_urgent,
                R.string.inbox_journal_page_urgent_sum, this::showUrgent));
        root.addView(hubCard(R.string.inbox_journal_page_export,
                R.string.inbox_journal_page_export_sum, this::showExport));
        root.addView(hubCard(R.string.inbox_journal_page_about,
                R.string.inbox_journal_page_about_sum, this::showAbout));
        setPage(scroll);
    }

    private View hubCard(int titleRes, int summaryRes, Runnable open) {
        MaterialCardView card = stackedCard(0, 1);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        TextView sum = bodyText(getString(summaryRes));
        box.addView(title);
        box.addView(sum);
        card.addView(box);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> open.run());
        return card;
    }

    private void showScopeApps() {
        mSubPage = PAGE_SCOPE;
        setToolbarTitle(R.string.inbox_journal_page_scope);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_scope_title)));

        CheckBox allowlist = new CheckBox(this);
        allowlist.setText(R.string.inbox_journal_scope_allowlist);
        allowlist.setChecked(InboxPackageAllowlist.isAllowlistEnabled(this));
        allowlist.setOnCheckedChangeListener((b, checked) ->
                InboxPackageAllowlist.setAllowlistEnabled(this, checked));
        root.addView(allowlist);

        CheckBox contacts = new CheckBox(this);
        contacts.setText(R.string.inbox_journal_scope_contacts);
        contacts.setChecked(InboxContactAllowlist.contactsOnlyEnabled(this));
        contacts.setOnCheckedChangeListener((b, checked) ->
                InboxSystemSettings.putInt(this, InboxSettings.KEY_ALLOWLIST_CONTACTS,
                        checked ? 1 : 0));
        root.addView(contacts);

        root.addView(sectionLabel(getString(R.string.inbox_journal_scoped_apps)));
        Set<String> allowed = InboxPackageAllowlist.getAllowedPackages(this);
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        apps.sort((a, b) -> labelOf(pm, a).compareToIgnoreCase(labelOf(pm, b)));
        int shown = 0;
        for (ApplicationInfo info : apps) {
            if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && !allowed.contains(info.packageName.toLowerCase())) {
                continue;
            }
            if (InboxPackageAllowlist.isNoisePackage(info.packageName)) {
                continue;
            }
            if (shown++ > 80) {
                break;
            }
            CheckBox row = new CheckBox(this);
            row.setText(labelOf(pm, info));
            row.setChecked(allowed.contains(info.packageName.toLowerCase()));
            String pkg = info.packageName;
            row.setOnCheckedChangeListener((b, checked) ->
                    InboxPackageAllowlist.togglePackage(this, pkg, checked));
            root.addView(row);
        }
        setPage(scroll);
    }

    private void showWords() {
        mSubPage = PAGE_WORDS;
        setToolbarTitle(R.string.inbox_journal_page_words);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        JournalStore store = new JournalStore(this);
        root.addView(sectionLabel(getString(R.string.inbox_journal_words_title)));
        EditText add = new EditText(this);
        add.setHint(R.string.inbox_journal_add_word);
        add.setInputType(InputType.TYPE_CLASS_TEXT);
        root.addView(add);
        MaterialButton addBtn = primaryButton(getString(R.string.inbox_journal_add_word_btn));
        addBtn.setOnClickListener(v -> {
            String word = add.getText() == null ? "" : add.getText().toString().trim();
            if (!TextUtils.isEmpty(word)) {
                store.addWord(word);
                add.setText("");
                showWords();
            }
        });
        root.addView(addBtn);
        for (JournalStore.WordEntry e : store.getWords()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox cb = new CheckBox(this);
            cb.setText(e.word);
            cb.setChecked(e.enabled);
            String word = e.word;
            cb.setOnCheckedChangeListener((b, checked) -> store.setWordEnabled(word, checked));
            Button remove = new Button(this);
            remove.setText(R.string.inbox_journal_remove);
            remove.setOnClickListener(v -> {
                store.removeWord(word);
                showWords();
            });
            row.addView(cb, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(remove);
            root.addView(row);
        }
        setPage(scroll);
    }

    private void showSchedule() {
        mSubPage = PAGE_SCHEDULE;
        setToolbarTitle(R.string.inbox_journal_page_schedule);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_enable_title)));
        root.addView(bodyText(getString(R.string.inbox_journal_opt_in_hint)));

        CheckBox enabled = new CheckBox(this);
        enabled.setText(R.string.inbox_journal_enable);
        enabled.setChecked(JournalSettings.isEnabled(this));
        enabled.setOnCheckedChangeListener((b, checked) -> {
            JournalSettings.setEnabled(this, checked);
            JournalReportScheduler.reschedule(this);
            if (checked) {
                maybeShowChildNotice();
            }
        });
        root.addView(enabled);

        CheckBox parentLock = new CheckBox(this);
        parentLock.setText(R.string.inbox_journal_parent_lock_toggle);
        parentLock.setChecked(JournalSettings.parentLockEnabled(this));
        parentLock.setOnCheckedChangeListener((b, checked) ->
                JournalSettings.setParentLockEnabled(this, checked));
        root.addView(parentLock);

        CheckBox weekly = new CheckBox(this);
        weekly.setText(R.string.inbox_journal_weekly);
        weekly.setChecked(JournalSettings.weeklyEnabled(this));
        weekly.setOnCheckedChangeListener((b, checked) -> {
            JournalSettings.setWeeklyEnabled(this, checked);
            JournalReportScheduler.reschedule(this);
        });
        root.addView(weekly);

        CheckBox monthly = new CheckBox(this);
        monthly.setText(R.string.inbox_journal_monthly);
        monthly.setChecked(JournalSettings.monthlyEnabled(this));
        monthly.setOnCheckedChangeListener((b, checked) -> {
            JournalSettings.setMonthlyEnabled(this, checked);
            JournalReportScheduler.reschedule(this);
        });
        root.addView(monthly);

        CheckBox outgoing = new CheckBox(this);
        outgoing.setText(R.string.inbox_journal_outgoing);
        outgoing.setChecked(JournalSettings.ingestOutgoing(this));
        outgoing.setOnCheckedChangeListener((b, checked) ->
                JournalSettings.setIngestOutgoing(this, checked));
        root.addView(outgoing);
        root.addView(bodyText(getString(R.string.inbox_journal_outgoing_opt_in_hint)));

        if (checkSelfPermission(android.Manifest.permission.READ_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            MaterialButton smsBtn = tonalButton(getString(R.string.inbox_journal_sms_permission));
            smsBtn.setOnClickListener(v -> requestPermissions(
                    new String[] {android.Manifest.permission.READ_SMS}, 6101));
            root.addView(smsBtn);
        }

        root.addView(bodyText(getString(R.string.inbox_journal_schedule_hour,
                JournalSettings.hour(this))));
        setPage(scroll);
    }

    private void showUrgent() {
        mSubPage = PAGE_URGENT;
        setToolbarTitle(R.string.inbox_journal_page_urgent);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_page_urgent)));
        List<MessageRecord> items = new MessageStore(this)
                .queryUnhandledAction(40, sinceMs(mRangeDays));
        if (items.isEmpty()) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_urgent)));
        } else {
            int i = 0;
            for (MessageRecord r : items) {
                root.addView(messageRow(r, i, items.size()));
                i++;
            }
        }
        setPage(scroll);
    }

    private void showDayDetail() {
        mSubPage = PAGE_DAY;
        List<JournalStore.DayCount> days = new JournalStore(this)
                .queryDayCounts(sinceMs(mRangeDays), System.currentTimeMillis());
        if (TextUtils.isEmpty(mSelectedDayKey) && mSelectedDay >= 0 && mSelectedDay < days.size()) {
            mSelectedDayKey = days.get(mSelectedDay).dayKey;
        }
        if (TextUtils.isEmpty(mSelectedDayKey) && !days.isEmpty()) {
            mSelectedDayKey = days.get(days.size() - 1).dayKey;
            mSelectedDay = days.size() - 1;
        }
        setToolbarTitle(TextUtils.isEmpty(mSelectedDayKey)
                ? getString(R.string.inbox_journal_page_day)
                : getString(R.string.inbox_journal_day_title, mSelectedDayKey));
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        if (TextUtils.isEmpty(mSelectedDayKey)) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_day)));
            setPage(scroll);
            return;
        }
        JournalStore.DayCount match = null;
        for (JournalStore.DayCount d : days) {
            if (mSelectedDayKey.equals(d.dayKey)) {
                match = d;
                break;
            }
        }
        if (match != null) {
            root.addView(bodyText(getString(R.string.inbox_journal_day_stats,
                    match.count, match.hitCount, match.urgentCount)));
        }
        MessageStore.FeedQuery q = new MessageStore.FeedQuery();
        q.sinceMs = sinceMs(Math.max(mRangeDays, 31));
        q.limit = 120;
        q.hideHandled = false;
        q.hideSnoozed = false;
        List<MessageRecord> all = new MessageStore(this).queryFeed(q);
        List<MessageRecord> dayRows = new ArrayList<>();
        for (MessageRecord r : all) {
            if (mSelectedDayKey.equals(JournalStore.dayKey(r.timestamp))) {
                dayRows.add(r);
            }
        }
        if (dayRows.isEmpty()) {
            root.addView(emptyCard(getString(R.string.inbox_journal_empty_day)));
        } else {
            int i = 0;
            for (MessageRecord r : dayRows) {
                root.addView(messageRow(r, i, dayRows.size()));
                i++;
            }
        }
        setPage(scroll);
    }

    private void showExport() {
        mSubPage = PAGE_EXPORT;
        setToolbarTitle(R.string.inbox_journal_page_export);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_export_title)));
        root.addView(bodyText(getString(R.string.inbox_journal_page_export_sum)));
        root.addView(bodyText(getString(R.string.inbox_journal_export_privacy_hint)));
        MaterialButton exportSaved = primaryButton(getString(R.string.inbox_journal_export_saved));
        exportSaved.setOnClickListener(v -> InboxExportHelper.exportSaved(this));
        root.addView(exportSaved);
        MaterialButton exportHits = tonalButton(getString(R.string.inbox_journal_export_hits));
        exportHits.setOnClickListener(v -> InboxExportHelper.exportHits(this, 30));
        root.addView(exportHits);
        MaterialButton exportPack = tonalButton(getString(R.string.inbox_journal_export_pack));
        exportPack.setOnClickListener(v -> InboxExportHelper.exportPeriodPack(this, 30));
        root.addView(exportPack);
        setPage(scroll);
    }

    private void showAbout() {
        mSubPage = PAGE_ABOUT;
        setToolbarTitle(R.string.inbox_journal_page_about);
        ScrollView scroll = baseScroll();
        LinearLayout root = (LinearLayout) scroll.getChildAt(0);
        root.addView(sectionLabel(getString(R.string.inbox_journal_page_about)));
        root.addView(bodyText(getString(R.string.inbox_journal_about_body)));
        root.addView(sectionLabel(getString(R.string.inbox_journal_privacy_notice_title)));
        root.addView(bodyText(getString(R.string.inbox_journal_privacy_notice_body)));
        root.addView(bodyText("Package: " + getPackageName()));
        root.addView(bodyText(getString(R.string.inbox_journal_about_port)));
        setPage(scroll);
    }

    private View messageRow(MessageRecord r, int index, int size) {
        MaterialCardView card = stackedCard(index, size);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        String who = !TextUtils.isEmpty(r.sender) ? r.sender
                : (!TextUtils.isEmpty(r.title) ? r.title : "Unknown");
        String dir = MessageRecord.DIRECTION_OUT.equals(r.direction) ? "OUT" : "IN";
        TextView title = new TextView(this);
        title.setText("[" + dir + "] " + who);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        TextView sum = bodyText(TextUtils.isEmpty(r.summary) ? safe(r.rawBody) : r.summary);
        box.addView(title);
        box.addView(sum);
        if (!TextUtils.isEmpty(r.packageName)) {
            box.addView(bodyText(appLabel(r.packageName)));
        }
        card.addView(box);
        return card;
    }

    private void setPage(View page) {
        mContent.removeAllViews();
        mContent.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private ScrollView baseScroll() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        root.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        root.setDividerPadding(dp(8));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void addRangeToggles(LinearLayout root, Runnable refresh) {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        MaterialButton d7 = new MaterialButton(this,
                null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        d7.setText(R.string.inbox_journal_range_7);
        d7.setId(View.generateViewId());
        MaterialButton d30 = new MaterialButton(this,
                null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        d30.setText(R.string.inbox_journal_range_30);
        d30.setId(View.generateViewId());
        group.addView(d7);
        group.addView(d30);
        group.check(mRangeDays >= 30 ? d30.getId() : d7.getId());
        group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            mRangeDays = checkedId == d30.getId() ? 30 : 7;
            mSelectedDay = -1;
            refresh.run();
        });
        root.addView(group);
    }

    private View reportCard(ReviewReport report) {
        MaterialCardView card = stackedCard(0, 1);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView title = new TextView(this);
        title.setText(report.title + (report.pinned ? " ★" : ""));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        JournalFactPackBuilder.FactPack pack = JournalFactPackBuilder.build(
                this, report.kind, report.periodStart, report.periodEnd);
        String src = ReviewReport.SOURCE_AI.equals(report.source) ? "AI" : "Heuristic";
        TextView figures = bodyText(src + " · "
                + pack.totalMessages + " msgs · "
                + pack.inCount + " in · "
                + pack.outCount + " out · "
                + pack.hitCount + " hits · "
                + pack.urgentCount + " attention");
        TextView previewTv = bodyText(preview(
                JournalFactPackBuilder.extractNarrative(report.body, pack), 120));
        box.addView(title);
        box.addView(figures);
        box.addView(previewTv);
        card.addView(box);
        card.setOnClickListener(v -> {
            Intent i = new Intent(this, JournalReportReaderActivity.class);
            i.putExtra(JournalReportReaderActivity.EXTRA_REPORT_ID, report.id);
            startActivity(i);
        });
        card.setClickable(true);
        card.setFocusable(true);
        return card;
    }

    private View hitRow(OffensiveHit hit, int index, int size) {
        MaterialCardView card = stackedCard(index, size);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView word = new TextView(this);
        word.setText(hit.word);
        word.setTypeface(Typeface.DEFAULT_BOLD);
        word.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        TextView meta = bodyText(safe(hit.sender) + " · " + safe(hit.packageName));
        box.addView(word);
        box.addView(meta);
        if (!TextUtils.isEmpty(hit.snippet)) {
            box.addView(bodyText(hit.snippet));
        }
        card.addView(box);
        return card;
    }

    private View appRow(JournalStore.AppCount a, int max, int index, int size) {
        MaterialCardView card = stackedCard(index, size);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(this);
        label.setText(appLabel(a.packageName));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        label.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        TextView count = new TextView(this);
        count.setText(a.count + " · in " + a.inCount + " · out " + a.outCount
                + (a.hitCount > 0 ? " · hits " + a.hitCount : ""));
        count.setTextColor(journalColor(R.color.inbox_journal_primary));
        box.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(count);
        card.addView(box);
        return card;
    }

    private View appTile(JournalStore.AppCount a, int max) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(96), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        card.setLayoutParams(lp);
        card.setRadius(dp(20));
        card.setCardBackgroundColor(journalColor(R.color.inbox_journal_surface));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(12));
        TextView label = new TextView(this);
        label.setText(appLabel(a.packageName));
        label.setMaxLines(2);
        label.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        TextView count = new TextView(this);
        count.setText(String.valueOf(a.count));
        count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        count.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        box.addView(label);
        box.addView(count);
        card.addView(box);
        return card;
    }

    private View statGrid(int total, int urgent, int hits, int apps) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.addView(statRow(
                getString(R.string.inbox_journal_stat_total), String.valueOf(total),
                getString(R.string.inbox_journal_stat_attention), String.valueOf(urgent)));
        grid.addView(statRow(
                getString(R.string.inbox_journal_stat_hits), String.valueOf(hits),
                getString(R.string.inbox_journal_stat_apps), String.valueOf(apps)));
        return grid;
    }

    private View statRow(String l1, String v1, String l2, String v2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(statCell(l1, v1), new LinearLayout.LayoutParams(0, dp(88), 1f));
        row.addView(statCell(l2, v2), new LinearLayout.LayoutParams(0, dp(88), 1f));
        return row;
    }

    private View statCell(String label, String value) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(88), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        card.setLayoutParams(lp);
        card.setRadius(dp(16));
        card.setCardBackgroundColor(journalColor(R.color.inbox_journal_surface_variant));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(12));
        TextView l = sectionLabel(label);
        TextView v = heroTotal(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        box.addView(l);
        box.addView(v);
        card.addView(box);
        return card;
    }

    private MaterialCardView stackedCard(int index, int size) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        card.setLayoutParams(lp);
        card.setCardBackgroundColor(journalColor(R.color.inbox_journal_surface));
        float top = (size == 1 || index == 0) ? 20f : 6f;
        float bottom = (size == 1 || index == size - 1) ? 20f : 6f;
        card.setShapeAppearanceModel(card.getShapeAppearanceModel().toBuilder()
                .setTopLeftCornerSize(dp(top))
                .setTopRightCornerSize(dp(top))
                .setBottomLeftCornerSize(dp(bottom))
                .setBottomRightCornerSize(dp(bottom))
                .build());
        return card;
    }

    private View emptyCard(String message) {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(dp(16));
        card.setCardBackgroundColor(journalColor(R.color.inbox_journal_surface));
        TextView tv = bodyText(message);
        tv.setPadding(dp(16), dp(32), dp(16), dp(32));
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        return card;
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(journalColor(R.color.inbox_journal_primary));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(12), 0, dp(6));
        return tv;
    }

    private TextView heroTotal(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tv.setTextColor(journalColor(R.color.inbox_journal_on_surface));
        return tv;
    }

    private TextView bodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTextColor(journalColor(R.color.inbox_journal_on_surface_variant));
        tv.setPadding(0, dp(2), 0, dp(8));
        return tv;
    }

    private int journalColor(int colorRes) {
        return getColor(colorRes);
    }

    private MaterialButton primaryButton(String text) {
        MaterialButton b = new MaterialButton(this);
        b.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private MaterialButton tonalButton(String text) {
        MaterialButton b = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private String appLabel(String packageName) {
        if (TextUtils.isEmpty(packageName) || "sms".equals(packageName)) {
            return "SMS";
        }
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
        } catch (Exception e) {
            return packageName;
        }
    }

    private static String labelOf(PackageManager pm, ApplicationInfo info) {
        CharSequence label = pm.getApplicationLabel(info);
        return label == null ? info.packageName : label.toString();
    }

    private static String preview(String body, int max) {
        String t = body.replace('\n', ' ').trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    private static String safe(String v) {
        return TextUtils.isEmpty(v) ? "—" : v;
    }

    private long sinceMs(int days) {
        return System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
