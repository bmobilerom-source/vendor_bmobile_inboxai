/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

/** Offline prompt for two short copy-to-clipboard reply drafts. */
public final class ReplyPromptBuilder {

    private static final String SYSTEM =
            "You suggest short text-message replies for a parent. "
                    + "Output exactly two reply options, one per line. "
                    + "Each reply must be under 12 words. "
                    + "No numbering, no quotes, no greetings to the AI, no mention of AI. "
                    + "British English. Do not invent facts not in the message.";

    private static final int MAX_MESSAGE_CHARS = 600;

    private ReplyPromptBuilder() {}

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
                + "\nTwo short replies:";
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
