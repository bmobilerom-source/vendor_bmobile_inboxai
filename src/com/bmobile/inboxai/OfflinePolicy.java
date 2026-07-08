/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.util.Log;

import com.bmobile.inboxai.tuning.InboxDiagnostics;

/** Runtime guardrails — inference and ingest must stay offline. */
public final class OfflinePolicy {

    private static final String TAG = "OfflinePolicy";

    private OfflinePolicy() {}

    public static void assertOfflineThread(String tag) {
        Context ctx = InboxApplication.get();
        if (ctx == null || !InboxDiagnostics.debugSurfacesEnabled(ctx)) {
            return;
        }
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        if (cm == null) {
            return;
        }
        android.net.Network network = cm.getActiveNetwork();
        if (network == null) {
            return;
        }
        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
        if (caps != null
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            Log.w(tag != null ? tag : TAG,
                    "OFFLINE_VIOLATION: validated network active during inference thread");
        }
    }
}
