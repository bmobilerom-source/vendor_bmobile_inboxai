/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxSettings;

import java.io.File;
import java.io.IOException;

public final class ModelStorage {

    private static final String PREFS = "bmobile_inboxai_models";
    private static final String KEY_INSTALLED_MODES_MASK = "installed_modes_mask";
    private static final String MODELS_DIR = "models";
    private static final int MIN_SIZE_RATIO_PERCENT = 90;
    private static final int RECOVER_SIZE_RATIO_PERCENT = 92;

    private ModelStorage() {}

    public static File getModelsDir(Context context) {
        File dir = new File(context.getFilesDir(), MODELS_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static File getModelFile(Context context, ModelCatalog.ModelEntry entry) {
        return new File(getModelsDir(context), entry.filename);
    }

    public static int resolveInferenceMode(Context context, int modelMode) {
        if (isInstalled(context, modelMode)) {
            return modelMode;
        }
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            if (isInstalled(context, entry.mode)) {
                return entry.mode;
            }
        }
        return InboxModelSettings.MODE_NONE;
    }

    public static boolean isInstalled(Context context, int mode) {
        if (mode == InboxModelSettings.MODE_NONE) {
            return false;
        }
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null || !isFileValid(context, entry)) {
            clearModeBit(context, mode);
            return false;
        }
        setModeBit(context, mode, true);
        return true;
    }

    public static int getInstalledModesMask(Context context) {
        return prefs(context).getInt(KEY_INSTALLED_MODES_MASK, 0);
    }

    public static int syncInstalledModesMask(Context context) {
        purgeCorruptModels(context);
        int mask = 0;
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            if (isFileValid(context, entry)) {
                mask |= InboxModelSettings.modeToBit(entry.mode);
            }
        }
        prefs(context).edit().putInt(KEY_INSTALLED_MODES_MASK, mask).commit();
        return mask;
    }

    public static void purgeCorruptModels(Context context) {
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            File file = getModelFile(context, entry);
            if (!file.isFile() || file.length() < 4096L) {
                continue;
            }
            if (ModelFileOps.looksLikeGguf(file)) {
                continue;
            }
            file.delete();
            new File(file.getAbsolutePath() + ".part").delete();
        }
    }

    public static void markInstalled(Context context, int mode) {
        syncInstalledModesMask(context);
        notifySettings(context, mode, true, null);
    }

    public static void deleteAllModels(Context context) {
        File dir = getModelsDir(context);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        prefs(context).edit().putInt(KEY_INSTALLED_MODES_MASK, 0).apply();
    }

    public static boolean tryRecoverInstall(Context context, int mode) {
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null || entry.sizeBytes <= 0) {
            return false;
        }
        long minBytes = entry.sizeBytes * RECOVER_SIZE_RATIO_PERCENT / 100L;
        File dest = getModelFile(context, entry);
        File tmp = new File(dest.getAbsolutePath() + ".part");
        if (dest.isFile() && dest.length() >= minBytes && ModelFileOps.looksLikeGguf(dest)) {
            markInstalled(context, mode);
            ModelDownloadProgress.complete(context);
            return true;
        }
        if (tmp.isFile() && tmp.length() >= minBytes && ModelFileOps.looksLikeGguf(tmp)) {
            try {
                ModelFileOps.commitPartialFile(context, tmp, dest, minBytes);
                markInstalled(context, mode);
                ModelDownloadProgress.complete(context);
                return true;
            } catch (IOException e) {
                return false;
            }
        }
        return false;
    }

    public static void tryRecoverAllModes(Context context) {
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            tryRecoverInstall(context, entry.mode);
        }
        syncInstalledModesMask(context);
    }

    public static void invalidateMode(Context context, int mode, boolean deleteFile) {
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry != null && deleteFile) {
            File file = getModelFile(context, entry);
            if (!ModelFileOps.looksLikeGguf(file)) {
                file.delete();
            }
        }
        clearModeBit(context, mode);
        syncInstalledModesMask(context);
    }

    public static String installedModesSummary(Context context) {
        StringBuilder sb = new StringBuilder();
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            if (isInstalled(context, entry.mode)) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(entry.label);
            }
        }
        return sb.toString();
    }

    public static void notifyDownloadFailed(Context context, int mode, String error) {
        notifySettings(context, mode, false, error);
    }

    private static boolean isFileValid(Context context, ModelCatalog.ModelEntry entry) {
        File file = getModelFile(context, entry);
        if (!file.isFile() || !ModelFileOps.looksLikeGguf(file)) {
            return false;
        }
        long minBytes = entry.sizeBytes * MIN_SIZE_RATIO_PERCENT / 100L;
        return file.length() >= minBytes;
    }

    private static void setModeBit(Context context, int mode, boolean installed) {
        int bit = InboxModelSettings.modeToBit(mode);
        if (bit == 0) {
            return;
        }
        int mask = getInstalledModesMask(context);
        mask = installed ? (mask | bit) : (mask & ~bit);
        prefs(context).edit().putInt(KEY_INSTALLED_MODES_MASK, mask).apply();
    }

    private static void clearModeBit(Context context, int mode) {
        setModeBit(context, mode, false);
    }

    private static void notifySettings(Context context, int mode, boolean success, String error) {
        Intent intent = new Intent(InboxSettings.ACTION_MODEL_DOWNLOAD_COMPLETE);
        intent.setComponent(new android.content.ComponentName(
                "com.android.settings",
                "com.bmobile.fragments.InboxAiModelInstallReceiver"));
        intent.putExtra("model_mode", mode);
        intent.putExtra("success", success);
        intent.putExtra("installed_modes_mask", syncInstalledModesMask(context));
        if (error != null) {
            intent.putExtra("error", error);
        }
        context.sendBroadcast(intent);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
