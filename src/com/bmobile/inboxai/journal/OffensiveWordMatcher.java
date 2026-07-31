/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.text.TextUtils;

import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.OffensiveHit;
import com.bmobile.inboxai.ingest.PrivacyFilter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local offensive-word matcher for parent journal. */
public final class OffensiveWordMatcher {

    public static final class Match {
        public final String word;
        public final String snippet;

        Match(String word, String snippet) {
            this.word = word;
            this.snippet = snippet;
        }
    }

    private OffensiveWordMatcher() {}

    public static List<Match> findMatches(android.content.Context context, String title,
            String body) {
        JournalStore store = new JournalStore(context);
        List<String> words = store.getEnabledWords();
        List<Match> out = new ArrayList<>();
        if (words.isEmpty()) {
            return out;
        }
        String hay = ((title == null ? "" : title) + " " + (body == null ? "" : body))
                .toLowerCase(Locale.US);
        if (TextUtils.isEmpty(hay.trim())) {
            return out;
        }
        for (String word : words) {
            if (TextUtils.isEmpty(word)) {
                continue;
            }
            String needle = word.toLowerCase(Locale.US);
            if (hay.contains(needle)) {
                out.add(new Match(needle, redactSnippet(hay, needle)));
            }
        }
        return out;
    }

    public static OffensiveHit toHit(Match match, long messageId, long timestamp,
            String packageName, String sender, String direction) {
        OffensiveHit hit = new OffensiveHit();
        hit.timestamp = timestamp;
        hit.word = match.word;
        hit.packageName = packageName;
        hit.sender = sender;
        hit.direction = TextUtils.isEmpty(direction) ? "IN" : direction;
        hit.messageId = messageId;
        hit.snippet = match.snippet;
        return hit;
    }

    /** @deprecated use {@link #toHit(Match, long, long, String, String, String)} */
    public static OffensiveHit toHit(Match match, long messageId, long timestamp,
            String packageName, String sender) {
        return toHit(match, messageId, timestamp, packageName, sender, "IN");
    }

    private static String redactSnippet(String hay, String word) {
        int idx = hay.indexOf(word);
        if (idx < 0) {
            return "[" + word + "]";
        }
        int start = Math.max(0, idx - 24);
        int end = Math.min(hay.length(), idx + word.length() + 24);
        String snippet = hay.substring(start, end).replace('\n', ' ').trim();
        // Keep the matched word visible; redact digits that look like OTPs nearby.
        snippet = PrivacyFilter.redactForStorage(snippet);
        if (snippet.length() > 80) {
            snippet = snippet.substring(0, 77) + "…";
        }
        return snippet;
    }

    /** Boosts urgency when any enabled word matches. */
    public static boolean matchesAny(android.content.Context context, String title, String body) {
        return !findMatches(context, title, body).isEmpty();
    }
}
