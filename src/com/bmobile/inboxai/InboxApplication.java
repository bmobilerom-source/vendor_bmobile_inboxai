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

public final class InboxApplication extends Application {

    private static InboxApplication sInstance;

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        SummaryWorkQueue.init(this);
        ModelDownloadProgress.reconcileStale(this);
        ModelStorage.tryRecoverAllModes(this);
        InboxNotifications.ensureChannels(this);
    }

    public static InboxApplication get() {
        return sInstance;
    }
}
