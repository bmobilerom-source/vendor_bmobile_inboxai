/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.text.TextUtils;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.inference.LlmResponseCleaner;
import com.bmobile.inboxai.inference.ReplyPromptBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Suggested replies for the summary card — heuristic immediately, optional LLM upgrade.
 * Tap copies to clipboard only (never auto-sends).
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
        String[] quick = heuristic(record);
        callback.onReplies(quick);
        Context app = context.getApplicationContext();
        int mode = ModelStorage.resolveInferenceMode(app, InboxModelSettings.getModelMode(app));
        if (mode == InboxModelSettings.MODE_NONE) {
            return;
        }
        if (InboxSettings.SOURCE_CALL.equals(record.sourceType)) {
            return;
        }
        InboxLlamaRuntime.getInstance().suggestReplies(app, mode, record.sender, record.title,
                record.rawBody, new InboxLlamaRuntime.SummarizeCallback() {
                    @Override
                    public void onComplete(String text) {
                        String[] parsed = parseTwoLines(text);
                        if (parsed.length > 0) {
                            callback.onReplies(parsed);
                        }
                    }

                    @Override
                    public void onError(String message) {
                        // Keep heuristic replies.
                    }
                });
    }

    static String[] parseTwoLines(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return new String[0];
        }
        String cleaned = LlmResponseCleaner.clean(raw);
        if (TextUtils.isEmpty(cleaned)) {
            cleaned = raw.trim();
        }
        String[] lines = cleaned.split("[\\r\\n]+");
        List<String> out = new ArrayList<>(2);
        for (String line : lines) {
            String t = line.trim()
                    .replaceFirst("^[\\d]+[.)\\-]\\s*", "")
                    .replaceAll("^[\"']|[\"']$", "")
                    .trim();
            if (t.length() < 2 || t.length() > 80) {
                continue;
            }
            if (LlmResponseCleaner.looksLikeRefusal(t)
                    || LlmResponseCleaner.looksLikeLowQuality(t)) {
                continue;
            }
            out.add(t);
            if (out.size() >= 2) {
                break;
            }
        }
        if (out.isEmpty() && cleaned.length() >= 2 && cleaned.length() <= 80
                && !cleaned.contains("\n")) {
            out.add(cleaned);
        }
        return out.toArray(new String[0]);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
