/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.database.OffensiveHit;
import com.bmobile.inboxai.database.ReviewReport;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Gathers period facts for parent reviews — volume, in/out, contacts, offensive words, threads.
 * AI analyses this pack at report time (not per-message).
 */
public final class JournalFactPackBuilder {

    public static final class FactPack {
        public String kind;
        public long periodStart;
        public long periodEnd;
        public int totalMessages;
        public int inCount;
        public int outCount;
        public int urgentCount;
        public int hitCount;
        public int hitIn;
        public int hitOut;
        public int appCount;
        public int wordsWatched;
        public String busiestDay;
        public int busiestDayCount;
        public String statsBlock;
        public String appsBlock;
        public String receivedFromBlock;
        public String sentToBlock;
        public String hitsBlock;
        /** Compact word×count line for the review UI. */
        public String hitsSummaryBlock;
        /** Flagged SENT messages with sender (parent priority). */
        public String flaggedOutBlock;
        /** Flagged RECEIVED messages with sender. */
        public String flaggedInBlock;
        public String threadsBlock;
        /** Recent messages with sender on every line (print/export). */
        public String messagesBlock;
        public String attentionBlock;
        public String dailyBlock;
        public String flagsBlock;
        /** Short parent-facing narrative (no raw appendix dump). */
        public String narrativeText;
        public String fullText;
    }

    private JournalFactPackBuilder() {}

    public static FactPack build(Context context, String kind) {
        long end = System.currentTimeMillis();
        long start = ReviewReport.KIND_MONTH.equals(kind)
                ? end - TimeUnit.DAYS.toMillis(30)
                : end - TimeUnit.DAYS.toMillis(7);
        return build(context, kind, start, end);
    }

    public static FactPack build(Context context, String kind, long start, long end) {
        JournalStore journal = new JournalStore(context);
        MessageStore messages = new MessageStore(context);
        FactPack pack = new FactPack();
        pack.kind = kind;
        pack.periodStart = start;
        pack.periodEnd = end;
        pack.totalMessages = journal.totalMessages(start);
        int[] inOut = journal.countInOut(start);
        pack.inCount = inOut[0];
        pack.outCount = inOut[1];
        pack.urgentCount = journal.urgentCount(start);
        pack.hitCount = journal.countHits(start);
        pack.hitIn = journal.countHitsDirection(start, MessageRecord.DIRECTION_IN);
        pack.hitOut = journal.countHitsDirection(start, MessageRecord.DIRECTION_OUT);

        List<JournalStore.AppCount> apps = journal.queryTopApps(start, 12);
        pack.appCount = apps.size();
        PackageManager pm = context.getPackageManager();
        pack.appsBlock = formatAppCounts(pm, apps, "No scoped app activity");

        pack.receivedFromBlock = formatContactCounts(
                journal.queryTopContacts(start, MessageRecord.DIRECTION_IN, 12),
                "No received contacts");
        pack.sentToBlock = formatContactCounts(
                journal.queryTopContacts(start, MessageRecord.DIRECTION_OUT, 12),
                "No sent contacts yet");

        List<JournalStore.DayCount> days = journal.queryDayCounts(start, end);
        StringBuilder daily = new StringBuilder();
        int maxDay = 0;
        String maxDayKey = "";
        for (JournalStore.DayCount d : days) {
            if (d.count > maxDay) {
                maxDay = d.count;
                maxDayKey = d.dayKey;
            }
            if (d.count <= 0 && d.hitCount <= 0 && d.urgentCount <= 0) {
                continue; // skip empty days in the report
            }
            if (daily.length() > 0) {
                daily.append('\n');
            }
            daily.append("• ").append(d.dayKey)
                    .append(": ").append(d.count).append(" msgs")
                    .append(" · hits ").append(d.hitCount)
                    .append(" · urgent ").append(d.urgentCount);
        }
        pack.dailyBlock = daily.length() > 0 ? daily.toString() : "• No daily activity";
        pack.busiestDay = maxDayKey;
        pack.busiestDayCount = maxDay;

        int enabledWords = 0;
        for (JournalStore.WordEntry w : journal.getWords()) {
            if (w.enabled) {
                enabledWords++;
            }
        }
        pack.wordsWatched = enabledWords;

        List<OffensiveHit> hits = journal.queryHits(start, 60);
        StringBuilder hitsSb = new StringBuilder();
        StringBuilder flaggedOut = new StringBuilder();
        StringBuilder flaggedIn = new StringBuilder();
        Map<String, Integer> byWord = new LinkedHashMap<>();
        Map<String, Integer> byWordOut = new LinkedHashMap<>();
        int outListed = 0;
        int inListed = 0;
        for (OffensiveHit hit : hits) {
            Integer n = byWord.get(hit.word);
            byWord.put(hit.word, n == null ? 1 : n + 1);
            boolean isOut = MessageRecord.DIRECTION_OUT.equals(hit.direction);
            if (isOut) {
                Integer o = byWordOut.get(hit.word);
                byWordOut.put(hit.word, o == null ? 1 : o + 1);
            }
            String line = formatHitLine(pm, hit, context);
            if (hitsSb.length() < 2400) {
                if (hitsSb.length() > 0) {
                    hitsSb.append('\n');
                }
                hitsSb.append(line);
            }
            if (isOut && outListed < 20) {
                if (flaggedOut.length() > 0) {
                    flaggedOut.append('\n');
                }
                flaggedOut.append(line);
                outListed++;
            } else if (!isOut && inListed < 20) {
                if (flaggedIn.length() > 0) {
                    flaggedIn.append('\n');
                }
                flaggedIn.append(line);
                inListed++;
            }
        }
        if (hits.isEmpty()) {
            pack.hitsSummaryBlock = "0 flagged  ·  sent 0  ·  received 0";
            pack.hitsBlock = "• No offensive-word hits in this period";
            pack.flaggedOutBlock = "• None sent";
            pack.flaggedInBlock = "• None received";
        } else {
            StringBuilder summaryUi = new StringBuilder();
            summaryUi.append(pack.hitCount).append(" flagged  ·  sent ")
                    .append(pack.hitOut).append("  ·  received ").append(pack.hitIn);
            if (!byWordOut.isEmpty()) {
                summaryUi.append("\n\nSent words: ").append(joinCounts(byWordOut));
            }
            if (!byWord.isEmpty()) {
                summaryUi.append("\nAll words: ").append(joinCounts(byWord));
            }
            pack.hitsSummaryBlock = summaryUi.toString();
            StringBuilder summary = new StringBuilder();
            summary.append("Sent hits: ").append(pack.hitOut)
                    .append(" · Received hits: ").append(pack.hitIn)
                    .append(" · Total: ").append(pack.hitCount).append('\n');
            if (!byWordOut.isEmpty()) {
                summary.append("Words in sent messages: ").append(joinCounts(byWordOut))
                        .append('\n');
            }
            summary.append("Words overall: ").append(joinCounts(byWord)).append('\n');
            pack.hitsBlock = summary.append(hitsSb).toString();
            pack.flaggedOutBlock = flaggedOut.length() > 0 ? flaggedOut.toString()
                    : "• None sent";
            pack.flaggedInBlock = flaggedIn.length() > 0 ? flaggedIn.toString()
                    : "• None received";
        }

        if (pack.urgentCount > 0) {
            pack.attentionBlock = pack.urgentCount
                    + " message(s) scored as needing attention in this period.\n"
                    + "Check urgent threads and any sent language hits first.";
        } else {
            pack.attentionBlock = "No attention-scored items in this period.";
        }

        MessageStore.FeedQuery q = new MessageStore.FeedQuery();
        q.sinceMs = start;
        q.limit = 50;
        q.hideHandled = false;
        q.hideSnoozed = false;
        List<MessageStore.ThreadRollup> threads = messages.queryGrouped(q);
        StringBuilder threadsSb = new StringBuilder();
        int shown = 0;
        for (MessageStore.ThreadRollup t : threads) {
            if (shown >= 14) {
                break;
            }
            if (t.latest == null || TextUtils.isEmpty(t.combinedSummary)) {
                continue;
            }
            if (threadsSb.length() > 0) {
                threadsSb.append('\n');
            }
            String dir = MessageRecord.DIRECTION_OUT.equals(t.latest.direction) ? "OUT" : "IN";
            String who = !TextUtils.isEmpty(t.latest.sender) ? t.latest.sender
                    : (!TextUtils.isEmpty(t.latest.title) ? t.latest.title : "Unknown");
            String summary = t.latest.summary;
            if (TextUtils.isEmpty(summary)) {
                summary = t.combinedSummary;
            }
            // Always print sender on its own so export/print never hides who messaged.
            threadsSb.append("• [").append(dir).append("] Sender: ").append(who);
            if (t.count > 1) {
                threadsSb.append(" (").append(t.count).append(" msgs)");
            }
            threadsSb.append(" — ").append(summary);
            shown++;
        }
        pack.threadsBlock = threadsSb.length() > 0 ? threadsSb.toString()
                : "• No thread summaries yet";

        // Recent messages for print/export — each line includes sender.
        MessageStore.FeedQuery mq = new MessageStore.FeedQuery();
        mq.sinceMs = start;
        mq.limit = 40;
        mq.hideHandled = false;
        mq.hideSnoozed = false;
        List<MessageRecord> recent = messages.queryFeed(mq);
        StringBuilder msgSb = new StringBuilder();
        SimpleDateFormat msgDf = new SimpleDateFormat("d MMM HH:mm", Locale.getDefault());
        for (MessageRecord r : recent) {
            if (msgSb.length() > 0) {
                msgSb.append('\n');
            }
            String dir = MessageRecord.DIRECTION_OUT.equals(r.direction) ? "OUT" : "IN";
            String who = !TextUtils.isEmpty(r.sender) ? r.sender
                    : (!TextUtils.isEmpty(r.title) ? r.title : "Unknown");
            String line = !TextUtils.isEmpty(r.summary) ? r.summary : safe(r.rawBody);
            if (line.length() > 160) {
                line = line.substring(0, 157) + "…";
            }
            msgSb.append("• ").append(msgDf.format(new Date(r.timestamp)))
                    .append(" [").append(dir).append("] Sender: ").append(who)
                    .append(" — ").append(line);
        }
        pack.messagesBlock = msgSb.length() > 0 ? msgSb.toString()
                : "• No messages in this period";

        SimpleDateFormat df = new SimpleDateFormat("d MMM", Locale.getDefault());
        String range = df.format(new Date(start)) + " – " + df.format(new Date(end));
        float hitRate = pack.totalMessages > 0
                ? (100f * pack.hitCount / pack.totalMessages) : 0f;
        float outShare = pack.totalMessages > 0
                ? (100f * pack.outCount / pack.totalMessages) : 0f;
        pack.statsBlock = "Period: " + range + "\n"
                + "Total messages: " + pack.totalMessages
                + " (received " + pack.inCount + " · sent " + pack.outCount
                + " · sent share " + String.format(Locale.US, "%.0f", outShare) + "%)\n"
                + "Needs attention: " + pack.urgentCount + "\n"
                + "Language hits: " + pack.hitCount
                + " (received " + pack.hitIn + " · sent " + pack.hitOut
                + " · hit rate " + String.format(Locale.US, "%.1f", hitRate) + "%)\n"
                + "Apps watched: " + pack.appCount + "\n"
                + "Offensive words enabled: " + pack.wordsWatched + "\n"
                + "Busiest day: "
                + (TextUtils.isEmpty(pack.busiestDay) ? "n/a"
                : pack.busiestDay + " (" + pack.busiestDayCount + " messages)");

        StringBuilder flags = new StringBuilder();
        if (pack.hitOut > 0) {
            flags.append("• Sent messages include flagged language (").append(pack.hitOut)
                    .append(" hits)\n");
        }
        if (pack.hitIn > 0) {
            flags.append("• Received flagged language (").append(pack.hitIn).append(" hits)\n");
        }
        if (pack.outCount > pack.inCount && pack.totalMessages >= 5) {
            flags.append("• More messages sent than received in this period\n");
        }
        if (pack.urgentCount > 0) {
            flags.append("• ").append(pack.urgentCount)
                    .append(" items scored as needing attention\n");
        }
        if (pack.busiestDayCount >= 20) {
            flags.append("• Heavy messaging day: ").append(pack.busiestDay)
                    .append(" (").append(pack.busiestDayCount).append(")\n");
        }
        if (pack.totalMessages == 0) {
            flags.append("• No scoped messages stored for this period\n");
        }
        if (flags.length() == 0) {
            flags.append("• No automatic risk flags for this period\n");
        }
        pack.flagsBlock = flags.toString().trim();

        pack.narrativeText = buildNarrative(pack, outShare, hitRate);

        String title = ReviewReport.KIND_MONTH.equals(kind)
                ? "30-day safety review" : "7-day safety review";
        // Export / share text — scannable figures first, details after.
        StringBuilder full = new StringBuilder();
        full.append(title).append('\n').append(range).append("\n\n");
        full.append("FIGURES\n");
        full.append("Messages ").append(pack.totalMessages)
                .append("   In ").append(pack.inCount)
                .append("   Out ").append(pack.outCount).append('\n');
        full.append("Attention ").append(pack.urgentCount)
                .append("   Hits ").append(pack.hitCount)
                .append(" (sent ").append(pack.hitOut)
                .append(" · received ").append(pack.hitIn).append(')')
                .append("   Apps ").append(pack.appCount).append('\n');
        full.append("Sent share ").append(String.format(Locale.US, "%.0f", outShare)).append('%');
        if (!TextUtils.isEmpty(pack.busiestDay)) {
            full.append("   Busiest ").append(pack.busiestDay)
                    .append(" (").append(pack.busiestDayCount).append(')');
        }
        full.append("\n\nWATCH-OUTS\n").append(pack.flagsBlock).append("\n\n");
        full.append("ATTENTION\n").append(pack.attentionBlock).append("\n\n");
        full.append("APPS (total · received · sent · hits)\n").append(pack.appsBlock).append("\n\n");
        full.append("RECEIVED FROM\n").append(pack.receivedFromBlock).append("\n\n");
        full.append("SENT TO\n").append(pack.sentToBlock).append("\n\n");
        full.append("LANGUAGE SUMMARY\n").append(pack.hitsSummaryBlock).append("\n\n");
        full.append("FLAGGED SENT (with sender)\n").append(pack.flaggedOutBlock).append("\n\n");
        full.append("FLAGGED RECEIVED (with sender)\n").append(pack.flaggedInBlock).append("\n\n");
        full.append("DAY BY DAY\n").append(pack.dailyBlock).append("\n\n");
        full.append("THREADS (with sender)\n").append(pack.threadsBlock).append("\n\n");
        full.append("MESSAGES (with sender)\n").append(pack.messagesBlock).append('\n');
        pack.fullText = full.toString();
        return pack;
    }

    private static String buildNarrative(FactPack pack, float outShare, float hitRate) {
        StringBuilder n = new StringBuilder();
        if (pack.totalMessages == 0) {
            return "No scoped messages were stored for this period. "
                    + "Confirm apps are allowed and monitoring is on.";
        }
        n.append(pack.totalMessages).append(" messages in the period (")
                .append(pack.inCount).append(" received, ")
                .append(pack.outCount).append(" sent");
        if (outShare >= 1f) {
            n.append(", ").append(String.format(Locale.US, "%.0f", outShare))
                    .append("% sent");
        }
        n.append(").\n\n");
        if (pack.hitCount > 0) {
            n.append("Language watchlist matched ").append(pack.hitCount)
                    .append(" time(s) — ")
                    .append(pack.hitIn).append(" received, ")
                    .append(pack.hitOut).append(" sent")
                    .append(" (hit rate ")
                    .append(String.format(Locale.US, "%.1f", hitRate)).append("%).\n");
            if (pack.hitOut > 0) {
                n.append("Sent hits deserve a closer look first.\n");
            }
            n.append('\n');
        } else {
            n.append("No watchlist language hits in this period.\n\n");
        }
        if (pack.urgentCount > 0) {
            n.append(pack.urgentCount)
                    .append(" item(s) scored as needing attention.\n\n");
        }
        if (!TextUtils.isEmpty(pack.busiestDay) && pack.busiestDayCount > 0) {
            n.append("Busiest day: ").append(pack.busiestDay)
                    .append(" (").append(pack.busiestDayCount).append(" messages).\n\n");
        }
        n.append("Suggested checks:\n");
        n.append("• Sent language hits and top “sent to” contacts\n");
        n.append("• Busy days vs unusual contacts\n");
        n.append("• That scoped apps still match what is in use");
        return n.toString().trim();
    }

    /** Strip legacy appendix / title wrappers so the UI shows only parent prose. */
    public static String extractNarrative(String body, FactPack pack) {
        if (TextUtils.isEmpty(body)) {
            return pack != null ? pack.narrativeText : "";
        }
        String text = body.trim();
        int appendix = indexOfIgnoreCase(text, "\n---\n");
        if (appendix < 0) {
            appendix = indexOfIgnoreCase(text, "\nAppendix");
        }
        if (appendix < 0) {
            appendix = indexOfIgnoreCase(text, "\nFIGURES\n");
        }
        if (appendix < 0) {
            appendix = indexOfIgnoreCase(text, "\nOverview\n");
        }
        if (appendix > 0) {
            text = text.substring(0, appendix).trim();
        }
        // Drop leading title line when present.
        if (text.regionMatches(true, 0, "7-day safety review", 0, 19)
                || text.regionMatches(true, 0, "30-day safety review", 0, 20)) {
            int nl = text.indexOf('\n');
            if (nl > 0) {
                text = text.substring(nl + 1).trim();
            }
        }
        if (TextUtils.isEmpty(text) && pack != null) {
            return pack.narrativeText;
        }
        return text;
    }

    private static int indexOfIgnoreCase(String hay, String needle) {
        return hay.toLowerCase(Locale.US).indexOf(needle.toLowerCase(Locale.US));
    }

    private static String formatHitLine(PackageManager pm, OffensiveHit hit, Context context) {
        String dir = TextUtils.isEmpty(hit.direction) ? "IN" : hit.direction;
        StringBuilder line = new StringBuilder();
        line.append("• [").append(dir).append("] ").append(hit.word)
                .append(" — Sender: ").append(safe(hit.sender))
                .append(" · ").append(labelForPackage(pm, hit.packageName));
        if (JournalSettings.includeSnippets(context) && !TextUtils.isEmpty(hit.snippet)) {
            line.append(" (").append(hit.snippet).append(')');
        }
        return line.toString();
    }

    private static String formatAppCounts(PackageManager pm, List<JournalStore.AppCount> apps,
            String empty) {
        if (apps == null || apps.isEmpty()) {
            return "• " + empty;
        }
        StringBuilder sb = new StringBuilder();
        for (JournalStore.AppCount a : apps) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("• ").append(labelForPackage(pm, a.packageName))
                    .append(": ").append(a.count)
                    .append("  (in ").append(a.inCount)
                    .append(" · out ").append(a.outCount);
            if (a.hitCount > 0) {
                sb.append(" · hits ").append(a.hitCount);
            }
            sb.append(')');
        }
        return sb.toString();
    }

    private static String formatContactCounts(List<JournalStore.AppCount> contacts, String empty) {
        if (contacts == null || contacts.isEmpty()) {
            return "• " + empty;
        }
        StringBuilder sb = new StringBuilder();
        for (JournalStore.AppCount a : contacts) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("• ").append(safe(a.packageName)).append(": ").append(a.count);
        }
        return sb.toString();
    }

    private static String joinCounts(Map<String, Integer> map) {
        StringBuilder summary = new StringBuilder();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (summary.length() > 0) {
                summary.append(", ");
            }
            summary.append(e.getKey()).append("×").append(e.getValue());
        }
        return summary.toString();
    }

    public static String labelForPackage(PackageManager pm, String packageName) {
        if (TextUtils.isEmpty(packageName) || "sms".equals(packageName)) {
            return "SMS";
        }
        try {
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(info);
            if (!TextUtils.isEmpty(label)) {
                return label.toString();
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return packageName;
    }

    private static String safe(String value) {
        return TextUtils.isEmpty(value) ? "Unknown" : value;
    }
}
