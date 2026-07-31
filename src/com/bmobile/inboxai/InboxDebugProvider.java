/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.ActivityManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Debug;
import android.text.TextUtils;

import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.OffensiveHit;
import com.bmobile.inboxai.debug.InboxDebugProbe;
import com.bmobile.inboxai.inference.InboxLlamaRuntime;
import com.bmobile.inboxai.security.InboxAccessGuard;
import com.bmobile.inboxai.tuning.InboxDiagnostics;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Debug queries — eng/userdebug only ({@link android.os.Build#IS_DEBUGGABLE}).
 * Component is disabled on {@code user} builds via {@link com.bmobile.inboxai.security.InboxDebugSurfaceLock}.
 *   adb shell content query --uri 'content://com.bmobile.inboxai.debug/summarize?sender=Mum&title=Mum&body=Pick%20up%20milk&mode=-2'
 *   adb shell content query --uri content://com.bmobile.inboxai.debug/stats
 */
public final class InboxDebugProvider extends ContentProvider {

    public static final String AUTHORITY = "com.bmobile.inboxai.debug";
    public static final Uri SUMMARIZE_URI = Uri.parse("content://" + AUTHORITY + "/summarize");
    public static final Uri STATS_URI = Uri.parse("content://" + AUTHORITY + "/stats");
    public static final Uri TRACE_URI = Uri.parse("content://" + AUTHORITY + "/trace");
    public static final Uri MEM_URI = Uri.parse("content://" + AUTHORITY + "/mem");

    private static final String[] SUMMARIZE_COLUMNS = {
            "status", "source", "summary", "latency_ms", "model_mode", "urgency", "expect_pass"
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        if (getContext() == null) {
            return null;
        }
        final Context ctx = getContext().getApplicationContext();
        if (!InboxDiagnostics.debugSurfacesEnabled(ctx)
                || !InboxAccessGuard.allowDebugAccess(ctx)) {
            return disabledRow();
        }
        final String path = uri.getPath();
        if ("/stats".equals(path)) {
            if ("1".equals(uri.getQueryParameter("reset"))) {
                InboxDiagnostics.reset();
            }
            return jsonRow("stats_json", InboxDiagnostics.statsJson().toString());
        }
        if ("/trace".equals(path)) {
            return jsonRow("trace_json", InboxDiagnostics.traceJson().toString());
        }
        if ("/mem".equals(path)) {
            return memRow(ctx);
        }
        if ("/summarize".equals(path)) {
            String sender = uri.getQueryParameter("sender");
            String title = uri.getQueryParameter("title");
            String body = uri.getQueryParameter("body");
            int mode = parseInt(uri.getQueryParameter("mode"), InboxModelSettings.MODE_NONE);
            String expect = uri.getQueryParameter("expect");
            long timeout = parseLong(uri.getQueryParameter("timeout_ms"), 45_000L);
            InboxDebugProbe.ProbeResult r = InboxDebugProbe.probeSummarize(
                    ctx, sender, title, body, mode, expect, timeout);
            return rowFromProbe(r);
        }
        if ("/ingest".equals(path)) {
            String sender = uri.getQueryParameter("sender");
            String title = uri.getQueryParameter("title");
            String body = uri.getQueryParameter("body");
            String source = uri.getQueryParameter("source");
            String direction = uri.getQueryParameter("direction");
            long timeout = parseLong(uri.getQueryParameter("timeout_ms"), 15_000L);
            InboxDebugProbe.ProbeResult r = InboxDebugProbe.probeIngest(
                    ctx, sender, title, body, source, direction, timeout);
            return rowFromProbe(r);
        }
        if ("/journal_hits".equals(path)) {
            return journalHitsRow(ctx, uri);
        }
        if ("/digest".equals(path)) {
            android.content.Intent intent = new android.content.Intent(ctx, InboxDigestReceiver.class);
            intent.setAction(InboxSettings.ACTION_DIGEST_ALARM);
            intent.putExtra("slot", uri.getQueryParameter("slot"));
            ctx.sendBroadcast(intent);
            MatrixCursor c = new MatrixCursor(new String[] {"status"});
            c.addRow(new Object[] {"TRIGGERED"});
            return c;
        }
        if ("/catchup".equals(path)) {
            InboxCatchupReceiver.runCatchup(ctx);
            MatrixCursor c = new MatrixCursor(new String[] {"status"});
            c.addRow(new Object[] {"TRIGGERED"});
            return c;
        }
        if ("/aod_refresh".equals(path)) {
            InboxAodPublisher.refresh(ctx);
            MatrixCursor c = new MatrixCursor(new String[] {"status", "line"});
            c.addRow(new Object[] {"OK", InboxAodStore.getLine(ctx)});
            return c;
        }
        return null;
    }

    private static Cursor journalHitsRow(Context ctx, Uri uri) {
        int limit = parseInt(uri.getQueryParameter("limit"), 50);
        long sinceDays = parseLong(uri.getQueryParameter("days"), 7L);
        long since = System.currentTimeMillis()
                - java.util.concurrent.TimeUnit.DAYS.toMillis(Math.max(1L, sinceDays));
        JournalStore store = new JournalStore(ctx);
        java.util.List<OffensiveHit> hits = store.queryHits(since, Math.min(200, Math.max(1, limit)));
        JSONArray arr = new JSONArray();
        try {
            for (OffensiveHit hit : hits) {
                JSONObject o = new JSONObject();
                o.put("word", hit.word);
                o.put("direction", hit.direction);
                o.put("sender", hit.sender);
                o.put("package", hit.packageName);
                o.put("message_id", hit.messageId);
                o.put("timestamp", hit.timestamp);
                o.put("snippet", hit.snippet);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        JSONObject wrap = new JSONObject();
        try {
            wrap.put("count", hits.size());
            wrap.put("since_ms", since);
            wrap.put("hits", arr);
        } catch (Exception ignored) {
        }
        return jsonRow("hits_json", wrap.toString());
    }

    private static Cursor disabledRow() {
        MatrixCursor c = new MatrixCursor(new String[] {"status", "hint"});
        c.addRow(new Object[] {
                "DISABLED",
                "Debug IPC requires a debuggable build (eng/userdebug)"
        });
        return c;
    }

    private static Cursor jsonRow(String column, String json) {
        MatrixCursor c = new MatrixCursor(new String[] {column});
        c.addRow(new Object[] {json != null ? json : "{}"});
        return c;
    }

    private static Cursor memRow(Context ctx) {
        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        long totalPss = mi.getTotalPss();
        boolean loaded = InboxLlamaRuntime.getInstance().isModelLoaded();
        JSONObject o = new JSONObject();
        try {
            o.put("total_pss_kb", totalPss);
            o.put("model_loaded", loaded);
            if (am != null) {
                ActivityManager.MemoryInfo sys = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(sys);
                o.put("avail_mem_mb", sys.availMem / (1024 * 1024));
                o.put("low_memory", sys.lowMemory);
            }
        } catch (Exception ignored) {
        }
        return jsonRow("mem_json", o.toString());
    }

    private static Cursor rowFromProbe(InboxDebugProbe.ProbeResult r) {
        MatrixCursor c = new MatrixCursor(SUMMARIZE_COLUMNS);
        c.addRow(new Object[] {
                r.status,
                r.source,
                r.summary,
                r.latencyMs,
                r.modelMode,
                r.urgency,
                r.expectPass ? 1 : 0,
        });
        return c;
    }

    private static int parseInt(String s, int def) {
        if (TextUtils.isEmpty(s)) {
            return def;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static long parseLong(String s, long def) {
        if (TextUtils.isEmpty(s)) {
            return def;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.bmobile.inboxai.debug";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
