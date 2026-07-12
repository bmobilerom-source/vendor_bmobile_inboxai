/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.DigestPromptBuilder;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.inference.LlmResponseCleaner;

import java.util.List;

/** Builds heuristic or LLM morning/evening digest text. */
public final class InboxDigestBuilder {

    public interface Callback {
        void onComplete(String digestText);
    }

    private static final int DIGEST_LINE_LIMIT = 12;

    private InboxDigestBuilder() {}

    public static void build(Context context, long sinceMs, Callback callback) {
        if (callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        String heuristic = buildHeuristic(app, sinceMs);
        int mode = ModelStorage.resolveInferenceMode(app, InboxModelSettings.getModelMode(app));
        if (mode == InboxModelSettings.MODE_NONE) {
            callback.onComplete(heuristic);
            return;
        }
        String lines = buildDigestLines(app, sinceMs);
        if (TextUtils.isEmpty(lines)) {
            callback.onComplete(heuristic);
            return;
        }
        InboxLlamaRuntime.getInstance().summarizeDigest(app, mode, lines,
                new InboxLlamaRuntime.SummarizeCallback() {
                    @Override
                    public void onComplete(String summary) {
                        String text = summary;
                        if (LlmResponseCleaner.looksLikeRefusal(text)
                                || LlmResponseCleaner.looksLikeLowQuality(text)
                                || TextUtils.isEmpty(text)) {
                            text = heuristic;
                        }
                        callback.onComplete(text);
                    }

                    @Override
                    public void onError(String message) {
                        callback.onComplete(heuristic);
                    }
                });
    }

    public static String buildHeuristic(Context context, long sinceMs) {
        MessageStore store = new MessageStore(context);
        int[] buckets = store.countDigestBuckets(sinceMs);
        int action = buckets[0];
        int calls = buckets[1];
        int low = buckets[2];
        if (action == 0 && calls == 0 && low == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (action > 0) {
            sb.append(action).append(action == 1 ? " needs reply" : " need reply");
        }
        if (calls > 0) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(calls).append(calls == 1 ? " missed call" : " missed calls");
        }
        if (low > 0) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(low).append(" low priority");
        }
        List<MessageRecord> top = store.queryDigestRecords(sinceMs, 3);
        for (MessageRecord record : top) {
            if (record.urgency >= MessageRecord.URGENCY_ACTION) {
                sb.append("\n• ").append(record.summary);
            }
        }
        return sb.toString().trim();
    }

    private static String buildDigestLines(Context context, long sinceMs) {
        List<MessageRecord> records = new MessageStore(context).queryDigestRecords(
                sinceMs, DIGEST_LINE_LIMIT);
        if (records.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessageRecord record : records) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("- ");
            if (record.urgency >= MessageRecord.URGENCY_ACTION) {
                sb.append("[needs reply] ");
            }
            sb.append(record.summary);
        }
        return sb.toString();
    }
}
