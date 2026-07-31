/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxNotifications;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.ReviewReport;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.inference.LlmResponseCleaner;
import com.bmobile.inboxai.ui.journal.JournalReportReaderActivity;

/** Builds and persists 7-day / 30-day parent safety reviews. */
public final class JournalReportBuilder {

    private static final String TAG = "InboxJournal";

    public interface Callback {
        void onComplete(long reportId);
    }

    private JournalReportBuilder() {}

    public static void generate(Context context, String kind, Callback callback) {
        Context app = context.getApplicationContext();
        if (!JournalSettings.isEnabled(app)) {
            if (callback != null) {
                callback.onComplete(-1);
            }
            return;
        }
        JournalFactPackBuilder.FactPack pack = JournalFactPackBuilder.build(app, kind);
        String heuristicBody = pack.narrativeText;
        int mode = ModelStorage.resolveInferenceMode(app, InboxModelSettings.getModelMode(app));
        if (mode == InboxModelSettings.MODE_NONE) {
            long id = persist(app, kind, pack, heuristicBody, ReviewReport.SOURCE_HEURISTIC);
            notifyReady(app, id, kind);
            if (callback != null) {
                callback.onComplete(id);
            }
            return;
        }
        String digestLines = buildLlmLines(pack);
        InboxLlamaRuntime.getInstance().summarizeJournal(app, mode, digestLines,
                new InboxLlamaRuntime.SummarizeCallback() {
                    @Override
                    public void onComplete(String summary) {
                        String body;
                        String source;
                        if (LlmResponseCleaner.looksLikeRefusal(summary)
                                || LlmResponseCleaner.looksLikeLowQuality(summary)
                                || TextUtils.isEmpty(summary)) {
                            body = heuristicBody;
                            source = ReviewReport.SOURCE_HEURISTIC;
                        } else {
                            body = polishAiBody(summary.trim());
                            source = ReviewReport.SOURCE_AI;
                        }
                        long id = persist(app, kind, pack, body, source);
                        notifyReady(app, id, kind);
                        if (callback != null) {
                            callback.onComplete(id);
                        }
                    }

                    @Override
                    public void onError(String message) {
                        Log.w(TAG, "Journal LLM failed: " + message);
                        long id = persist(app, kind, pack, heuristicBody,
                                ReviewReport.SOURCE_HEURISTIC);
                        notifyReady(app, id, kind);
                        if (callback != null) {
                            callback.onComplete(id);
                        }
                    }
                });
    }

    private static String buildLlmLines(JournalFactPackBuilder.FactPack pack) {
        return pack.statsBlock
                + "\n\nDaily pattern:\n" + pack.dailyBlock
                + "\n\nApps:\n" + pack.appsBlock
                + "\n\nReceived from:\n" + pack.receivedFromBlock
                + "\n\nSent to:\n" + pack.sentToBlock
                + "\n\nLanguage hits:\n" + pack.hitsSummaryBlock
                + "\n\nFlagged sent:\n" + pack.flaggedOutBlock
                + "\n\nFlagged received:\n" + pack.flaggedInBlock
                + "\n\nRisk flags:\n" + pack.flagsBlock
                + "\n\nThreads:\n" + pack.threadsBlock;
    }

    /** Persist AI prose only — figures live in the review dashboard / export rebuild. */
    private static String polishAiBody(String ai) {
        String text = ai.trim();
        if (text.regionMatches(true, 0, "7-day safety review", 0, 19)
                || text.regionMatches(true, 0, "30-day safety review", 0, 20)) {
            int nl = text.indexOf('\n');
            if (nl > 0) {
                text = text.substring(nl + 1).trim();
            }
        }
        return text;
    }

    private static long persist(Context context, String kind,
            JournalFactPackBuilder.FactPack pack, String body, String source) {
        ReviewReport report = new ReviewReport();
        report.kind = kind;
        report.periodStart = pack.periodStart;
        report.periodEnd = pack.periodEnd;
        report.title = ReviewReport.KIND_MONTH.equals(kind)
                ? "30-day safety review" : "7-day safety review";
        report.body = body;
        report.source = source;
        report.createdAt = System.currentTimeMillis();
        long id = new JournalStore(context).insertReport(report);
        if (ReviewReport.KIND_MONTH.equals(kind)) {
            JournalSettings.setLastMonthly(context, report.createdAt);
        } else {
            JournalSettings.setLastWeekly(context, report.createdAt);
        }
        context.sendBroadcast(new Intent(JournalSettings.ACTION_JOURNAL_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
        return id;
    }

    private static void notifyReady(Context context, long reportId, String kind) {
        if (reportId <= 0 || !InboxNotifications.shouldPostToShade(context)) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        InboxNotifications.ensureChannels(context);
        Intent open = new Intent(context, JournalReportReaderActivity.class);
        open.putExtra(JournalReportReaderActivity.EXTRA_REPORT_ID, reportId);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, (int) reportId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title = ReviewReport.KIND_MONTH.equals(kind)
                ? context.getString(R.string.inbox_journal_notif_month)
                : context.getString(R.string.inbox_journal_notif_week);
        Notification.Builder builder = new Notification.Builder(context,
                InboxNotifications.CHANNEL_JOURNAL)
                .setSmallIcon(android.R.drawable.ic_menu_agenda)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.inbox_journal_notif_body))
                .setContentIntent(pi)
                .setAutoCancel(true);
        nm.notify(9100 + (ReviewReport.KIND_MONTH.equals(kind) ? 1 : 0), builder.build());
    }
}
