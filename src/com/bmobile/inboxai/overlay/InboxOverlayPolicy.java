/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.app.ActivityManager;
import android.content.Context;

import java.util.List;

/** Detect when the system hides third-party overlay windows (e.g. over Settings). */
public final class InboxOverlayPolicy {

    private InboxOverlayPolicy() {}

    public static boolean isOverlaySuppressedByForeground(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) {
            return false;
        }
        List<ActivityManager.RunningAppProcessInfo> processes = am.getRunningAppProcesses();
        if (processes == null) {
            return false;
        }
        for (ActivityManager.RunningAppProcessInfo info : processes) {
            if (info.importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                    && info.importance
                    != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE) {
                continue;
            }
            if (info.pkgList == null) {
                continue;
            }
            for (String pkg : info.pkgList) {
                if (isOverlaySuppressor(pkg)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isOverlaySuppressor(String packageName) {
        switch (packageName) {
            case "com.android.settings":
            case "com.android.systemui":
                return true;
            default:
                return false;
        }
    }
}
