/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

/** Parent Safety Journal report prompt — analyses a gathered fact pack, not a single SMS. */
public final class JournalPromptBuilder {

    private static final String SYSTEM =
            "You write a detailed parent safety journal from gathered facts only. "
                    + "British English. Never mention AI, models, or assistants. "
                    + "Be calm, factual, and specific. Do not invent names, numbers, apps, or events. "
                    + "If a fact is missing, say so. Use short bullets under each heading. "
                    + "Call out: volume spikes, imbalance of sent vs received, people contacted most, "
                    + "offensive language received AND sent (word, direction, app/contact), "
                    + "urgent items, and clear parent actions. "
                    + "Prefer concrete checks a parent can do next (who to ask about, which app).";

    private JournalPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String factPack) {
        String user = "Facts for this review period:\n" + factPack
                + "\n\nWrite the report with these headings exactly, and fill each with useful detail:\n"
                + "Overview\n"
                + "Received vs sent\n"
                + "Daily pattern\n"
                + "People and apps\n"
                + "Language concerns\n"
                + "Risk flags\n"
                + "What to check\n"
                + "Parent actions\n"
                + "Report:";
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
