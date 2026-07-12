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
import android.util.Log;

import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;

/** Cross-app LLM coordination — one mmap at a time on 4 GB devices. */
public final class BMobileAiLlmCoordinator {

    private static final String TAG = "BMobileAiLlm";

    public static final String PACKAGE_INBOX = "com.bmobile.inboxai";
    public static final String PACKAGE_TUTOR = "com.bmobile.tutor";

    public static final String ACTION_UNLOAD_PEER = "com.bmobile.ai.action.UNLOAD_LLM_PEER";
    public static final String ACTION_SYNC_SHARED_MODEL = "com.bmobile.ai.action.SYNC_SHARED_MODEL";

    public static final String EXTRA_TARGET_MODE = "target_mode";
    public static final String EXTRA_SOURCE_PACKAGE = "source_package";

    public static final String SHARED_TINY_FILENAME = "SmolLM2-135M-Instruct-Q4_K_M.gguf";
    public static final int SHARED_LOW_RAM_MODE = InboxModelSettings.MODE_TINY;

    public static final String MODEL_SHARE_AUTHORITY = "com.bmobile.tutor.modelshare";
    public static final String METHOD_UNLOAD = "unload";

    private BMobileAiLlmCoordinator() {}

    /**
     * Ask Study Helper to drop mmap'd weights before Inbox loads.
     * Prefers a synchronous ContentProvider.call so both never stay loaded together.
     */
    public static void requestPeerUnload(Context context) {
        Context app = context.getApplicationContext();
        try {
            Bundle result = app.getContentResolver().call(
                    Uri.parse("content://" + MODEL_SHARE_AUTHORITY),
                    METHOD_UNLOAD, null, null);
            if (result != null) {
                Log.i(TAG, "tutor unloaded via provider call");
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "tutor sync unload call failed — broadcast fallback", e);
        }
        Intent intent = new Intent(ACTION_UNLOAD_PEER);
        intent.setPackage(PACKAGE_TUTOR);
        intent.putExtra(EXTRA_SOURCE_PACKAGE, app.getPackageName());
        app.sendBroadcast(intent);
    }

    public static void unloadLocal(Context context) {
        Log.i(TAG, "unloadLocal from peer request");
        InboxLlamaRuntime.getInstance().unloadSync();
    }
}
