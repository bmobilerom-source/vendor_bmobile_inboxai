/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import com.bmobile.inboxai.download.ModelCatalog;

public final class ModelPromptBuilder {

    private ModelPromptBuilder() {}

    public static String buildPrompt(ModelCatalog.ModelEntry entry, String systemPrompt,
            String historyBlock, String question) {
        if (entry == null) {
            return systemPrompt + "\nMessage: " + question + "\nSummary:";
        }
        final String family = entry.promptFamily != null ? entry.promptFamily.toLowerCase() : "chatml";
        switch (family) {
            case "gemma":
                return buildGemma(systemPrompt, historyBlock, question);
            case "llama3":
                return buildLlama3(systemPrompt, historyBlock, question);
            case "phi3":
                return buildPhi3(systemPrompt, historyBlock, question);
            case "qwen":
            case "chatml":
            default:
                return buildChatMl(systemPrompt, historyBlock, question);
        }
    }

    private static String buildChatMl(String system, String historyBlock, String question) {
        return "<|im_start|>system\n" + system + "\n"
                + (historyBlock.isEmpty() ? "" : historyBlock + "\n")
                + "<|im_start|>user\n" + question + "\n"
                + "<|im_start|>assistant\n";
    }

    private static String buildGemma(String system, String historyBlock, String question) {
        String userBlock = system;
        if (!historyBlock.isEmpty()) {
            userBlock = system + "\n\n" + historyBlock;
        }
        return "<start_of_turn>user\n" + userBlock + "\n\n" + question + "<end_of_turn>\n"
                + "<start_of_turn>model\n";
    }

    private static String buildLlama3(String system, String historyBlock, String question) {
        String userBlock = question;
        if (!historyBlock.isEmpty()) {
            userBlock = historyBlock + "\n\n" + question;
        }
        return "<|begin_of_text|>system\n\n" + system + "<|eot_id|>user\n\n"
                + userBlock + "<|eot_id|>assistant\n\n";
    }

    private static String buildPhi3(String system, String historyBlock, String question) {
        String userBlock = question;
        if (!historyBlock.isEmpty()) {
            userBlock = historyBlock + "\n\n" + question;
        }
        return "<|system|>\n" + system + "<|end|>\n"
                + "<|user|>\n" + userBlock + "<|end|>\n"
                + "<|assistant|>\n";
    }
}
