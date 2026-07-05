/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

public final class SummaryPromptBuilder {

    private static final String SYSTEM = "Summarize this message in one short sentence. "
            + "Say who it is from and what action is needed. British English. "
            + "Do not invent details. If guessing, add \"Remember to fact check.\"";

    private SummaryPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String sender,
            String title, String body) {
        String from = sender != null && !sender.isEmpty() ? sender : title;
        String content = body != null ? body.trim() : "";
        if (content.isEmpty()) {
            content = title != null ? title : "";
        }
        String user = "From: " + from + "\nMessage: " + content;
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
