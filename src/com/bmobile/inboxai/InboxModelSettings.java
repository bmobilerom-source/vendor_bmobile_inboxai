/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.provider.Settings;

/** Model mode constants aligned with assets/model_catalog.json. */
public final class InboxModelSettings {

    public static final String ACTION_DOWNLOAD_MODEL = "com.bmobile.inboxai.action.DOWNLOAD_MODEL";

    public static final String KEY_MODEL_MODE = "bmobile_inboxai_model_mode";
    public static final String KEY_MODEL_INSTALLED_MASK = "bmobile_inboxai_model_installed_mode";

    public static final int MODE_NONE = -1;
    public static final int MODE_QUICK = 0;
    public static final int MODE_SMART = 1;
    public static final int MODE_BETTER = 2;
    public static final int MODE_LOGIC = 3;
    public static final int MODE_SCHOLAR = 4;
    public static final int MODE_ULTIMATE = 5;
    public static final int MODE_HISTORIAN = 6;
    public static final int MODE_FACTS = 7;
    public static final int MODE_TINY = 9;
    public static final int MODE_FLASH = 10;
    public static final int MODE_SUPER = 11;
    public static final int MODE_HIGHEST_CATALOG = MODE_SUPER;

    /** Default diary/heuristic — per-message LLM rewrites disabled (quality). */
    public static final int DEFAULT_MODEL_MODE = MODE_NONE;

    private InboxModelSettings() {}

    public static int getModelMode(android.content.Context context) {
        int mode = Settings.System.getInt(context.getContentResolver(), KEY_MODEL_MODE,
                DEFAULT_MODEL_MODE);
        if (mode == MODE_NONE) {
            return MODE_NONE;
        }
        if (!InboxDeviceProfile.isModeSupported(context, mode)) {
            return MODE_NONE;
        }
        return mode;
    }

    public static int modeToBit(int mode) {
        if (mode < MODE_QUICK || mode > MODE_HIGHEST_CATALOG) {
            return 0;
        }
        return 1 << mode;
    }

    public static boolean isModeBitSet(int mask, int mode) {
        return (mask & modeToBit(mode)) != 0;
    }
}
