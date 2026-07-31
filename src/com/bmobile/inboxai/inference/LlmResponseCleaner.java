/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Pattern;

/** Trim inbox summaries — up to two clear sentences, no assistant disclaimers. */
public final class LlmResponseCleaner {

    private static final int MAX_WORDS = 80;

    private static final String IM_END = "<|" + "im_end" + "|>";
    private static final String[] CHAT_TOKENS = {
            "<|im_start|>",
            IM_END,
            "<|im_sep|>",
            "<|endoftext|>",
            "<|eot_id|>",
            "<|end_of_turn|>",
            "<start_of_turn>",
            "<end_of_turn>",
            "<|begin_of_text|>",
            "<|system|>",
            "<|user|>",
            "<|assistant|>",
            "<|end|>",
    };

    private static final Pattern STOP_MARKERS = Pattern.compile(
            "(?i)(\\n\\n|\\n)(Question:|Answer:|User:|Human:|Assistant:|"
                    + "Follow-up:|Message:|From:|<\\|im_start\\|>|<\\|im_end\\|>)");

    private static final Pattern LEADING_FILLER = Pattern.compile(
            "(?is)^\\s*(sure!?|okay!?|of course!?|summary:?|here('s| is)[^.!?]*[.!?]\\s*)+");

    private static final Pattern REFUSAL = Pattern.compile(
            "(?i)(as an ai|i'm an ai|i am an ai|i don't have the ability|"
                    + "i do not have the ability|i'm unable|i am unable|"
                    + "i'm sorry|i am sorry|unable to help|cannot browse|"
                    + "don't have the capability|do not have the capability|"
                    + "i'm here to assist|i am here to assist|"
                    + "i'm here to help|i am here to help|here to help you|"
                    + "having trouble downloading|latest version of the software|"
                    + "british english\\.? do not invent)");

    private static final Pattern GENERIC_ASSISTANT = Pattern.compile(
            "(?i)(follow these steps|let me know if you|feel free to ask|"
                    + "i can help you with|happy to help|how can i help|"
                    + "to convert (a |the )?video|to download (a |the )?video|"
                    + "^downloading\\.?$)");

    private static final Pattern PROMPT_ECHO = Pattern.compile(
            "(?i)^\"?From:\\s*[^\\n]{0,40}\\.?$");

    private LlmResponseCleaner() {}

    public static String clean(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "";
        }
        String text = raw.trim();
        for (String token : CHAT_TOKENS) {
            text = text.replace(token, "");
        }
        text = LEADING_FILLER.matcher(text).replaceFirst("").trim();
        java.util.regex.Matcher stop = STOP_MARKERS.matcher(text);
        if (stop.find()) {
            text = text.substring(0, stop.start()).trim();
        }
        text = text.replaceAll("\\s+", " ").trim();
        text = firstSentences(text, 2);
        text = limitWords(text, MAX_WORDS);
        if (isDegenerate(text) || looksLikeLowQuality(text)) {
            return "";
        }
        return ensurePeriod(text);
    }

    public static boolean looksLikeRefusal(String text) {
        return TextUtils.isEmpty(text) || REFUSAL.matcher(text).find();
    }

    /** Prompt echo, assistant filler, or other non-informative one-liners. */
    public static boolean looksLikeLowQuality(String text) {
        if (TextUtils.isEmpty(text)) {
            return true;
        }
        String t = text.trim();
        if (PROMPT_ECHO.matcher(t).find()) {
            return true;
        }
        if (REFUSAL.matcher(t).find() || GENERIC_ASSISTANT.matcher(t).find()) {
            return true;
        }
        if (t.matches("(?i)^(?:I am|I'm) (?:sending|writing|composing) .{0,60}\\.?$")) {
            return true;
        }
        if (t.length() < 12 && !t.contains(":")) {
            return true;
        }
        return false;
    }

    /**
     * True when the model output shares no meaningful overlap with the source message —
     * e.g. SMS about a meeting, summary about "your presentation".
     */
    public static boolean looksUnrelatedToMessage(String summary, String sender, String title,
            String body) {
        if (TextUtils.isEmpty(summary)) {
            return true;
        }
        String message = (safe(body) + " " + safe(title) + " " + safe(sender))
                .toLowerCase(Locale.US);
        if (TextUtils.isEmpty(message.trim())) {
            return false;
        }
        String[] summaryWords = summary.toLowerCase(Locale.US).split("[^a-z0-9']+");
        int hits = 0;
        for (String word : summaryWords) {
            if (word.length() < 4 || isStopWord(word)) {
                continue;
            }
            if (message.contains(word)) {
                hits++;
            }
        }
        if (hits >= 1) {
            return false;
        }
        String senderLower = safe(sender).toLowerCase(Locale.US);
        if (!TextUtils.isEmpty(senderLower) && senderLower.length() >= 3
                && summary.toLowerCase(Locale.US).contains(senderLower)) {
            return false;
        }
        return summaryWords.length >= 3;
    }

    public static boolean looksLikeRedundantCallSummary(String summary, String sender, String title,
            String body) {
        if (TextUtils.isEmpty(summary)) {
            return false;
        }
        String combined = (safe(title) + " " + safe(body)).toLowerCase(Locale.US);
        if (!combined.contains("missed") && !combined.contains("call")) {
            return false;
        }
        String who = !TextUtils.isEmpty(sender) ? sender : title;
        if (TextUtils.isEmpty(who)) {
            return false;
        }
        String lower = summary.toLowerCase(Locale.US);
        String whoLower = who.toLowerCase(Locale.US);
        int count = 0;
        int idx = 0;
        while ((idx = lower.indexOf(whoLower, idx)) >= 0) {
            count++;
            idx += whoLower.length();
        }
        return count >= 2;
    }

    private static boolean isStopWord(String word) {
        switch (word) {
            case "that":
            case "this":
            case "with":
            case "from":
            case "have":
            case "your":
            case "you":
            case "here":
            case "help":
            case "will":
            case "would":
            case "about":
            case "there":
            case "their":
            case "they":
            case "what":
            case "when":
            case "where":
            case "which":
            case "while":
            case "been":
            case "being":
            case "just":
            case "only":
            case "also":
            case "into":
            case "some":
            case "than":
            case "then":
            case "them":
            case "these":
            case "those":
                return true;
            default:
                return false;
        }
    }

    /** Keep up to {@code maxSentences} complete sentences so summaries are not cut mid-thought. */
    private static String firstSentences(String text, int maxSentences) {
        if (TextUtils.isEmpty(text) || maxSentences <= 0) {
            return text;
        }
        int found = 0;
        int end = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?') {
                found++;
                end = i;
                if (found >= maxSentences) {
                    break;
                }
            }
        }
        if (end >= 8) {
            return text.substring(0, end + 1).trim();
        }
        return text.trim();
    }

    private static String limitWords(String text, int maxWords) {
        String[] words = text.trim().split("\\s+");
        if (words.length <= maxWords) {
            return text.trim();
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < maxWords; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(words[i]);
        }
        return sb.toString().trim();
    }

    private static String ensurePeriod(String text) {
        if (TextUtils.isEmpty(text)) {
            return text;
        }
        if (text.endsWith(".") || text.endsWith("!") || text.endsWith("?")) {
            return text;
        }
        return text + ".";
    }

    private static boolean isDegenerate(String text) {
        if (TextUtils.isEmpty(text)) {
            return true;
        }
        String compact = text.replaceAll("\\s+", "");
        if (compact.length() < 4) {
            return true;
        }
        if (compact.matches("(?i)(.)\\1{4,}")) {
            return true;
        }
        long distinct = compact.toLowerCase(Locale.UK).chars().distinct().count();
        return distinct <= 1 && compact.length() >= 4;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
