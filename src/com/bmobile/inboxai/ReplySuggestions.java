/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;

import com.bmobile.inboxai.database.MessageRecord;

import java.util.Locale;

/**
 * Suggested replies for the summary card — heuristic only (tap copies; never auto-sends).
 */
public final class ReplySuggestions {

    public interface Callback {
        void onReplies(String[] replies);
    }

    private ReplySuggestions() {}

    public static String[] heuristic(MessageRecord record) {
        if (record == null) {
            return new String[] {"Thanks", "I'll reply soon"};
        }
        if (InboxSettings.SOURCE_CALL.equals(record.sourceType)) {
            return new String[] {"I'll call you back", "Sorry I missed you"};
        }
        String combined = (safe(record.title) + " " + safe(record.rawBody)
                + " " + safe(record.summary)).toLowerCase(Locale.US);
        if (combined.contains("otp") || combined.contains("verification code")
                || combined.contains("one-time")) {
            return new String[0];
        }
        if (combined.contains("?")) {
            if (combined.contains("when") || combined.contains("what time")) {
                return new String[] {"What time works for you?", "I'll confirm shortly"};
            }
            if (combined.contains("can you") || combined.contains("could you")
                    || combined.contains("are you")) {
                return new String[] {"Yes", "Not today — can we do another time?"};
            }
            return new String[] {"Yes", "Let me check and reply"};
        }
        if (combined.contains("thank") || combined.contains("thanks")) {
            return new String[] {"You're welcome", "Happy to help"};
        }
        if (record.urgency >= MessageRecord.URGENCY_ACTION) {
            return new String[] {"Got it — on it", "I'll reply properly soon"};
        }
        return new String[] {"Thanks", "I'll get back to you"};
    }

    public static void loadAsync(Context context, MessageRecord record, Callback callback) {
        if (callback == null || record == null) {
            return;
        }
        callback.onReplies(heuristic(record));
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
