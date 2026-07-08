/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.debug;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.SummaryPipeline;
import com.bmobile.inboxai.SummaryWorkQueue;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.ingest.CallIngestFilter;
import com.bmobile.tutor.inference.LlamaEngine;

import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Synchronous probes for InboxDebugProvider and ADB harnesses. */
public final class InboxDebugProbe {

    public static final int MODE_HEURISTIC_ONLY = -2;

    public static final class ProbeResult {
        public final String status;
        public final String source;
        public final String summary;
        public final long latencyMs;
        public final int modelMode;
        public final int urgency;
        public final long messageId;
        public final boolean expectPass;

        ProbeResult(String status, String source, String summary, long latencyMs,
                int modelMode, int urgency, long messageId, boolean expectPass) {
            this.status = status;
            this.source = source;
            this.summary = summary;
            this.latencyMs = latencyMs;
            this.modelMode = modelMode;
            this.urgency = urgency;
            this.messageId = messageId;
            this.expectPass = expectPass;
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("status", status);
                o.put("source", source);
                o.put("summary", summary != null ? summary : "");
                o.put("latency_ms", latencyMs);
                o.put("model_mode", modelMode);
                o.put("urgency", urgency);
                o.put("message_id", messageId);
                o.put("expect_pass", expectPass);
            } catch (Exception ignored) {
            }
            return o;
        }
    }

    private InboxDebugProbe() {}

    public static ProbeResult probeSummarize(Context context, String sender, String title,
            String body, int mode, String expectKeywords, long timeoutMs) {
        long start = System.currentTimeMillis();
        if (mode == MODE_HEURISTIC_ONLY) {
            String summary = buildHeuristic(sender, title, body, InboxSettings.SOURCE_NOTIFICATION);
            boolean pass = scoreKeywords(summary, expectKeywords);
            long ms = System.currentTimeMillis() - start;
            return new ProbeResult(pass ? "PASS" : "FAIL", "HEURISTIC", summary, ms,
                    MODE_HEURISTIC_ONLY, 0, 0L, pass);
        }
        int inferenceMode = mode >= 0 ? mode
                : ModelStorage.resolveInferenceMode(context, InboxModelSettings.getModelMode(context));
        if (inferenceMode == InboxModelSettings.MODE_NONE
                || !ModelStorage.isInstalled(context, inferenceMode)) {
            String summary = buildHeuristic(sender, title, body, InboxSettings.SOURCE_NOTIFICATION);
            boolean pass = scoreKeywords(summary, expectKeywords);
            return new ProbeResult("NO_MODEL", "HEURISTIC", summary,
                    System.currentTimeMillis() - start, inferenceMode, 0, 0L, pass);
        }
        if (!LlamaEngine.isAvailable()) {
            return new ProbeResult("ERROR", "ENGINE", "LlamaEngine unavailable", 0,
                    inferenceMode, 0, 0L, false);
        }

        final String[] summaryRef = new String[1];
        final String[] errRef = new String[1];
        CountDownLatch latch = new CountDownLatch(1);
        InboxLlamaRuntime.getInstance().summarizeForMode(
                context, inferenceMode, sender, title, body,
                new InboxLlamaRuntime.SummarizeCallback() {
                    @Override
                    public void onComplete(String summary) {
                        summaryRef[0] = summary;
                        latch.countDown();
                    }

                    @Override
                    public void onError(String message) {
                        errRef[0] = message;
                        latch.countDown();
                    }
                });
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        long ms = System.currentTimeMillis() - start;
        if (errRef[0] != null) {
            String fallback = buildHeuristic(sender, title, body, InboxSettings.SOURCE_NOTIFICATION);
            return new ProbeResult("ERROR", "LLM", fallback + " [" + errRef[0] + "]", ms,
                    inferenceMode, 0, 0L, scoreKeywords(fallback, expectKeywords));
        }
        if (TextUtils.isEmpty(summaryRef[0])) {
            return new ProbeResult("TIMEOUT", "LLM", "", ms, inferenceMode, 0, 0L, false);
        }
        boolean pass = scoreKeywords(summaryRef[0], expectKeywords);
        return new ProbeResult(pass ? "PASS" : "FAIL", "LLM", summaryRef[0], ms,
                inferenceMode, 0, 0L, pass);
    }

    public static ProbeResult probeIngest(Context context, String sender, String title,
            String body, String sourceType, long timeoutMs) {
        long start = System.currentTimeMillis();
        SummaryWorkQueue.init(context);
        String source = TextUtils.isEmpty(sourceType) ? InboxSettings.SOURCE_NOTIFICATION : sourceType;
        String key = "probe:" + System.currentTimeMillis();
        SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                source, "com.debug.inboxai", sender, title, body, key, start));
        Uri uri = Uri.parse("content://com.bmobile.inboxai.feed/messages?limit=5");
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try (android.database.Cursor c = context.getContentResolver().query(uri, null, null, null,
                    null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        int summaryIdx = c.getColumnIndex("summary");
                        int idIdx = c.getColumnIndex("id");
                        if (summaryIdx < 0 || idIdx < 0) {
                            continue;
                        }
                        String summary = c.getString(summaryIdx);
                        if (!TextUtils.isEmpty(summary) && summary.contains(
                                safe(title).length() > 8 ? safe(title).substring(0, 8) : safe(title))) {
                            long ms = System.currentTimeMillis() - start;
                            return new ProbeResult("PASS", "INGEST", summary, ms,
                                    InboxModelSettings.getModelMode(context), 0,
                                    c.getLong(idIdx), true);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return new ProbeResult("TIMEOUT", "INGEST", "", System.currentTimeMillis() - start,
                InboxModelSettings.getModelMode(context), 0, 0L, false);
    }

    public static boolean scoreKeywords(String summary, String expectCsv) {
        if (TextUtils.isEmpty(expectCsv)) {
            return true;
        }
        if (TextUtils.isEmpty(summary)) {
            return false;
        }
        String low = summary.toLowerCase(Locale.UK);
        int hits = 0;
        for (String part : expectCsv.split(",")) {
            String token = part.trim().toLowerCase(Locale.UK);
            if (!token.isEmpty() && low.contains(token)) {
                hits++;
            }
        }
        return hits >= 2 || (expectCsv.split(",").length == 1 && hits >= 1);
    }

    private static String buildHeuristic(String sender, String title, String body,
            String sourceType) {
        if (InboxSettings.SOURCE_CALL.equals(sourceType)) {
            return CallIngestFilter.heuristicSummary(title, body);
        }
        String who = !TextUtils.isEmpty(sender) ? sender
                : !TextUtils.isEmpty(title) ? title : "Unknown";
        String text = body;
        if (TextUtils.isEmpty(text)) {
            text = title;
        }
        if (TextUtils.isEmpty(text)) {
            return "Message from " + who;
        }
        text = text.replace('\n', ' ').trim();
        if (text.length() > 80) {
            text = text.substring(0, 77) + "...";
        }
        return who + ": " + text;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
