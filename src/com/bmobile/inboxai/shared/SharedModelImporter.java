/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.shared;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import com.bmobile.inboxai.download.ModelCatalog;
import com.bmobile.inboxai.download.ModelFileOps;
import com.bmobile.inboxai.download.ModelStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Uses Study Helper's on-disk GGUF when Inbox has not downloaded the same catalog mode.
 * Prefers a live FD share (no second copy); falls back to one-time import into Inbox files.
 */
public final class SharedModelImporter {

    private static final String TAG = "SharedModelImport";

    public static final class ResolvedModel implements AutoCloseable {
        public final String path;
        public final boolean fromTutor;
        private final ParcelFileDescriptor mPfd;

        ResolvedModel(String path, ParcelFileDescriptor pfd, boolean fromTutor) {
            this.path = path;
            this.mPfd = pfd;
            this.fromTutor = fromTutor;
        }

        @Override
        public void close() {
            if (mPfd != null) {
                try {
                    mPfd.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private SharedModelImporter() {}

    /** @deprecated use {@link #ensureFromTutor(Context, int)} */
    public static boolean ensureSharedTiny(Context context) {
        return ensureFromTutor(context, BMobileAiLlmCoordinator.SHARED_LOW_RAM_MODE);
    }

    /** True when Study Helper has a readable install for this catalog mode. */
    public static boolean tutorHasMode(Context context, int mode) {
        Uri uri = shareUri(mode);
        try (Cursor c = context.getContentResolver().query(uri, null, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Resolve a loadable path: local Inbox file, else tutor FD share, else copy-import.
     * Caller must {@link ResolvedModel#close()} when the model is unloaded.
     */
    public static ResolvedModel resolveForLoad(Context context, int mode,
            ModelCatalog.ModelEntry entry) {
        if (entry == null) {
            return null;
        }
        File local = ModelStorage.getModelFile(context, entry);
        if (isLocalValid(local, entry)) {
            return new ResolvedModel(local.getAbsolutePath(), null, false);
        }
        // Live share — mmap tutor's file via /proc/self/fd without duplicating GBs.
        try {
            ParcelFileDescriptor pfd = context.getContentResolver()
                    .openFileDescriptor(shareUri(mode), "r");
            if (pfd != null) {
                String fdPath = "/proc/self/fd/" + pfd.getFd();
                Log.i(TAG, "using tutor FD share mode=" + mode + " path=" + fdPath);
                return new ResolvedModel(fdPath, pfd, true);
            }
        } catch (Exception e) {
            Log.w(TAG, "tutor FD share failed mode=" + mode, e);
        }
        if (ensureFromTutor(context, mode) && isLocalValid(local, entry)) {
            return new ResolvedModel(local.getAbsolutePath(), null, true);
        }
        return null;
    }

    /** Copy Study Helper's GGUF into Inbox private storage when missing. */
    public static boolean ensureFromTutor(Context context, int mode) {
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(context, mode);
        if (entry == null) {
            return false;
        }
        File dest = ModelStorage.getModelFile(context, entry);
        if (isLocalValid(dest, entry)) {
            return true;
        }
        if (!tutorHasMode(context, mode)) {
            return false;
        }
        Uri uri = shareUri(mode);
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                Log.w(TAG, "tutor share stream null mode=" + mode);
                return false;
            }
            File tmp = new File(dest.getAbsolutePath() + ".part");
            File parent = dest.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            byte[] buf = new byte[65536];
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
                out.getFD().sync();
            }
            long min = entry.sizeBytes * 95L / 100L;
            if (!ModelFileOps.looksLikeGguf(tmp) || tmp.length() < min) {
                tmp.delete();
                Log.w(TAG, "imported file invalid mode=" + mode + " size=" + tmp.length());
                return false;
            }
            if (dest.exists() && !dest.delete()) {
                Log.w(TAG, "could not replace dest mode=" + mode);
            }
            if (!tmp.renameTo(dest)) {
                Log.w(TAG, "rename failed mode=" + mode);
                return false;
            }
            ModelStorage.markInstalled(context, mode);
            try {
                com.bmobile.inboxai.download.ModelDownloadProgress.complete(context);
            } catch (Exception ignored) {
            }
            Log.i(TAG, "imported mode=" + mode + " from tutor bytes=" + dest.length());
            return true;
        } catch (Exception e) {
            Log.w(TAG, "import failed mode=" + mode, e);
            return false;
        }
    }

    private static boolean isLocalValid(File file, ModelCatalog.ModelEntry entry) {
        if (file == null || !file.isFile() || !ModelFileOps.looksLikeGguf(file)) {
            return false;
        }
        long min = entry.sizeBytes * 95L / 100L;
        return file.length() >= min;
    }

    private static Uri shareUri(int mode) {
        return Uri.parse("content://" + BMobileAiLlmCoordinator.MODEL_SHARE_AUTHORITY
                + "/model/" + mode);
    }
}
