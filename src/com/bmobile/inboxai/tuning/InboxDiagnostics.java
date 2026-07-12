/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.tuning;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Production diagnostics — aggregates always; full trace when enabled.
 *
 * Enable on user builds:
 *   adb shell settings put system bmobile_inboxai_diagnostics 1
 */
public final class InboxDiagnostics {

    public static final String TAG = "InboxAIDiag";

    private static final int TRACE_CAPACITY = 64;

    private static final SummaryTrace[] sTrace = new SummaryTrace[TRACE_CAPACITY];
    private static int sTraceHead;
    private static int sTraceCount;

    private static long sTotal;
    private static long sHeuristicHits;
    private static long sLlmHits;
    private static long sHeuristicMsSum;
    private static long sLlmMsSum;
    private static long sSlowestMs;
    private static String sSlowestPreview = "";

    private InboxDiagnostics() {}

    public static boolean debugSurfacesEnabled(Context context) {
        if (Build.IS_DEBUGGABLE) {
            return true;
        }
        return Settings.System.getInt(context.getContentResolver(),
                InboxSettings.KEY_DIAGNOSTICS, 0) == 1;
    }

    public static boolean fullTraceEnabled(Context context) {
        return debugSurfacesEnabled(context);
    }

    public static void record(Context context, SummaryTrace event) {
        if (event == null) {
            return;
        }
        synchronized (InboxDiagnostics.class) {
            sTotal++;
            // DIARY is the journal/no-model heuristic path; count with HEURISTIC.
            if ("HEURISTIC".equals(event.source) || "DIARY".equals(event.source)) {
                sHeuristicHits++;
                sHeuristicMsSum += event.latencyMs;
            } else if ("LLM".equals(event.source)) {
                sLlmHits++;
                sLlmMsSum += event.latencyMs;
            }
            if (event.latencyMs > sSlowestMs) {
                sSlowestMs = event.latencyMs;
                sSlowestPreview = preview(event.sender, event.summary);
            }
            if (fullTraceEnabled(context)) {
                sTrace[sTraceHead] = event;
                sTraceHead = (sTraceHead + 1) % TRACE_CAPACITY;
                if (sTraceCount < TRACE_CAPACITY) {
                    sTraceCount++;
                }
                android.util.Log.i(TAG, event.toLogLine());
            }
        }
    }

    public static JSONObject statsJson() {
        synchronized (InboxDiagnostics.class) {
            JSONObject o = new JSONObject();
            try {
                o.put("total", sTotal);
                o.put("heuristic_hits", sHeuristicHits);
                o.put("llm_hits", sLlmHits);
                o.put("heuristic_pct", sTotal > 0 ? (100.0 * sHeuristicHits / sTotal) : 0);
                o.put("avg_heuristic_ms", sHeuristicHits > 0 ? sHeuristicMsSum / sHeuristicHits : 0);
                o.put("avg_llm_ms", sLlmHits > 0 ? sLlmMsSum / sLlmHits : 0);
                o.put("slowest_ms", sSlowestMs);
                o.put("slowest_preview", sSlowestPreview);
            } catch (Exception ignored) {
            }
            return o;
        }
    }

    public static JSONArray traceJson() {
        synchronized (InboxDiagnostics.class) {
            JSONArray arr = new JSONArray();
            int n = sTraceCount;
            for (int i = 0; i < n; i++) {
                int idx = (sTraceHead - n + i + TRACE_CAPACITY) % TRACE_CAPACITY;
                SummaryTrace t = sTrace[idx];
                if (t != null) {
                    arr.put(t.toJson());
                }
            }
            return arr;
        }
    }

    public static void reset() {
        synchronized (InboxDiagnostics.class) {
            sTotal = 0;
            sHeuristicHits = 0;
            sLlmHits = 0;
            sHeuristicMsSum = 0;
            sLlmMsSum = 0;
            sSlowestMs = 0;
            sSlowestPreview = "";
            sTraceHead = 0;
            sTraceCount = 0;
            for (int i = 0; i < TRACE_CAPACITY; i++) {
                sTrace[i] = null;
            }
        }
    }

    static String preview(String sender, String summary) {
        String t = !TextUtils.isEmpty(summary) ? summary : sender;
        if (TextUtils.isEmpty(t)) {
            return "";
        }
        t = t.trim().replace('\n', ' ');
        if (t.length() <= 48) {
            return t;
        }
        return t.substring(0, 48) + "…";
    }

    public static final class SummaryTrace {
        public final long timestampMs;
        public final String source;
        public final int modelMode;
        public final int urgency;
        public final long latencyMs;
        public final String status;
        public final String sender;
        public final String summary;

        public SummaryTrace(String source, int modelMode, int urgency, long latencyMs,
                String status, String sender, String summary) {
            this.timestampMs = System.currentTimeMillis();
            this.source = source != null ? source : "UNKNOWN";
            this.modelMode = modelMode;
            this.urgency = urgency;
            this.latencyMs = latencyMs;
            this.status = status != null ? status : "OK";
            this.sender = sender != null ? sender : "";
            this.summary = summary != null ? summary : "";
        }

        String toLogLine() {
            return "trace source=" + source
                    + " mode=" + modelMode
                    + " urgency=" + urgency
                    + " ms=" + latencyMs
                    + " status=" + status
                    + " preview=\"" + preview(sender, summary) + "\"";
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("ts", timestampMs);
                o.put("source", source);
                o.put("mode", modelMode);
                o.put("urgency", urgency);
                o.put("ms", latencyMs);
                o.put("status", status);
                o.put("sender", preview(sender, summary));
            } catch (Exception ignored) {
            }
            return o;
        }
    }
}
