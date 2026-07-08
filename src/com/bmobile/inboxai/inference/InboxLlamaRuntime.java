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
    private long mHandle;
    private int mLoadedMode = InboxModelSettings.MODE_NONE;
    private ModelCatalog.ModelEntry mLoadedEntry;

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
                if (!ensureLoaded(app, mode)) {
                    callback.onError("load_failed");
                    return;
                }
                String prompt = SummaryPromptBuilder.buildPrompt(mLoadedEntry, sender, title, body);
                String raw = LlamaEngine.nativeGenerate(
                        mHandle, prompt, mLoadedEntry.maxTokens, mLoadedEntry.temperature);
                String cleaned = LlmResponseCleaner.clean(raw);
                long ms = System.currentTimeMillis() - start;
                if (TextUtils.isEmpty(cleaned)) {
                    recordLlm(app, mode, ms, "EMPTY", sender, "");
                    callback.onError("empty");
                } else {
                    recordLlm(app, mode, ms, "OK", sender, cleaned);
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

    public boolean isModelLoaded() {
        synchronized (this) {
            return mHandle != 0;
        }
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
        }
    }

    private synchronized boolean ensureLoaded(Context context, int mode) {
        if (mHandle != 0 && mLoadedMode == mode) {
            return true;
        }
        if (mHandle != 0) {
            LlamaEngine.nativeUnloadModel(mHandle);
            mHandle = 0;
        }
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null) {
            return false;
        }
        File modelFile = ModelStorage.getModelFile(context, entry);
        if (!ModelFileOps.looksLikeGguf(modelFile)) {
            ModelStorage.invalidateMode(context, mode, true);
            return false;
        }
        InboxDeviceProfile.LoadProfile profile = InboxDeviceProfile.profileForMode(context, mode);
        int threads = InboxDeviceProfile.resolveThreadCount(context);
        int contextSize = InboxDeviceProfile.effectiveContextSize(context, entry.contextSize);
        mHandle = LlamaEngine.nativeLoadModel(
                modelFile.getAbsolutePath(), contextSize, 0, threads,
                profile.mlock, profile.nBatch, profile.nUbatch, profile.quantizeKvCache);
        if (mHandle == 0) {
            return false;
        }
        mLoadedMode = mode;
        mLoadedEntry = entry;
        return true;
    }
}
