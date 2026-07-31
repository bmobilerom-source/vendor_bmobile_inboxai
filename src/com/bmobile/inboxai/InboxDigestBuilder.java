/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

import java.util.List;

/** Builds heuristic morning/evening digest text from stored summaries. */
public final class InboxDigestBuilder {

    public interface Callback {
        void onComplete(String digestText);
    }

    private InboxDigestBuilder() {}

    public static void build(Context context, long sinceMs, Callback callback) {
        if (callback == null) {
            return;
        }
        callback.onComplete(buildHeuristic(context.getApplicationContext(), sinceMs));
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
}
