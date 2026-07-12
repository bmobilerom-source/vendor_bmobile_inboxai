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
        public String threadsBlock;
        public String dailyBlock;
        public String flagsBlock;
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

        List<OffensiveHit> hits = journal.queryHits(start, 40);
        StringBuilder hitsSb = new StringBuilder();
        Map<String, Integer> byWord = new LinkedHashMap<>();
        Map<String, Integer> byWordOut = new LinkedHashMap<>();
        for (OffensiveHit hit : hits) {
            Integer n = byWord.get(hit.word);
            byWord.put(hit.word, n == null ? 1 : n + 1);
            if (MessageRecord.DIRECTION_OUT.equals(hit.direction)) {
                Integer o = byWordOut.get(hit.word);
                byWordOut.put(hit.word, o == null ? 1 : o + 1);
            }
            if (hitsSb.length() < 1600) {
                if (hitsSb.length() > 0) {
                    hitsSb.append('\n');
                }
                hitsSb.append("• [").append(TextUtils.isEmpty(hit.direction) ? "IN" : hit.direction)
                        .append("] ").append(hit.word)
                        .append(" — ").append(safe(hit.sender))
                        .append(" / ").append(labelForPackage(pm, hit.packageName));
                if (JournalSettings.includeSnippets(context) && !TextUtils.isEmpty(hit.snippet)) {
                    hitsSb.append(" (").append(hit.snippet).append(')');
                }
            }
        }
        if (hits.isEmpty()) {
            pack.hitsBlock = "• No offensive-word hits in this period";
        } else {
            StringBuilder summary = new StringBuilder();
            summary.append("Received hits: ").append(pack.hitIn)
                    .append(" · Sent hits: ").append(pack.hitOut).append('\n');
            summary.append("Words overall: ").append(joinCounts(byWord)).append('\n');
            if (!byWordOut.isEmpty()) {
                summary.append("Words in sent messages: ").append(joinCounts(byWordOut))
                        .append('\n');
            }
            pack.hitsBlock = summary.append(hitsSb).toString();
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
            threadsSb.append("• [").append(dir).append("] ").append(t.combinedSummary);
            shown++;
        }
        pack.threadsBlock = threadsSb.length() > 0 ? threadsSb.toString()
                : "• No thread summaries yet";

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

        String title = ReviewReport.KIND_MONTH.equals(kind)
                ? "30-day safety review" : "7-day safety review";
        StringBuilder full = new StringBuilder();
        full.append(title).append('\n').append(range).append("\n\n");
        full.append("Overview\n").append(pack.statsBlock).append("\n\n");
        full.append("Received vs sent\n")
                .append("• Received: ").append(pack.inCount).append('\n')
                .append("• Sent: ").append(pack.outCount).append('\n')
                .append("• Sent share: ")
                .append(String.format(Locale.US, "%.0f", outShare)).append("%\n\n");
        full.append("Daily pattern\n").append(pack.dailyBlock).append("\n\n");
        full.append("Volume by app\n").append(pack.appsBlock).append("\n\n");
        full.append("Received from\n").append(pack.receivedFromBlock).append("\n\n");
        full.append("Sent to\n").append(pack.sentToBlock).append("\n\n");
        full.append("Language hits (received and sent)\n").append(pack.hitsBlock).append("\n\n");
        full.append("Risk flags\n").append(pack.flagsBlock).append("\n\n");
        full.append("Notable threads\n").append(pack.threadsBlock).append("\n\n");
        full.append("What to check\n")
                .append("• Review language hits list (especially SENT)\n")
                .append("• Check top contacts on busy days\n")
                .append("• Confirm scoped apps still match what the child uses\n");
        pack.fullText = full.toString();
        return pack;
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
                    .append(": ").append(a.count);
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

    static String labelForPackage(PackageManager pm, String packageName) {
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
