/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

public final class DigestPromptBuilder {

    private static final String SYSTEM =
            "You write a brief inbox digest for a parent. Two or three short sentences. "
                    + "Say who messaged, how many need a reply, and anything urgent. "
                    + "British English. No mention of AI.";

    private DigestPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String digestLines) {
        String user = "Messages since last digest:\n" + digestLines + "\nDigest:";
        return ModelPromptBuilder.buildPrompt(entry, SYSTEM, "", user);
    }
}
