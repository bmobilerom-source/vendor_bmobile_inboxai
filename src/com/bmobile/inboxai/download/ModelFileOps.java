/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.bmobile.inboxai.inference.InboxLlamaRuntime;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Moves a completed .part download to the final model path (rename with copy fallback). */
public final class ModelFileOps {

    private static final String TAG = "ModelFileOps";
    private static final int COPY_BUFFER = 65536;

    private ModelFileOps() {}

    /** True when the file starts with the GGUF magic — catches truncated or wrong downloads. */
    public static boolean looksLikeGguf(File file) {
        if (!file.isFile() || file.length() < 4L) {
            return false;
        }
        byte[] magic = new byte[4];
        try (FileInputStream in = new FileInputStream(file)) {
            if (in.read(magic) != 4) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        return magic[0] == 'G' && magic[1] == 'G' && magic[2] == 'U' && magic[3] == 'F';
    }

    /** Full-file SHA-256 hex digest, or null when unreadable. */
    public static String sha256Hex(File file) {
        if (!file.isFile() || file.length() <= 0L) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[COPY_BUFFER];
            try (InputStream in = new FileInputStream(file)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return toHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            Log.w(TAG, "sha256 failed for " + file.getName(), e);
            return null;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /**
     * Commits {@code tmp} (.part) to {@code dest}. Returns true when {@code dest} is a
     * complete file. Unloads any mmap'd model first so the old file can be replaced.
     */
    public static boolean commitPartialFile(Context context, File tmp, File dest, long minBytes)
            throws IOException {
        if (!tmp.isFile()) {
            throw new IOException("Partial download file missing");
        }
        if (tmp.length() < minBytes) {
            throw new IOException("Partial download too small");
        }

        InboxLlamaRuntime.getInstance().unloadSync();

        if (dest.isFile() && dest.length() >= minBytes) {
            if (!tmp.delete()) {
                Log.w(TAG, "Final model already present; could not delete .part");
            }
            return true;
        }

        if (dest.exists() && !dest.delete()) {
            Log.w(TAG, "Could not delete incomplete destination; attempting replace");
        }

        if (moveOrCopy(tmp, dest)) {
            if (dest.isFile() && dest.length() >= minBytes) {
                return true;
            }
            dest.delete();
            throw new IOException("Committed file failed size check");
        }

        throw new IOException("Could not finalize model file");
    }

    private static boolean moveOrCopy(File tmp, File dest) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.move(tmp.toPath(), dest.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (IOException e) {
                Log.w(TAG, "Atomic move failed, trying rename: " + e.getMessage());
            }
        }

        if (tmp.renameTo(dest)) {
            return true;
        }

        Log.w(TAG, "renameTo failed, copying " + tmp.length() + " bytes");
        long expected = tmp.length();
        long free = dest.getParentFile() != null ? dest.getParentFile().getUsableSpace() : 0L;
        if (free > 0 && free < expected + 32_000_000L) {
            Log.e(TAG, "Insufficient storage for copy finalize: free=" + free
                    + " need~=" + (expected + 32_000_000L));
            return false;
        }
        return copyAndDelete(tmp, dest);
    }

    private static boolean copyAndDelete(File tmp, File dest) {
        long expected = tmp.length();
        byte[] buffer = new byte[COPY_BUFFER];
        try (FileInputStream in = new FileInputStream(tmp);
                FileOutputStream out = new FileOutputStream(dest)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.getFD().sync();
        } catch (IOException e) {
            Log.e(TAG, "Copy finalize failed", e);
            dest.delete();
            return false;
        }

        if (dest.length() < expected) {
            Log.e(TAG, "Copy size mismatch: " + dest.length() + " vs " + expected);
            dest.delete();
            return false;
        }

        if (!tmp.delete()) {
            Log.w(TAG, "Model committed but .part could not be deleted");
        }
        return true;
    }
}
