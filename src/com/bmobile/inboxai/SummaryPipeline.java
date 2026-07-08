/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.os.Handler;
import android.os.HandlerThread;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.inference.LlmResponseCleaner;
import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.ingest.CallIngestFilter;
import com.bmobile.inboxai.ingest.InboxContactAllowlist;
import com.bmobile.inboxai.ingest.PrivacyFilter;
import com.bmobile.inboxai.overlay.InboxOverlayCoalescer;
import com.bmobile.inboxai.overlay.InboxOverlayPolicy;
import com.bmobile.inboxai.overlay.InboxSummaryFallback;
import com.bmobile.inboxai.overlay.InboxSummaryOverlay;
import com.bmobile.inboxai.tuning.InboxDiagnostics;

/** Dedupe, filter, LLM/heuristic summary, persist. */
public final class SummaryPipeline {

    private static final String TAG = "InboxAI";
    private static final long DEDUPE_WINDOW_MS = 120_000L;

    private final android.content.Context mContext;
    private final MessageStore mStore;
    private final Handler mWorker;

    public SummaryPipeline(android.content.Context context) {
        mContext = context;
        mStore = new MessageStore(context);
        HandlerThread thread = new HandlerThread("InboxSummaryWorker");
        thread.start();
        mWorker = new Handler(thread.getLooper());
    }

    public static final class IngestRequest {
        public final String sourceType;
        public final String packageName;
        public final String sender;
        public final String title;
        public final String body;
        public final String sourceKey;
        public final String notificationKey;
        public final long timestamp;

        public IngestRequest(String sourceType, String packageName, String sender, String title,
                String body, String sourceKey, long timestamp) {
            this(sourceType, packageName, sender, title, body, sourceKey, null, timestamp);
        }

        public IngestRequest(String sourceType, String packageName, String sender, String title,
                String body, String sourceKey, String notificationKey, long timestamp) {
            this.sourceType = sourceType;
            this.packageName = packageName;
            this.sender = sender;
            this.title = title;
            this.body = body;
            this.sourceKey = sourceKey;
            this.notificationKey = notificationKey;
            this.timestamp = timestamp;
        }
    }

    public void submit(IngestRequest request) {
        mWorker.post(() -> process(request));
    }

    private void process(IngestRequest request) {
        final long pipelineStart = System.currentTimeMillis();
        if (!InboxSettings.isEnabled(mContext)) {
            return;
        }
        if (InboxContextGate.shouldSkipIngest(mContext)) {
            return;
        }
        if (!InboxContactAllowlist.isAllowed(mContext, request.sourceType, request.packageName,
                request.sender, request.title, request.body)) {
            return;
        }
        if (InboxSettings.SOURCE_CALL.equals(request.sourceType) && !InboxSettings.ingestCalls(mContext)) {
            return;
        }
        final String hash = hashContent(request);
        if (mStore.hasRecentDuplicate(request.sourceKey, hash, DEDUPE_WINDOW_MS)) {
            return;
        }
        if (InboxSettings.SOURCE_CALL.equals(request.sourceType)) {
            String summary = buildHeuristicSummary(request);
            recordPipeline(summary, "HEURISTIC", InboxModelSettings.MODE_NONE,
                    pipelineStart, request.sender);
            persist(request, hash, summary);
            return;
        }
        int mode = ModelStorage.resolveInferenceMode(mContext, InboxModelSettings.getModelMode(mContext));
        if (mode != InboxModelSettings.MODE_NONE) {
            OfflinePolicy.assertOfflineThread(TAG);
            InboxLlamaRuntime.getInstance().summarize(
                    mContext, request.sender, request.title, request.body,
                    new InboxLlamaRuntime.SummarizeCallback() {
                        @Override
                        public void onComplete(String summary) {
                            mWorker.post(() -> {
                                String text = chooseSummary(request, summary);
                                recordPipeline(text, "LLM", mode, pipelineStart, request.sender);
                                persist(request, hash, text);
                            });
                        }

                        @Override
                        public void onError(String message) {
                            mWorker.post(() -> {
                                String text = buildHeuristicSummary(request);
                                recordPipeline(text, "HEURISTIC", mode, pipelineStart, request.sender);
                                persist(request, hash, text);
                            });
                        }
                    });
            return;
        }
        String summary = buildHeuristicSummary(request);
        recordPipeline(summary, "HEURISTIC", InboxModelSettings.MODE_NONE,
                pipelineStart, request.sender);
        persist(request, hash, summary);
    }

    private static void recordPipeline(String summary, String source, int mode,
            long pipelineStart, String sender) {
        long ms = System.currentTimeMillis() - pipelineStart;
        InboxDiagnostics.record(InboxApplication.get(),
                new InboxDiagnostics.SummaryTrace(source, mode, 0, ms, "OK", sender, summary));
    }

    private static String chooseSummary(IngestRequest request, String llmSummary) {
        String text = llmSummary;
        if (LlmResponseCleaner.looksLikeRefusal(text)
                || LlmResponseCleaner.looksLikeLowQuality(text)
                || LlmResponseCleaner.looksUnrelatedToMessage(
                        text, request.sender, request.title, request.body)
                || LlmResponseCleaner.looksLikeRedundantCallSummary(
                        text, request.sender, request.title, request.body)
                || TextUtils.isEmpty(text)) {
            return buildHeuristicSummary(request);
        }
        return text;
    }

    private void persist(IngestRequest request, String hash, String summary) {
        MessageRecord record = new MessageRecord();
        record.sourceType = request.sourceType;
        record.packageName = request.packageName;
        record.sender = safe(request.sender);
        record.title = safe(request.title);
        record.rawBody = PrivacyFilter.redactForStorage(request.body);
        record.summary = summary;
        record.timestamp = request.timestamp > 0 ? request.timestamp : System.currentTimeMillis();
        record.sourceKey = request.sourceKey;
        record.notificationKey = request.notificationKey;
        record.contentHash = hash;
        record.threadKey = InboxThreadKey.forMessage(request.packageName, request.sender,
                request.title);
        record.callCount = InboxSettings.SOURCE_CALL.equals(request.sourceType)
                ? CallIngestFilter.parseCallCount(request.title, request.body) : 0;
        record.urgency = UrgencyScorer.score(mContext, request.sourceType, record.sender,
                record.title, request.body, record.callCount);
        long id = mStore.insert(record);
        record.id = id;
        if (InboxSettings.diagnostics(mContext)) {
            Log.i(TAG, "Stored message id=" + id + " urgency=" + record.urgency
                    + " summary=" + summary);
        }
        mContext.sendBroadcast(new android.content.Intent(InboxSettings.ACTION_FEED_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
        try {
            routeOutputs(record, id);
            InboxAodPublisher.publish(mContext, record);
            mStore.purgeOldUnsaved(InboxSettings.getRetentionDays(mContext));
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to route message outputs id=" + id, e);
        }
    }

    private void routeOutputs(MessageRecord record, long id) {
        if (record.snoozedUntil > System.currentTimeMillis()) {
            return;
        }
        if (InboxSettings.overlayUrgentOnly(mContext)
                && record.urgency < MessageRecord.URGENCY_ACTION) {
            if (InboxSettings.isOutputNotif(mContext)) {
                SummaryNotifier.post(mContext, record, id);
            }
            return;
        }
        if (InboxSettings.isOutputNotif(mContext)) {
            boolean overlayActive = InboxSettings.isOutputOverlay(mContext)
                    && android.provider.Settings.canDrawOverlays(mContext);
            boolean overlayBlocked = overlayActive
                    && InboxOverlayPolicy.isOverlaySuppressedByForeground(mContext);
            if (!overlayActive || overlayBlocked) {
                SummaryNotifier.post(mContext, record, id);
            }
        }
        if (InboxSettings.isOutputOverlay(mContext)) {
            boolean overlayBlocked =
                    InboxOverlayPolicy.isOverlaySuppressedByForeground(mContext);
            MessageRecord display = InboxOverlayCoalescer.mergeIfSameThread(mContext, record);
            if (overlayBlocked) {
                InboxSummaryFallback.showToastSummary(mContext, display);
            } else {
                InboxSummaryOverlay.show(mContext, display);
            }
        }
    }

    private static String buildHeuristicSummary(IngestRequest request) {
        if (InboxSettings.SOURCE_CALL.equals(request.sourceType)) {
            return CallIngestFilter.heuristicSummary(request.title, request.body);
        }
        String who = !TextUtils.isEmpty(request.sender) ? request.sender
                : !TextUtils.isEmpty(request.title) ? request.title : "Unknown";
        String body = request.body;
        if (TextUtils.isEmpty(body)) {
            body = request.title;
        }
        if (TextUtils.isEmpty(body)) {
            return "Message from " + who;
        }
        body = body.replace('\n', ' ').trim();
        body = body.replaceAll("\\s*\\[[A-Z0-9_]+\\]\\s*", " ").trim();
        if (body.length() > 80) {
            body = body.substring(0, 77) + "...";
        }
        return who + ": " + body;
    }

    private static String hashContent(IngestRequest request) {
        String raw = safe(request.title) + "|" + safe(request.body);
        return Integer.toHexString(raw.hashCode());
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
