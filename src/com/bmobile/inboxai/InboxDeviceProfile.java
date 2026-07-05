/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.ActivityManager;
import android.content.Context;

/** Device RAM heuristics for model tier visibility. */
public final class InboxDeviceProfile {

    private InboxDeviceProfile() {}

    public static boolean isLowRamDevice(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return true;
        }
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return info.totalMem < 5_500_000_000L;
    }

    public static int resolveThreadCount(Context context) {
        return isLowRamDevice(context) ? 4 : 6;
    }

    public static int effectiveContextSize(Context context, int catalogContext) {
        if (isLowRamDevice(context)) {
            return Math.min(catalogContext, 384);
        }
        return Math.min(catalogContext, 512);
    }

    public static final class LoadProfile {
        public final boolean mlock;
        public final int nBatch;
        public final int nUbatch;
        public final boolean quantizeKvCache;

        public LoadProfile(boolean mlock, int nBatch, int nUbatch, boolean quantizeKvCache) {
            this.mlock = mlock;
            this.nBatch = nBatch;
            this.nUbatch = nUbatch;
            this.quantizeKvCache = quantizeKvCache;
        }
    }

    public static LoadProfile profileForMode(Context context, int mode) {
        if (isLowRamDevice(context)) {
            return new LoadProfile(false, 128, 64, true);
        }
        if (mode >= InboxModelSettings.MODE_SCHOLAR) {
            return new LoadProfile(false, 256, 128, true);
        }
        return new LoadProfile(false, 192, 96, true);
    }
}
