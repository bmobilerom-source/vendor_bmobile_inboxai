/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

public final class SummaryPromptBuilder {

    private static final String SYSTEM =
            "You summarise messages for a parent. Write one or two clear sentences. "
                    + "Include who sent it, the main point, and any time, place, or action needed. "
                    + "Keep names, numbers, and key details. Do not invent facts. "
                    + "No greetings, no disclaimers, no mention of AI. British English.";

    private static final int MAX_MESSAGE_CHARS = 900;

    private SummaryPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String sender,
            String title, String body) {
        String from = sender != null && !sender.isEmpty() ? sender : title;
        String content = body != null ? body.trim() : "";
        if (content.isEmpty()) {
            content = title != null ? title : "";
        }
        if (content.length() > MAX_MESSAGE_CHARS) {
            content = content.substring(0, MAX_MESSAGE_CHARS - 3) + "...";
        }
        String user = "From: " + from + "\nMessage: " + content
                + "\nWrite a complete parent-friendly summary:";
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
