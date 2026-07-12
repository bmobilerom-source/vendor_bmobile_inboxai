/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.AppOpsManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

import com.bmobile.inboxai.database.MessageStore;
import com.bmobile.inboxai.download.ModelCatalog;
import com.bmobile.inboxai.download.ModelDownloadProgress;
import com.bmobile.inboxai.download.ModelStorage;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.shared.BMobileAiLlmCoordinator;

import java.io.File;

public final class InboxStatusProvider extends ContentProvider {

    public static final String AUTHORITY = "com.bmobile.inboxai.status";
    public static final Uri STATUS_URI = Uri.parse("content://" + AUTHORITY + "/status");
    public static final Uri AOD_URI = Uri.parse("content://" + AUTHORITY + "/aod");

    private static final String[] COLUMNS = {
            "enabled",
            "overlay_granted",
            "model_mode",
            "model_ready",
            "model_bytes",
            "model_label",
            "download_state",
            "download_progress",
            "download_error",
            "installed_modes_mask",
            "count_today",
            "feed_count",
            // Appended columns — keep ordinal order for InboxAiBridge readers.
            "model_loaded",
            "model_loadable",
    };

    private static final String[] AOD_COLUMNS = {
            "aod_line",
            "aod_updated",
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!BMobileAiLlmCoordinator.METHOD_UNLOAD.equals(method)) {
            return null;
        }
        if (!isAllowedTutorCaller()) {
            return null;
        }
        InboxLlamaRuntime.getInstance().unloadSync();
        Bundle out = new Bundle();
        out.putBoolean("unloaded", true);
        return out;
    }

    private boolean isAllowedTutorCaller() {
        String calling = getCallingPackage();
        if (BMobileAiLlmCoordinator.PACKAGE_TUTOR.equals(calling)) {
            return true;
        }
        if (getContext() == null) {
            return false;
        }
        String[] pkgs = getContext().getPackageManager().getPackagesForUid(Binder.getCallingUid());
        if (pkgs == null) {
            return false;
        }
        for (String pkg : pkgs) {
            if (BMobileAiLlmCoordinator.PACKAGE_TUTOR.equals(pkg)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        if (getContext() == null) {
            return null;
        }
        if (AOD_URI.equals(uri) || "/aod".equals(uri.getPath())) {
            MatrixCursor aod = new MatrixCursor(AOD_COLUMNS);
            aod.addRow(new Object[] {
                    InboxAodStore.getLine(getContext()),
                    InboxAodStore.getUpdated(getContext()),
            });
            return aod;
        }
        MessageStore store = new MessageStore(getContext());
        int modelMode = InboxModelSettings.getModelMode(getContext());
        int inferenceMode = ModelStorage.resolveInferenceMode(getContext(), modelMode);
        int installedMask = ModelStorage.syncInstalledModesMask(getContext());
        // model_ready = the *selected* tier is installed/loadable (not a fallback).
        boolean selectedReady = ModelStorage.isInstalled(getContext(), modelMode);
        boolean inferenceReady = inferenceMode != InboxModelSettings.MODE_NONE;
        boolean modelLoadable = ModelStorage.isLoadable(getContext(), modelMode)
                || inferenceReady;
        boolean modelLoaded = InboxLlamaRuntime.getInstance().isModelLoaded();
        long modelBytes = 0L;
        String modelLabel = "";
        // Bytes/label for the selected catalog mode (download UI), not the fallback.
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(getContext(), modelMode);
        if (entry != null) {
            modelLabel = entry.label;
            File file = ModelStorage.getModelFile(getContext(), entry);
            if (file.isFile()) {
                modelBytes = file.length();
            }
        }
        MatrixCursor cursor = new MatrixCursor(COLUMNS);
        cursor.addRow(new Object[] {
                InboxSettings.isEnabled(getContext()) ? 1 : 0,
                canDrawOverlays() ? 1 : 0,
                modelMode,
                selectedReady ? 1 : 0,
                modelBytes,
                modelLabel,
                ModelDownloadProgress.getState(getContext()),
                ModelDownloadProgress.getProgress(getContext()),
                ModelDownloadProgress.getError(getContext()),
                installedMask,
                store.countToday(),
                store.queryRecent(50, false).size(),
                modelLoaded ? 1 : 0,
                modelLoadable ? 1 : 0,
        });
        return cursor;
    }

    private boolean canDrawOverlays() {
        try {
            AppOpsManager appOps = getContext().getSystemService(AppOpsManager.class);
            if (appOps == null) {
                return false;
            }
            int uid = getContext().getPackageManager()
                    .getApplicationInfo(InboxSettings.PACKAGE_NAME, 0).uid;
            int mode = appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, InboxSettings.PACKAGE_NAME);
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd." + AUTHORITY + ".status";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
