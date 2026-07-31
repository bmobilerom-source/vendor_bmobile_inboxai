/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.Application;
import android.content.Context;

import com.bmobile.inboxai.download.ModelDownloadProgress;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxMemoryGuard;
import com.bmobile.inboxai.tuning.InboxDiagnostics;
import com.bmobile.inboxai.ui.InboxTheme;

public final class InboxApplication extends Application {

    private static InboxApplication sInstance;

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        InboxTheme.applyToApplication(this);
        SummaryWorkQueue.init(this);
        ModelDownloadProgress.reconcileStale(this);
        ModelStorage.tryRecoverAllModes(this);
        InboxNotifications.ensureChannels(this);
        InboxMemoryGuard.register(this);
        com.bmobile.inboxai.security.InboxDebugSurfaceLock.apply(this);
        com.bmobile.inboxai.ingest.SentSmsObserver.start(this);
        // Import Tiny (and peers) from Study Helper when present — no second download on 4 GB.
        new Thread(() -> {
            try {
                com.bmobile.inboxai.shared.SharedModelImporter.ensureFromTutor(
                        this, com.bmobile.inboxai.InboxModelSettings.MODE_TINY);
            } catch (Throwable t) {
                android.util.Log.w("InboxApplication", "shared model import failed", t);
            }
        }, "InboxShareImport").start();
        if (InboxDiagnostics.debugSurfacesEnabled(this)) {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .penaltyLog()
                    .build());
        }
    }

    public static InboxApplication get() {
        return sInstance;
    }
}
