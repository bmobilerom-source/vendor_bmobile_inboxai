/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.ActivityManager;
import android.content.Context;

import com.bmobile.inboxai.download.ModelCatalog;

/** Device RAM heuristics for model tier visibility and load gating. */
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

    public static long totalMemMb(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return 0L;
        }
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return info.totalMem / (1024L * 1024L);
    }

    public static long availMemMb(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return 0L;
        }
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return info.availMem / (1024L * 1024L);
    }

    /**
     * Whether this device class may offer / load the catalog entry.
     * On 4 GB, Swift/Better/Plus/Scholar/Historian are hidden for now.
     */
    public static boolean isModeSupported(Context context, int mode) {
        if (mode == InboxModelSettings.MODE_NONE) {
            return true;
        }
        if (isLowRamDevice(context)
                && (mode == InboxModelSettings.MODE_LOGIC
                        || mode == InboxModelSettings.MODE_BETTER
                        || mode == InboxModelSettings.MODE_FACTS
                        || mode == InboxModelSettings.MODE_SCHOLAR
                        || mode == InboxModelSettings.MODE_HISTORIAN)) {
            return false;
        }
        if (mode == InboxModelSettings.MODE_TINY
                || mode == InboxModelSettings.MODE_FLASH
                || mode == InboxModelSettings.MODE_QUICK
                || mode == InboxModelSettings.MODE_SMART
                || mode == InboxModelSettings.MODE_BETTER
                || mode == InboxModelSettings.MODE_LOGIC
                || mode == InboxModelSettings.MODE_FACTS
                || mode == InboxModelSettings.MODE_ULTIMATE
                || mode == InboxModelSettings.MODE_SUPER
                || mode == InboxModelSettings.MODE_SCHOLAR
                || mode == InboxModelSettings.MODE_HISTORIAN) {
            return ModelCatalog.getForMode(context, mode) != null
                    || mode == InboxModelSettings.MODE_TINY
                    || mode == InboxModelSettings.MODE_ULTIMATE;
        }
        return false;
    }

    /**
     * Soft pre-load check. mmap does not need the full GGUF in free RAM — only enough
     * headroom for KV/context. Always attempt Ultimate/large models when modest free RAM.
     */
    public static boolean hasLoadHeadroom(Context context, ModelCatalog.ModelEntry entry) {
        if (entry == null) {
            return false;
        }
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return false;
        }
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        // Floor only — let nativeLoadModel decide; do not require file-size × 1.x free.
        long floorMb;
        if (entry.mode == InboxModelSettings.MODE_TINY
                || entry.mode == InboxModelSettings.MODE_FLASH) {
            floorMb = 96L;
        } else if (entry.mode == InboxModelSettings.MODE_QUICK
                || entry.mode == InboxModelSettings.MODE_SMART) {
            floorMb = 160L;
        } else {
            // Ultimate / Scholar / Plus / Historian — mmap + small KV; user closes apps.
            floorMb = 256L;
        }
        return info.availMem >= floorMb * 1024L * 1024L;
    }

    public static int resolveThreadCount(Context context) {
        return isLowRamDevice(context) ? 4 : 6;
    }

    public static int effectiveContextSize(Context context, int catalogContext) {
        // Keep KV small on 4 GB — large ctx was causing nativeLoadModel to fail.
        if (isLowRamDevice(context)) {
            return Math.min(catalogContext, 320);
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
            return new LoadProfile(false, 64, 32, true);
        }
        if (mode >= InboxModelSettings.MODE_SCHOLAR) {
            return new LoadProfile(false, 256, 128, true);
        }
        return new LoadProfile(false, 192, 96, true);
    }
}
