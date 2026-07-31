/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.security;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

/**
 * Hard-disable debug IPC components on non-debuggable ({@code user}) images.
 * Runtime gates remain; this removes shell discoverability of exported debug surfaces.
 */
public final class InboxDebugSurfaceLock {

    private static final String TAG = "InboxDebugLock";

    private static final String[] DEBUG_COMPONENTS = {
            "com.bmobile.inboxai.InboxDebugProvider",
            "com.bmobile.inboxai.ingest.DebugIngestReceiver",
    };

    private InboxDebugSurfaceLock() {}

    public static void apply(Context context) {
        if (context == null) {
            return;
        }
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            int state = Build.IS_DEBUGGABLE
                    ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            for (String cls : DEBUG_COMPONENTS) {
                pm.setComponentEnabledSetting(
                        new ComponentName(pkg, cls),
                        state,
                        PackageManager.DONT_KILL_APP);
            }
            if (!Build.IS_DEBUGGABLE) {
                Log.i(TAG, "debug IPC components disabled (user build)");
            }
        } catch (Throwable t) {
            Log.w(TAG, "failed to apply debug surface lock", t);
        }
    }
}
