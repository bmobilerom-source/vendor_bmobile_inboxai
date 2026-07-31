/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

import java.util.List;
import java.util.concurrent.TimeUnit;

public final class InboxOverlayCoalescer {

    private static String sActiveThreadKey;
    private static long sActiveThreadAt;

    private InboxOverlayCoalescer() {}

    public static MessageRecord mergeIfSameThread(android.content.Context context,
            MessageRecord incoming) {
        if (incoming == null || TextUtils.isEmpty(incoming.threadKey)) {
            return incoming;
        }
        long now = System.currentTimeMillis();
        if (incoming.threadKey.equals(sActiveThreadKey)
                && now - sActiveThreadAt < TimeUnit.MINUTES.toMillis(5)) {
            return buildGrouped(context, incoming);
        }
        if (sActiveThreadKey != null && incoming.threadKey.equals(sActiveThreadKey)) {
            return buildGrouped(context, incoming);
        }
        List<MessageRecord> recent = new MessageStore(context).queryByThread(incoming.threadKey,
                now - TimeUnit.MINUTES.toMillis(5));
        if (recent.size() <= 1) {
            sActiveThreadKey = incoming.threadKey;
            sActiveThreadAt = now;
            return incoming;
        }
        sActiveThreadKey = incoming.threadKey;
        sActiveThreadAt = now;
        return buildGrouped(context, incoming, recent.size());
    }

    public static void clearActive() {
        sActiveThreadKey = null;
        sActiveThreadAt = 0L;
    }

    private static MessageRecord buildGrouped(android.content.Context context,
            MessageRecord incoming) {
        List<MessageRecord> recent = new MessageStore(context).queryByThread(incoming.threadKey,
                System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(5));
        return buildGrouped(context, incoming, recent.size());
    }

    private static MessageRecord buildGrouped(android.content.Context context,
            MessageRecord incoming, int count) {
        MessageRecord grouped = incoming;
        String who = !TextUtils.isEmpty(incoming.sender) ? incoming.sender : incoming.title;
        grouped.summary = who + " (" + count + "): " + incoming.summary;
        return grouped;
    }
}
