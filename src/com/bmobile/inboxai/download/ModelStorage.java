/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import com.bmobile.inboxai.InboxDeviceProfile;
import com.bmobile.inboxai.InboxModelSettings;
import com.bmobile.inboxai.InboxSettings;

import java.io.File;
import java.io.IOException;

public final class ModelStorage {

    private static final String TAG = "ModelStorage";
    private static final String PREFS = "bmobile_inboxai_models";
    private static final String KEY_INSTALLED_MODES_MASK = "installed_modes_mask";
    private static final String MODELS_DIR = "models";
    /** Match download finalize threshold so partial recoveries are not "installed". */
    private static final int MIN_SIZE_RATIO_PERCENT = 95;
    private static final int RECOVER_SIZE_RATIO_PERCENT = 95;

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
        if (modelMode == InboxModelSettings.MODE_NONE) {
            return InboxModelSettings.MODE_NONE;
        }
        if (isLoadable(context, modelMode)
                && hasPracticalHeadroom(context, modelMode)) {
            return modelMode;
        }
        // On 4 GB phones prefer models that actually mmap with ~1.5 GB free.
        int[] preferred;
        if (InboxDeviceProfile.isLowRamDevice(context)) {
            preferred = new int[] {
                    InboxModelSettings.MODE_SMART,
                    InboxModelSettings.MODE_QUICK,
                    InboxModelSettings.MODE_FLASH,
                    InboxModelSettings.MODE_TINY,
                    InboxModelSettings.MODE_ULTIMATE,
                    InboxModelSettings.MODE_SUPER,
            };
        } else {
            preferred = new int[] {
                    InboxModelSettings.MODE_ULTIMATE,
                    InboxModelSettings.MODE_SCHOLAR,
                    InboxModelSettings.MODE_SUPER,
                    InboxModelSettings.MODE_FACTS,
                    InboxModelSettings.MODE_BETTER,
                    InboxModelSettings.MODE_LOGIC,
                    InboxModelSettings.MODE_SMART,
                    InboxModelSettings.MODE_QUICK,
                    InboxModelSettings.MODE_FLASH,
                    InboxModelSettings.MODE_TINY,
            };
        }
        for (int mode : preferred) {
            if (isLoadable(context, mode) && hasPracticalHeadroom(context, mode)) {
                return mode;
            }
        }
        for (int mode : preferred) {
            if (isLoadable(context, mode)) {
                return mode;
            }
        }
        return InboxModelSettings.MODE_NONE;
    }

    /** Soft size check so we do not keep selecting Better/Ultimate when free RAM is tight. */
    private static boolean hasPracticalHeadroom(Context context, int mode) {
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null) {
            return false;
        }
        long avail = InboxDeviceProfile.availMemMb(context);
        long needMb = Math.max(200L, (entry.sizeBytes / (1024L * 1024L)) * 60L / 100L + 200L);
        return avail >= needMb;
    }

    /** Installed on disk and allowed / suitable for this device class. */
    public static boolean isLoadable(Context context, int mode) {
        if (!isAvailable(context, mode)) {
            return false;
        }
        if (!InboxDeviceProfile.isModeSupported(context, mode)) {
            return false;
        }
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null) {
            return false;
        }
        if (entry.minRamMb > 0
                && InboxDeviceProfile.totalMemMb(context) < entry.minRamMb) {
            return false;
        }
        return true;
    }

    public static boolean isInstalled(Context context, int mode) {
        if (mode == InboxModelSettings.MODE_NONE) {
            return false;
        }
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry != null && isFileValid(context, entry)) {
            setModeBit(context, mode, true);
            return true;
        }
        clearModeBit(context, mode);
        return false;
    }

    /**
     * True when this mode can be loaded: local GGUF, or Study Helper share of the same
     * catalog mode. Share availability must not mark the mode "installed" for download UI.
     */
    public static boolean isAvailable(Context context, int mode) {
        if (isInstalled(context, mode)) {
            return true;
        }
        return com.bmobile.inboxai.shared.SharedModelImporter.tutorHasMode(context, mode);
    }

    public static int getInstalledModesMask(Context context) {
        return prefs(context).getInt(KEY_INSTALLED_MODES_MASK, 0);
    }

    public static int syncInstalledModesMask(Context context) {
        purgeCorruptModels(context);
        int mask = 0;
        for (ModelCatalog.ModelEntry entry : ModelCatalog.loadAll(context)) {
            // Local files only — tutor share is loadable but not "downloaded" for Settings.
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
        if (file.length() < minBytes) {
            return false;
        }
        // Do NOT SHA-256 here — status queries / Settings refresh must stay fast.
        // Full pin check runs only at download finalize (ModelDownloadService).
        return true;
    }

    /** Full pin verification for download complete / recover paths only. */
    public static boolean verifyPinnedChecksum(Context context, ModelCatalog.ModelEntry entry) {
        if (entry == null || !entry.hasPinnedSha256()) {
            return isFileValid(context, entry);
        }
        File file = getModelFile(context, entry);
        if (!file.isFile() || !ModelFileOps.looksLikeGguf(file)) {
            return false;
        }
        long minBytes = entry.sizeBytes * MIN_SIZE_RATIO_PERCENT / 100L;
        if (file.length() < minBytes) {
            return false;
        }
        String hash = ModelFileOps.sha256Hex(file);
        if (hash == null || !entry.sha256.equalsIgnoreCase(hash)) {
            Log.w(TAG, "Checksum mismatch for " + entry.label + " mode=" + entry.mode
                    + " expected=" + entry.sha256 + " actual=" + hash);
            return false;
        }
        return true;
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
