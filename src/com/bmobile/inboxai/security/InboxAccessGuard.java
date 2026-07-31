/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.security;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Process;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.shared.BMobileAiLlmCoordinator;

/**
 * Runtime caller allowlists for exported Inbox AI surfaces.
 * Settings is platform-signed while Inbox may be testkey, so signature
 * permissions alone would break Settings ↔ Inbox; package/UID checks are used.
 */
public final class InboxAccessGuard {

    private InboxAccessGuard() {}

    /** Feed / message metadata — Settings + self + shell on debuggable only. */
    public static boolean allowFeedAccess(Context context) {
        return isSelf(context)
                || isPackage(context, "com.android.settings")
                || isDebuggableShell(context);
    }

    /**
     * Status / AOD — Settings, SystemUI (AOD), Tutor peer unload, self,
     * shell on debuggable.
     */
    public static boolean allowStatusAccess(Context context) {
        return isSelf(context)
                || isPackage(context, "com.android.settings")
                || isPackage(context, "com.android.systemui")
                || isPackage(context, BMobileAiLlmCoordinator.PACKAGE_TUTOR)
                || isPackage(context, BMobileAiLlmCoordinator.PACKAGE_KEYBOARD)
                || isDebuggableShell(context);
    }

    /** Debug provider / debug ingest — debuggable builds only. */
    public static boolean allowDebugAccess(Context context) {
        if (!Build.IS_DEBUGGABLE) {
            return false;
        }
        return isSelf(context)
                || isPackage(context, "com.android.settings")
                || isDebuggableShell(context);
    }

    /** Erase / download / settings-changed control plane. */
    public static boolean allowControl(Context context) {
        return isSelf(context)
                || isPackage(context, "com.android.settings")
                || Binder.getCallingUid() == Process.SYSTEM_UID;
    }

    /** Tutor peer coordination — also allow Settings / debuggable shell to trigger sync. */
    public static boolean allowTutorPeer(Context context) {
        return isSelf(context)
                || isPackage(context, BMobileAiLlmCoordinator.PACKAGE_TUTOR)
                || isPackage(context, BMobileAiLlmCoordinator.PACKAGE_KEYBOARD)
                || isPackage(context, "com.android.settings")
                || isDebuggableShell(context);
    }

    private static boolean isSelf(Context context) {
        int uid = Binder.getCallingUid();
        return uid == Process.myUid()
                || isPackage(context, InboxSettings.PACKAGE_NAME);
    }

    private static boolean isDebuggableShell(Context context) {
        if (!Build.IS_DEBUGGABLE) {
            return false;
        }
        int uid = Binder.getCallingUid();
        if (uid == Process.SHELL_UID || uid == Process.ROOT_UID) {
            return true;
        }
        return isPackage(context, "com.android.shell");
    }

    private static boolean isPackage(Context context, String packageName) {
        if (context == null || TextUtils.isEmpty(packageName)) {
            return false;
        }
        if (packageName.equals(context.getPackageName())
                && Binder.getCallingUid() == Process.myUid()) {
            return true;
        }
        PackageManager pm = context.getPackageManager();
        String[] pkgs = pm.getPackagesForUid(Binder.getCallingUid());
        if (pkgs == null) {
            return false;
        }
        for (String pkg : pkgs) {
            if (packageName.equals(pkg)) {
                return true;
            }
        }
        return false;
    }
}
