/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

public final class SummaryPromptBuilder {

    private static final String SYSTEM =
            "You write one short notification summary sentence. "
                    + "State who sent it and what they want. "
                    + "No greetings, no disclaimers, no mention of AI. "
                    + "Use British English spelling.";

    private SummaryPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String sender,
            String title, String body) {
        String from = sender != null && !sender.isEmpty() ? sender : title;
        String content = body != null ? body.trim() : "";
        if (content.isEmpty()) {
            content = title != null ? title : "";
        }
        String user = "From: " + from + "\nMessage: " + content + "\nSummary:";
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
