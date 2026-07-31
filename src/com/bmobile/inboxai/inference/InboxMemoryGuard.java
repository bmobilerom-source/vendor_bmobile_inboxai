/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.inference;

import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;
import android.util.Log;

/** Unloads Inbox LLM weights under system memory pressure. */
public final class InboxMemoryGuard implements ComponentCallbacks2 {

    private static final String TAG = "InboxMemoryGuard";

    private InboxMemoryGuard() {}

    public static void register(Context context) {
        context.getApplicationContext().registerComponentCallbacks(new InboxMemoryGuard());
    }

    @Override
    public void onTrimMemory(int level) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            Log.i(TAG, "trimMemory level=" + level + " — unloading LLM weights");
            InboxLlamaRuntime.getInstance().unload();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
    }

    @Override
    public void onLowMemory() {
        Log.i(TAG, "onLowMemory — unloading LLM weights");
        InboxLlamaRuntime.getInstance().unload();
    }
}
