/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.app.ActivityManager;
import android.content.Context;

import java.util.List;

/**
 * Detect when the system hides third-party overlay windows (e.g. Settings in foreground).
 * Only true foreground apps count — not persistent SystemUI FGS.
 */
public final class InboxOverlayPolicy {

    private static final String PKG_SETTINGS = "com.android.settings";

    private InboxOverlayPolicy() {}

    public static boolean isOverlaySuppressedByForeground(Context context) {
        return isPackageTrueForeground(context, PKG_SETTINGS);
    }

    private static boolean isPackageTrueForeground(Context context, String packageName) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return false;
        }
        List<ActivityManager.RunningAppProcessInfo> processes = am.getRunningAppProcesses();
        if (processes == null) {
            return false;
        }
        for (ActivityManager.RunningAppProcessInfo info : processes) {
            if (info.importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
                continue;
            }
            if (info.pkgList == null) {
                continue;
            }
            for (String pkg : info.pkgList) {
                if (packageName.equals(pkg)) {
                    return true;
                }
            }
        }
        return false;
    }
}
