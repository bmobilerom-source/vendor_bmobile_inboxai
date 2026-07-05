/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import com.bmobile.inboxai.InboxNotifications;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Parent-initiated HTTPS download of a catalog GGUF file.
 * Supports resume after network drops (Wi‑Fi ↔ mobile data).
 */
public class ModelDownloadService extends Service {

    public static final String ACTION_DOWNLOAD = "com.bmobile.inboxai.action.DOWNLOAD_MODEL";
    public static final String EXTRA_MODEL_MODE = "model_mode";

    private static final String TAG = "ModelDownloadService";
    private static final int NOTIFICATION_ID = 42002;
    private static final String USER_AGENT = "BMobileInboxAi/1.0 (LineageOS; Android)";
    private static final long MIN_MODEL_BYTES = 50_000_000L;
    private static final int MAX_ATTEMPTS = 4;
    private static final int READ_TIMEOUT_MS = 90_000;
    private static final int CONNECT_TIMEOUT_MS = 60_000;
    /** Parallel only for 1 GB+ models — Smart uses sequential (more reliable on phone networks). */
    private static final long PARALLEL_DOWNLOAD_THRESHOLD = 600_000_000L;

    private static volatile boolean sCancelRequested;

    private volatile int mLastReportedProgress = -1;
    private volatile boolean mRunning;

    /** Stop an in-flight download (e.g. before erase). */
    public static void stopDownload(Context context) {
        sCancelRequested = true;
        Intent intent = new Intent(context, ModelDownloadService.class);
        context.stopService(intent);
    }

    public static void startDownload(Context context, int studyMode) {
        sCancelRequested = false;
        ModelDownloadProgress.reconcileStale(context);
        ModelStorage.tryRecoverInstall(context, studyMode);
        Intent intent = new Intent(context, ModelDownloadService.class);
        intent.setAction(ACTION_DOWNLOAD);
        intent.putExtra(EXTRA_MODEL_MODE, studyMode);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !ACTION_DOWNLOAD.equals(intent.getAction())) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (mRunning) {
            Log.i(TAG, "Download already running");
            return START_NOT_STICKY;
        }
        sCancelRequested = false;
        final int mode = intent.getIntExtra(EXTRA_MODEL_MODE,
                com.bmobile.inboxai.InboxModelSettings.MODE_SMART);
        InboxNotifications.ensureChannels(this);
        startForeground(NOTIFICATION_ID, InboxNotifications.buildDownloadForeground(this, 0));

        mRunning = true;
        new Thread(() -> {
            PowerManager.WakeLock wakeLock = acquireWakeLock();
            try {
                runDownloadWithRetries(mode);
            } catch (Exception e) {
                if (sCancelRequested || isCancelled(e)) {
                    Log.i(TAG, "Download cancelled");
                } else {
                    Log.e(TAG, "Download failed", e);
                    String msg = friendlyError(e);
                    ModelDownloadProgress.fail(this, msg);
                    ModelStorage.notifyDownloadFailed(ModelDownloadService.this, mode, msg);
                }
            } finally {
                releaseWakeLock(wakeLock);
                mRunning = false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf(startId);
            }
        }, "ModelDownload").start();

        return START_NOT_STICKY;
    }

    private PowerManager.WakeLock acquireWakeLock() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm == null) {
            return null;
        }
        PowerManager.WakeLock lock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "BMobileInboxAi:ModelDownload");
        lock.setReferenceCounted(false);
        lock.acquire(6 * 60 * 60 * 1000L); // 6 hours max
        return lock;
    }

    private static void releaseWakeLock(PowerManager.WakeLock lock) {
        if (lock != null && lock.isHeld()) {
            lock.release();
        }
    }

    private void runDownloadWithRetries(int mode) throws Exception {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                mLastReportedProgress = -1;
                runDownload(mode, attempt);
                return;
            } catch (java.io.IOException e) {
                lastError = e;
                logAttemptFailure(attempt, e);
            } catch (IllegalStateException e) {
                if (isRetryable(e)) {
                    lastError = e;
                    logAttemptFailure(attempt, e);
                } else {
                    throw e;
                }
            }
            if (attempt < MAX_ATTEMPTS) {
                ModelDownloadProgress.update(this, partialProgressPercent(mode));
                try {
                    Thread.sleep(2000L * attempt);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    if (lastError != null) {
                        throw lastError;
                    }
                    throw new IllegalStateException("Download interrupted");
                }
            }
        }
        if (lastError != null) {
            throw lastError;
        }
        throw new IllegalStateException("Download failed after " + MAX_ATTEMPTS + " attempts");
    }

    private void logAttemptFailure(int attempt, Exception e) {
        Log.w(TAG, "Attempt " + attempt + " failed: " + e.getMessage());
    }

    private static boolean isCancelled(Exception e) {
        String msg = e.getMessage();
        return msg != null && msg.toLowerCase().contains("cancel");
    }

    private static boolean isRetryable(IllegalStateException e) {
        String msg = e.getMessage();
        return msg != null && msg.toLowerCase().contains("incomplete");
    }

    private int partialProgressPercent(int mode) {
        try {
            ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(this, mode);
            if (entry == null) {
                return ModelDownloadProgress.getProgress(this);
            }
            File tmp = new File(ModelStorage.getModelFile(this, entry).getAbsolutePath() + ".part");
            if (!tmp.isFile() || entry.sizeBytes <= 0) {
                return ModelDownloadProgress.getProgress(this);
            }
            return (int) Math.min(99L, (tmp.length() * 100L) / entry.sizeBytes);
        } catch (Exception e) {
            return ModelDownloadProgress.getProgress(this);
        }
    }

    private void runDownload(int mode, int attempt) throws Exception {
        ModelCatalog.ModelEntry entry = ModelCatalog.getForMode(this, mode);
        if (entry == null) {
            throw new IllegalStateException("No catalog entry for study mode " + mode);
        }

        if (ModelStorage.isInstalled(this, mode)) {
            ModelDownloadProgress.complete(this);
            reportProgress(100, 100);
            return;
        }

        if (attempt == 1) {
            ModelDownloadProgress.start(this, mode, entry.label, entry.id);
            int partial = partialProgressPercent(mode);
            if (partial > 0) {
                ModelDownloadProgress.update(this, partial);
                mLastReportedProgress = partial;
            }
        } else {
            ModelDownloadProgress.update(this, partialProgressPercent(mode));
        }

        File dest = ModelStorage.getModelFile(this, entry);
        File tmp = new File(dest.getAbsolutePath() + ".part");

        // Resume only if partial file matches this catalog entry.
        String savedEntryId = ModelDownloadProgress.getEntryId(this);
        long resumeFrom = 0L;
        if (entry.id.equals(savedEntryId) && tmp.isFile()) {
            resumeFrom = tmp.length();
        } else if (tmp.isFile() && !tmp.delete()) {
            throw new IllegalStateException("Could not clear old partial download");
        }

        // Partial file already complete — finalize without another HTTP fetch.
        if (entry.sizeBytes > 0 && resumeFrom >= entry.sizeBytes * 95L / 100L) {
            finalizeDownload(entry, dest, tmp, mode, resumeFrom, null, true);
            return;
        }

        if (entry.sizeBytes >= PARALLEL_DOWNLOAD_THRESHOLD && resumeFrom == 0) {
            downloadParallel(entry, dest, tmp, mode);
            return;
        }

        HttpURLConnection connection = openConnection(entry.url, resumeFrom);
        try {
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_PARTIAL) {
                // Resume OK
            } else if (code == 416) {
                // Range past EOF — file may already be complete on disk.
                if (tmp.isFile() && entry.sizeBytes > 0
                        && tmp.length() >= entry.sizeBytes * 95L / 100L) {
                    finalizeDownload(entry, dest, tmp, mode, tmp.length(), null, false);
                    return;
                }
                if (!tmp.delete()) {
                    throw new IllegalStateException("Could not restart download");
                }
                resumeFrom = 0L;
                connection.disconnect();
                connection = openConnection(entry.url, 0L);
                code = connection.getResponseCode();
            } else if (code >= 200 && code < 300) {
                if (resumeFrom > 0) {
                    // Server ignored Range — restart from scratch.
                    if (!tmp.delete()) {
                        throw new IllegalStateException("Could not restart download");
                    }
                    resumeFrom = 0L;
                }
            } else {
                throw new IllegalStateException("HTTP " + code + " for model file");
            }

            long total = entry.sizeBytes > 0 ? entry.sizeBytes : connection.getContentLengthLong();
            if (total <= 0) {
                total = entry.sizeBytes;
            }

            MessageDigest digest = null;
            if (entry.hasPinnedSha256() && resumeFrom == 0) {
                digest = MessageDigest.getInstance("SHA-256");
            }

            long downloaded = resumeFrom;
            byte[] buffer = new byte[65536];
            boolean append = resumeFrom > 0;
            try (InputStream in = new BufferedInputStream(connection.getInputStream(), 65536);
                    FileOutputStream out = new FileOutputStream(tmp, append)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (sCancelRequested) {
                        throw new IllegalStateException("Download cancelled");
                    }
                    out.write(buffer, 0, read);
                    if (digest != null) {
                        digest.update(buffer, 0, read);
                    }
                    downloaded += read;
                    reportProgress(downloaded, total);
                }
            }

            finalizeDownload(entry, dest, tmp, mode, downloaded, digest, resumeFrom == 0);
        } finally {
            connection.disconnect();
        }
    }

    private static void syncPartialFile(File tmp) {
        if (!tmp.isFile()) {
            return;
        }
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tmp, "rw")) {
            raf.getFD().sync();
        } catch (IOException e) {
            Log.w(TAG, "Could not sync partial file before finalize", e);
        }
    }

    private void finalizeDownload(ModelCatalog.ModelEntry entry, File dest, File tmp, int mode,
            long downloaded, MessageDigest digest, boolean fullChecksum) throws Exception {
        if (sCancelRequested) {
            throw new IllegalStateException("Download cancelled");
        }
        if (!tmp.isFile()) {
            throw new IOException("Partial download file missing");
        }
        syncPartialFile(tmp);
        validateDownload(entry, null, downloaded, digest, tmp, fullChecksum);

        long minBytes = entry.sizeBytes > 0
                ? entry.sizeBytes * 95L / 100L
                : Math.max(MIN_MODEL_BYTES, downloaded * 95L / 100L);
        ModelFileOps.commitPartialFile(this, tmp, dest, minBytes);

        if (!ModelFileOps.looksLikeGguf(dest)) {
            dest.delete();
            throw new IllegalStateException("Final model file is not a valid GGUF");
        }

        ModelStorage.markInstalled(this, mode);
        ModelDownloadProgress.complete(this);
        reportProgress(100, 100);
        // Warm up on a background thread — do not block finalize after download.
        new Thread(() -> com.bmobile.inboxai.inference.InboxLlamaRuntime.getInstance()
                .unload(), "InboxWarmUp").start();
    }

    private void downloadParallel(ModelCatalog.ModelEntry entry, File dest, File tmp, int mode)
            throws Exception {
        final long total = entry.sizeBytes;
        final long mid = total / 2L;
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(2);
        final Exception[] errors = new Exception[2];
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tmp, "rw")) {
            raf.setLength(total);
            Thread t1 = new Thread(() -> {
                try {
                    downloadRange(entry.url, raf, 0L, mid - 1L, total);
                } catch (Exception e) {
                    errors[0] = e;
                } finally {
                    latch.countDown();
                }
            }, "ModelDL-0");
            Thread t2 = new Thread(() -> {
                try {
                    downloadRange(entry.url, raf, mid, total - 1L, total);
                } catch (Exception e) {
                    errors[1] = e;
                } finally {
                    latch.countDown();
                }
            }, "ModelDL-1");
            t1.start();
            t2.start();
            latch.await();
        }
        if (errors[0] != null) {
            throw errors[0];
        }
        if (errors[1] != null) {
            throw errors[1];
        }
        MessageDigest digest = null;
        if (entry.hasPinnedSha256()) {
            digest = hashFile(tmp);
        }
        finalizeDownload(entry, dest, tmp, mode, total, digest, true);
    }

    private void downloadRange(String url, java.io.RandomAccessFile raf, long start, long end,
            long total) throws Exception {
        HttpURLConnection connection = openConnection(url, start, end);
        try {
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("HTTP " + code + " for parallel range");
            }
            byte[] buffer = new byte[65536];
            long written = start;
            try (InputStream in = new BufferedInputStream(connection.getInputStream(), 65536)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (sCancelRequested) {
                        throw new IllegalStateException("Download cancelled");
                    }
                    synchronized (raf) {
                        raf.seek(written);
                        raf.write(buffer, 0, read);
                    }
                    written += read;
                    reportProgress(written, total);
                    if (written > end) {
                        break;
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static MessageDigest hashFile(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[65536];
        try (InputStream in = new java.io.FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return digest;
    }

    private static HttpURLConnection openConnection(String urlString, long resumeFrom) throws Exception {
        return openConnection(urlString, resumeFrom, -1L);
    }

    private static HttpURLConnection openConnection(String urlString, long rangeStart, long rangeEnd)
            throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", "*/*");
        if (rangeStart > 0 || rangeEnd >= 0) {
            if (rangeEnd >= rangeStart) {
                connection.setRequestProperty("Range",
                        "bytes=" + rangeStart + "-" + rangeEnd);
            } else {
                connection.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            }
        }
        connection.connect();
        return connection;
    }

    private void validateDownload(ModelCatalog.ModelEntry entry, HttpURLConnection connection,
            long downloaded, MessageDigest digest, File tmp, boolean fullChecksum) throws Exception {
        if (entry.hasPinnedSha256() && digest != null && fullChecksum) {
            String hash = toHex(digest.digest());
            if (!entry.sha256.equalsIgnoreCase(hash)) {
                tmp.delete();
                throw new IllegalStateException("Checksum mismatch");
            }
            return;
        }

        long expected = entry.sizeBytes;
        if (expected > 0) {
            long minBytes = expected * 95L / 100L;
            if (downloaded < minBytes) {
                throw new IllegalStateException(
                        "Download incomplete (" + formatMb(downloaded) + " of "
                                + formatMb(expected) + ")");
            }
            if (tmp != null && tmp.isFile() && !ModelFileOps.looksLikeGguf(tmp)) {
                tmp.delete();
                throw new IllegalStateException("Download is not a valid GGUF file");
            }
            return;
        }

        if (connection != null) {
            long headerLength = connection.getContentLengthLong();
            if (headerLength > 0) {
                long minBytes = headerLength * 95L / 100L;
                if (downloaded < minBytes) {
                    throw new IllegalStateException(
                            "Download incomplete (" + formatMb(downloaded) + " of "
                                    + formatMb(headerLength) + ")");
                }
                return;
            }
        }

        long minBytes = Math.max(MIN_MODEL_BYTES, entry.sizeBytes * 70L / 100L);
        if (downloaded < minBytes) {
            throw new IllegalStateException(
                    "Download incomplete (" + formatMb(downloaded) + " bytes)");
        }
    }

    private static String formatMb(long bytes) {
        if (bytes >= 1_000_000L) {
            return String.format("%.0f MB", bytes / 1_000_000f);
        }
        return bytes + " B";
    }

    private void reportProgress(long downloaded, long total) {
        int progress;
        if (total > 0) {
            progress = (int) Math.min(100L, (downloaded * 100L) / total);
            if (downloaded >= total * 95L / 100L) {
                progress = 100;
            }
        } else {
            progress = 0;
        }
        if (progress == mLastReportedProgress) {
            return;
        }
        mLastReportedProgress = progress;
        ModelDownloadProgress.update(this, progress);
    }

    private static String friendlyError(Exception e) {
        String msg = e.getMessage();
        if (msg == null) {
            msg = e.getClass().getSimpleName();
        }
        if (e instanceof SocketTimeoutException
                || (msg != null && msg.toLowerCase().contains("timeout"))) {
            return "Network timed out. Use stable Wi‑Fi, then tap Download to resume.";
        }
        if (msg != null && msg.toLowerCase().contains("incomplete")) {
            return msg + " Tap Download to resume.";
        }
        if (msg != null && msg.toLowerCase().contains("finalize")) {
            return "Could not save model file. Free storage space, then tap Download to resume.";
        }
        return msg;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
