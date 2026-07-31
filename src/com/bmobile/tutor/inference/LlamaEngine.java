/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.tutor.inference;

import android.util.Log;

/** JNI bridge to libbmobile_tutor_llama_jni — package name must match native symbols. */
public final class LlamaEngine {

    private static final String TAG = "LlamaEngine";
    private static volatile boolean sLibraryLoaded;

    static {
        loadNative();
    }

    private LlamaEngine() {}

    public static void loadNative() {
        if (sLibraryLoaded) {
            return;
        }
        try {
            System.loadLibrary("bmobile_tutor_llama_jni");
            sLibraryLoaded = true;
        } catch (UnsatisfiedLinkError e) {
            Log.e(TAG, "Failed to load native library", e);
        }
    }

    public static boolean isAvailable() {
        return sLibraryLoaded;
    }

    public static native long nativeLoadModel(
            String modelPath, int contextSize, int gpuLayers, int nThreads,
            boolean mlockWeights, int nBatch, int nUbatch, boolean quantizeKvCache);

    public static native void nativePrimeContext(long handle);

    public static native String nativeGetLoadStats();

    public static native void nativeResetSession(long handle);

    public static native int nativeGetSessionPast(long handle);

    public static native String nativeGenerate(
            long handle, String prompt, int maxTokens, float temperature,
            boolean appendSession, boolean keepSession);

    public static native void nativeGenerateStream(
            long handle, String prompt, int maxTokens, float temperature,
            boolean appendSession, boolean keepSession, LlamaTokenCallback callback);

    public static native void nativeUnloadModel(long handle);
}
