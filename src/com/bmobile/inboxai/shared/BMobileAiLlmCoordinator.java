/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.shared;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;

/**
 * Cross-app LLM coordination — one mmap at a time on 4 GB devices.
 * Prefers sync ContentProvider unload; broadcast is fallback only.
 */
public final class BMobileAiLlmCoordinator {

    private static final String TAG = "BMobileAiLlm";
    private static final long UNLOAD_COOLDOWN_MS = 400L;

    public static final String PACKAGE_INBOX = "com.bmobile.inboxai";
    public static final String PACKAGE_TUTOR = "com.bmobile.tutor";
    public static final String PACKAGE_KEYBOARD = "com.bmobile.keyboardai";

    public static final String ACTION_UNLOAD_PEER = "com.bmobile.ai.action.UNLOAD_LLM_PEER";
    public static final String ACTION_SYNC_SHARED_MODEL = "com.bmobile.ai.action.SYNC_SHARED_MODEL";

    public static final String EXTRA_TARGET_MODE = "target_mode";
    public static final String EXTRA_SOURCE_PACKAGE = "source_package";
    public static final String EXTRA_UNLOAD_OK = "unload_ok";

    public static final String SHARED_TINY_FILENAME = "SmolLM2-135M-Instruct-Q4_K_M.gguf";
    public static final int SHARED_LOW_RAM_MODE = InboxModelSettings.MODE_TINY;

    public static final String MODEL_SHARE_AUTHORITY = "com.bmobile.tutor.modelshare";
    public static final String KEYBOARD_GENERATE_AUTHORITY = "com.bmobile.keyboardai.generate";
    public static final String METHOD_UNLOAD = "unload";

    private static volatile long sLastPeerUnloadElapsed;

    private BMobileAiLlmCoordinator() {}

    /**
     * Ask Study Helper + Keyboard AI to drop mmap'd weights before Inbox loads.
     */
    public static void requestPeerUnload(Context context) {
        Context app = context.getApplicationContext();
        long now = SystemClock.elapsedRealtime();
        if (now - sLastPeerUnloadElapsed < UNLOAD_COOLDOWN_MS) {
            Log.d(TAG, "peer unload skipped (cooldown)");
            return;
        }
        unloadPeer(app, MODEL_SHARE_AUTHORITY, PACKAGE_TUTOR, "tutor");
        unloadPeer(app, KEYBOARD_GENERATE_AUTHORITY, PACKAGE_KEYBOARD, "keyboard");
        sLastPeerUnloadElapsed = SystemClock.elapsedRealtime();
    }

    private static void unloadPeer(Context app, String authority, String pkg, String label) {
        boolean ok = false;
        try {
            Bundle result = app.getContentResolver().call(
                    Uri.parse("content://" + authority), METHOD_UNLOAD, null, null);
            if (result != null) {
                ok = result.getBoolean(EXTRA_UNLOAD_OK, true);
                Log.i(TAG, label + " unloaded via provider call ok=" + ok);
            }
        } catch (IllegalArgumentException e) {
            Log.i(TAG, label + " authority unavailable — broadcast fallback");
        } catch (Exception e) {
            Log.w(TAG, label + " sync unload failed — broadcast fallback: " + e.getMessage());
        }
        if (!ok) {
            Intent intent = new Intent(ACTION_UNLOAD_PEER);
            intent.setPackage(pkg);
            intent.putExtra(EXTRA_SOURCE_PACKAGE, app.getPackageName());
            try {
                app.sendBroadcast(intent);
            } catch (Exception e) {
                Log.w(TAG, label + " unload broadcast failed", e);
            }
            try {
                Thread.sleep(120L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public static void unloadLocal(Context context) {
        Log.i(TAG, "unloadLocal from peer request");
        InboxLlamaRuntime.getInstance().unloadSync();
    }
}
