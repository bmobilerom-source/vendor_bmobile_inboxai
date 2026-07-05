/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import android.text.TextUtils;

public final class LlmResponseCleaner {

    private LlmResponseCleaner() {}

    public static String clean(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return "";
        }
        String text = raw.trim();
        for (String stop : new String[] {"<|im_end|>", "<end_of_turn>", "<|eot_id|>", "<|end|>"}) {
            int idx = text.indexOf(stop);
            if (idx >= 0) {
                text = text.substring(0, idx).trim();
            }
        }
        if (text.startsWith("\"") && text.endsWith("\"") && text.length() > 1) {
            text = text.substring(1, text.length() - 1).trim();
        }
        return text.replaceAll("\\s+", " ").trim();
    }
}
