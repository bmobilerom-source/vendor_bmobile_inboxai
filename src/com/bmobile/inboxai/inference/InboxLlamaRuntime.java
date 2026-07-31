/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.InboxDeviceProfile;
import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.OfflinePolicy;
import com.bmobile.inboxai.download.ModelCatalog;
import com.bmobile.inboxai.download.ModelFileOps;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.tuning.InboxDiagnostics;
import com.bmobile.tutor.inference.LlamaEngine;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class InboxLlamaRuntime {

    private static final String TAG = "InboxLlamaRuntime";
    private static final long IDLE_UNLOAD_MS = 60_000L;
    private static InboxLlamaRuntime sInstance;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mIdleHandler = new Handler(Looper.getMainLooper());
    private final Runnable mIdleUnload = () -> unload();
    private volatile long mHandle;
    private volatile int mLoadedMode = InboxModelSettings.MODE_NONE;
    private volatile ModelCatalog.ModelEntry mLoadedEntry;
    private com.bmobile.inboxai.shared.SharedModelImporter.ResolvedModel mSharedModel;

    private InboxLlamaRuntime() {}

    public static synchronized InboxLlamaRuntime getInstance() {
        if (sInstance == null) {
            sInstance = new InboxLlamaRuntime();
        }
        return sInstance;
    }

    public interface SummarizeCallback {
        void onComplete(String summary);
        void onError(String message);
    }

    public void summarize(Context context, String sender, String title, String body,
            SummarizeCallback callback) {
        Context app = context.getApplicationContext();
        int mode = ModelStorage.resolveInferenceMode(app, InboxModelSettings.getModelMode(app));
        summarizeForMode(context, mode, sender, title, body, callback);
    }

    public void summarizeDigest(Context context, int mode, String digestLines,
            SummarizeCallback callback) {
        summarizeWithPrompt(context, mode, digestLines, false, callback);
    }

    /** Week/month journal analysis over a gathered fact pack. */
    public void summarizeJournal(Context context, int mode, String factPack,
            SummarizeCallback callback) {
        summarizeWithPrompt(context, mode, factPack, true, callback);
    }

    private void summarizeWithPrompt(Context context, int mode, String lines, boolean journal,
            SummarizeCallback callback) {
        if (callback == null) {
            return;
        }
        mIdleHandler.removeCallbacks(mIdleUnload);
        mExecutor.execute(() -> {
            Context app = context.getApplicationContext();
            long start = System.currentTimeMillis();
            if (mode == InboxModelSettings.MODE_NONE || !LlamaEngine.isAvailable()) {
                callback.onError("no_model");
                return;
            }
            try {
                OfflinePolicy.assertOfflineThread(TAG);
                String loadError = ensureLoaded(app, mode);
                if (loadError != null) {
                    callback.onError(loadError);
                    return;
                }
                String prompt = journal
                        ? JournalPromptBuilder.buildPrompt(mLoadedEntry, lines)
                        : DigestPromptBuilder.buildPrompt(mLoadedEntry, lines);
                int maxTok = journal
                        ? Math.min(Math.max(mLoadedEntry.maxTokens, 256), 512)
                        : Math.min(mLoadedEntry.maxTokens, 160);
                String raw = LlamaEngine.nativeGenerate(
                        mHandle, prompt, maxTok, mLoadedEntry.temperature, false, false);
                String cleaned = LlmResponseCleaner.clean(raw);
                if (TextUtils.isEmpty(cleaned)) {
                    callback.onError("empty");
                } else {
                    recordLlm(app, mode, System.currentTimeMillis() - start, "OK",
                            journal ? "journal" : "digest", cleaned);
                    callback.onComplete(cleaned);
                }
            } catch (Throwable t) {
                Log.e(TAG, journal ? "Journal summarize failed" : "Digest summarize failed", t);
                callback.onError("inference_failed");
            } finally {
                scheduleIdleUnload();
            }
        });
    }

    public void summarizeForMode(Context context, int mode, String sender, String title, String body,
            SummarizeCallback callback) {
        if (callback == null) {
            return;
        }
        mIdleHandler.removeCallbacks(mIdleUnload);
        mExecutor.execute(() -> {
            Context app = context.getApplicationContext();
            long start = System.currentTimeMillis();
            if (mode == InboxModelSettings.MODE_NONE || !LlamaEngine.isAvailable()) {
                callback.onError("no_model");
                return;
            }
            try {
                OfflinePolicy.assertOfflineThread(TAG);
                int loadedMode = mode;
                String loadError = ensureLoaded(app, loadedMode);
                if (loadError != null) {
                    int fallback = nextSmallerLoadableMode(app, loadedMode);
                    while (fallback != InboxModelSettings.MODE_NONE && loadError != null) {
                        Log.w(TAG, "Load failed mode=" + loadedMode + " (" + loadError
                                + "), trying fallback mode=" + fallback);
                        loadedMode = fallback;
                        loadError = ensureLoaded(app, loadedMode);
                        if (loadError == null) {
                            break;
                        }
                        fallback = nextSmallerLoadableMode(app, loadedMode);
                    }
                }
                if (loadError != null) {
                    recordLlm(app, mode, System.currentTimeMillis() - start, "LOAD_FAILED",
                            sender, loadError);
                    callback.onError(loadError);
                    return;
                }
                String prompt = SummaryPromptBuilder.buildPrompt(mLoadedEntry, sender, title, body);
                int maxTok = Math.min(Math.max(mLoadedEntry.maxTokens, 64), 128);
                String raw = LlamaEngine.nativeGenerate(
                        mHandle, prompt, maxTok, mLoadedEntry.temperature, false, false);
                String cleaned = LlmResponseCleaner.clean(raw);
                long ms = System.currentTimeMillis() - start;
                if (TextUtils.isEmpty(cleaned)) {
                    recordLlm(app, loadedMode, ms, "EMPTY", sender, "");
                    callback.onError("empty");
                } else {
                    recordLlm(app, loadedMode, ms, "OK", sender, cleaned);
                    callback.onComplete(cleaned);
                }
            } catch (Throwable t) {
                Log.e(TAG, "Summarize failed", t);
                callback.onError("inference_failed");
            } finally {
                scheduleIdleUnload();
            }
        });
    }

    /** Prefer a smaller installed model when the selected tier cannot mmap. */
    private static int nextSmallerLoadableMode(Context context, int failedMode) {
        int[] cascade = {
                InboxModelSettings.MODE_SMART,
                InboxModelSettings.MODE_QUICK,
                InboxModelSettings.MODE_FLASH,
                InboxModelSettings.MODE_TINY,
        };
        ModelCatalog.ModelEntry failed = ModelCatalog.getForMode(context, failedMode);
        long failedSize = failed != null ? failed.sizeBytes : Long.MAX_VALUE;
        for (int candidate : cascade) {
            if (candidate == failedMode || !ModelStorage.isLoadable(context, candidate)) {
                continue;
            }
            ModelCatalog.ModelEntry next = ModelCatalog.getForMode(context, candidate);
            if (next != null && next.sizeBytes < failedSize) {
                return candidate;
            }
        }
        for (int candidate : cascade) {
            if (candidate != failedMode && ModelStorage.isLoadable(context, candidate)) {
                return candidate;
            }
        }
        return InboxModelSettings.MODE_NONE;
    }

    /** Two short reply drafts for copy-to-clipboard chips (never auto-send). */
    public void suggestReplies(Context context, int mode, String sender, String title, String body,
            SummarizeCallback callback) {
        if (callback == null) {
            return;
        }
        mIdleHandler.removeCallbacks(mIdleUnload);
        mExecutor.execute(() -> {
            Context app = context.getApplicationContext();
            long start = System.currentTimeMillis();
            if (mode == InboxModelSettings.MODE_NONE || !LlamaEngine.isAvailable()) {
                callback.onError("no_model");
                return;
            }
            try {
                OfflinePolicy.assertOfflineThread(TAG);
                String loadError = ensureLoaded(app, mode);
                if (loadError != null) {
                    callback.onError(loadError);
                    return;
                }
                String prompt = ReplyPromptBuilder.buildPrompt(mLoadedEntry, sender, title, body);
                String raw = LlamaEngine.nativeGenerate(
                        mHandle, prompt, Math.min(mLoadedEntry.maxTokens, 64),
                        mLoadedEntry.temperature, false, false);
                long ms = System.currentTimeMillis() - start;
                if (TextUtils.isEmpty(raw) || TextUtils.isEmpty(raw.trim())) {
                    recordLlm(app, mode, ms, "EMPTY", sender, "");
                    callback.onError("empty");
                } else {
                    recordLlm(app, mode, ms, "OK", sender, raw.trim());
                    callback.onComplete(raw.trim());
                }
            } catch (Throwable t) {
                Log.e(TAG, "suggestReplies failed", t);
                callback.onError("inference_failed");
            } finally {
                scheduleIdleUnload();
            }
        });
    }

    public boolean isModelLoaded() {
        return mHandle != 0;
    }

    public void unload() {
        mIdleHandler.removeCallbacks(mIdleUnload);
        mExecutor.execute(this::unloadLocked);
    }

    /** Blocks until the model is unloaded — required before replacing model files on disk. */
    public void unloadSync() {
        mIdleHandler.removeCallbacks(mIdleUnload);
        try {
            mExecutor.submit(this::unloadLocked).get();
        } catch (Exception e) {
            Log.w(TAG, "unloadSync failed", e);
        }
    }

    private void scheduleIdleUnload() {
        mIdleHandler.removeCallbacks(mIdleUnload);
        mIdleHandler.postDelayed(mIdleUnload, IDLE_UNLOAD_MS);
    }

    private static void recordLlm(Context app, int mode, long ms, String status,
            String sender, String summary) {
        InboxDiagnostics.record(app, new InboxDiagnostics.SummaryTrace(
                "LLM", mode, 0, ms, status, sender, summary));
    }

    private void unloadLocked() {
        synchronized (InboxLlamaRuntime.this) {
            if (mHandle != 0) {
                LlamaEngine.nativeUnloadModel(mHandle);
                mHandle = 0;
                mLoadedMode = InboxModelSettings.MODE_NONE;
                mLoadedEntry = null;
            }
            if (mSharedModel != null) {
                mSharedModel.close();
                mSharedModel = null;
            }
        }
    }

    /**
     * @return null on success, otherwise a stable error token for debug probes
     *         ({@code unsupported}, {@code low_memory}, {@code load_failed}, …).
     */
    private String ensureLoaded(Context context, int mode) {
        synchronized (InboxLlamaRuntime.this) {
            if (mHandle != 0 && mLoadedMode == mode) {
                return null;
            }
        }
        // Peer unload outside monitor — ContentResolver.call must not hold our lock.
        com.bmobile.inboxai.shared.BMobileAiLlmCoordinator.requestPeerUnload(context);
        synchronized (InboxLlamaRuntime.this) {
            if (mHandle != 0 && mLoadedMode == mode) {
                return null;
            }
            if (mHandle != 0) {
                LlamaEngine.nativeUnloadModel(mHandle);
                mHandle = 0;
                mLoadedMode = InboxModelSettings.MODE_NONE;
                mLoadedEntry = null;
            }
            if (mSharedModel != null) {
                mSharedModel.close();
                mSharedModel = null;
            }
            if (!InboxDeviceProfile.isModeSupported(context, mode)) {
                Log.w(TAG, "Mode unsupported on this device mode=" + mode
                        + " totalMemMb=" + InboxDeviceProfile.totalMemMb(context));
                return "unsupported";
            }
            ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
            if (entry == null) {
                Log.w(TAG, "Catalog entry missing for mode=" + mode);
                return "load_failed";
            }
            com.bmobile.inboxai.shared.SharedModelImporter.ResolvedModel resolved =
                    com.bmobile.inboxai.shared.SharedModelImporter.resolveForLoad(
                            context, mode, entry);
            if (resolved == null || TextUtils.isEmpty(resolved.path)) {
                Log.w(TAG, "No local or Study Helper model for mode=" + mode);
                return "load_failed";
            }
            mSharedModel = resolved;
            File modelFile = new File(resolved.path);
            long fileLen = modelFile.isFile() ? modelFile.length() : 0L;
            if (!resolved.fromTutor || resolved.path.startsWith("/")) {
                if (!resolved.path.startsWith("/proc/") && !ModelFileOps.looksLikeGguf(modelFile)) {
                    Log.w(TAG, "GGUF magic invalid mode=" + mode
                            + " path=" + resolved.path + " len=" + fileLen);
                    ModelStorage.invalidateMode(context, mode, true);
                    mSharedModel.close();
                    mSharedModel = null;
                    return "load_failed";
                }
            }
            if (!InboxDeviceProfile.hasLoadHeadroom(context, entry)) {
                Log.w(TAG, "Insufficient RAM to load mode=" + mode
                        + " label=" + entry.label
                        + " sizeBytes=" + entry.sizeBytes
                        + " availMemMb=" + InboxDeviceProfile.availMemMb(context)
                        + " fileLen=" + fileLen);
                mSharedModel.close();
                mSharedModel = null;
                return "low_memory";
            }
            InboxDeviceProfile.LoadProfile profile =
                    InboxDeviceProfile.profileForMode(context, mode);
            int threads = InboxDeviceProfile.resolveThreadCount(context);
            int contextSize = InboxDeviceProfile.effectiveContextSize(context, entry.contextSize);
            Log.i(TAG, "nativeLoadModel mode=" + mode
                    + " path=" + resolved.path
                    + " shared=" + resolved.fromTutor
                    + " fileLen=" + fileLen
                    + " expected=" + entry.sizeBytes
                    + " ctx=" + contextSize
                    + " threads=" + threads
                    + " availMemMb=" + InboxDeviceProfile.availMemMb(context));
            mHandle = LlamaEngine.nativeLoadModel(
                    resolved.path, contextSize, 0, threads,
                    profile.mlock, profile.nBatch, profile.nUbatch, profile.quantizeKvCache);
            if (mHandle == 0) {
                Log.e(TAG, "nativeLoadModel returned 0 mode=" + mode
                        + " path=" + resolved.path
                        + " shared=" + resolved.fromTutor
                        + " availMemMb=" + InboxDeviceProfile.availMemMb(context));
                mSharedModel.close();
                mSharedModel = null;
                if (resolved.fromTutor && resolved.path.startsWith("/proc/")
                        && com.bmobile.inboxai.shared.SharedModelImporter.ensureFromTutor(
                                context, mode)) {
                    File copied = ModelStorage.getModelFile(context, entry);
                    if (ModelFileOps.looksLikeGguf(copied)
                            && InboxDeviceProfile.hasLoadHeadroom(context, entry)) {
                        mHandle = LlamaEngine.nativeLoadModel(
                                copied.getAbsolutePath(), contextSize, 0, threads,
                                profile.mlock, profile.nBatch, profile.nUbatch,
                                profile.quantizeKvCache);
                        if (mHandle != 0) {
                            mLoadedMode = mode;
                            mLoadedEntry = entry;
                            return null;
                        }
                    }
                }
                return "load_failed";
            }
            mLoadedMode = mode;
            mLoadedEntry = entry;
            return null;
        }
    }
}
