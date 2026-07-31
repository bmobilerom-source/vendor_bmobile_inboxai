/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.widget.Toast;

import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.JournalStore;
import com.bmobile.inboxai.database.OffensiveHit;
import com.bmobile.inboxai.database.ReviewReport;
import com.bmobile.inboxai.journal.JournalFactPackBuilder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Offline export — writes PC-openable files (.txt / .html / .csv) into Downloads,
 * then offers a share sheet with the file URI.
 */
public final class InboxExportHelper {

    private static final Uri SAVED_FEED =
            Uri.parse("content://com.bmobile.inboxai.feed/messages?saved=1&limit=200");

    private InboxExportHelper() {}

    public static boolean exportSaved(Context context) {
        StringBuilder out = new StringBuilder();
        out.append("Inbox AI — saved summaries\n");
        out.append(stamp()).append("\n\n");
        try (Cursor c = context.getContentResolver().query(SAVED_FEED, null, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    if (out.length() > 40) {
                        out.append("\n\n---\n\n");
                    }
                    String summary = c.getString(c.getColumnIndexOrThrow("summary"));
                    String sender = c.getString(c.getColumnIndexOrThrow("sender"));
                    String title = c.getString(c.getColumnIndexOrThrow("title"));
                    if (!TextUtils.isEmpty(sender)) {
                        out.append(sender).append('\n');
                    } else if (!TextUtils.isEmpty(title)) {
                        out.append(title).append('\n');
                    }
                    out.append(summary);
                }
            }
        } catch (Exception e) {
            Toast.makeText(context, R.string.inbox_ai_export_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        return writePcFiles(context, "inbox-saved", "Saved summaries", out.toString(), null);
    }

    public static boolean exportReport(Context context, ReviewReport report) {
        if (report == null) {
            Toast.makeText(context, R.string.inbox_ai_export_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        String title = TextUtils.isEmpty(report.title) ? "Safety review" : report.title;
        JournalFactPackBuilder.FactPack pack = JournalFactPackBuilder.build(
                context, report.kind, report.periodStart, report.periodEnd);
        String narrative = JournalFactPackBuilder.extractNarrative(report.body, pack);
        StringBuilder text = new StringBuilder();
        text.append(title).append('\n');
        text.append("Generated: ").append(new Date(report.createdAt)).append('\n');
        text.append("Source: ").append(report.source).append("\n\n");
        if (!TextUtils.isEmpty(narrative)) {
            text.append("SUMMARY\n").append(narrative).append("\n\n");
        }
        text.append(pack.fullText);
        String base = ReviewReport.KIND_MONTH.equals(report.kind)
                ? "safety-journal-30day" : "safety-journal-7day";
        return writePcFiles(context, base, title, text.toString(), null);
    }

    public static boolean exportHits(Context context, int days) {
        long since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(Math.max(1, days));
        List<OffensiveHit> hits = new JournalStore(context).queryHits(since, 500);
        if (hits.isEmpty()) {
            Toast.makeText(context, R.string.inbox_ai_export_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        StringBuilder txt = new StringBuilder("Language hits (last ").append(days)
                .append(" days)\n").append(stamp()).append("\n\n");
        StringBuilder csv = new StringBuilder("timestamp,word,sender,package,direction,snippet\n");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        boolean snippets = com.bmobile.inboxai.journal.JournalSettings.includeSnippets(context);
        for (OffensiveHit hit : hits) {
            String snip = snippets ? safe(hit.snippet) : "";
            txt.append(iso.format(new Date(hit.timestamp))).append('\t')
                    .append(hit.word).append('\t')
                    .append(safe(hit.sender)).append('\t')
                    .append(safe(hit.packageName)).append('\t')
                    .append(safe(hit.direction));
            if (snippets && !TextUtils.isEmpty(hit.snippet)) {
                txt.append('\t').append(hit.snippet);
            }
            txt.append('\n');
            csv.append(csvCell(iso.format(new Date(hit.timestamp)))).append(',')
                    .append(csvCell(hit.word)).append(',')
                    .append(csvCell(hit.sender)).append(',')
                    .append(csvCell(hit.packageName)).append(',')
                    .append(csvCell(hit.direction)).append(',')
                    .append(csvCell(snip)).append('\n');
        }
        return writePcFiles(context, "language-hits", "Language hits", txt.toString(),
                csv.toString());
    }

    public static boolean exportPeriodPack(Context context, int days) {
        String kind = days >= 30
                ? ReviewReport.KIND_MONTH : ReviewReport.KIND_WEEK;
        JournalFactPackBuilder.FactPack pack = JournalFactPackBuilder.build(context, kind);
        StringBuilder out = new StringBuilder();
        out.append("Inbox Safety Journal — full pack\n");
        out.append(stamp()).append("\n\n");
        out.append(pack.fullText);
        ReviewReport week = new JournalStore(context).latestReport(ReviewReport.KIND_WEEK);
        ReviewReport month = new JournalStore(context).latestReport(ReviewReport.KIND_MONTH);
        if (week != null) {
            out.append("\n\n======== Latest 7-day AI/heuristic review ========\n").append(week.body);
        }
        if (month != null) {
            out.append("\n\n======== Latest 30-day AI/heuristic review ========\n").append(month.body);
        }
        return writePcFiles(context, "safety-journal-pack", "Safety journal pack",
                out.toString(), null);
    }

    /**
     * Writes UTF-8 .txt + .html (and optional .csv) into public Downloads, then shares the .txt.
     */
    private static boolean writePcFiles(Context context, String baseName, String title,
            String plainText, String csvOptional) {
        if (TextUtils.isEmpty(plainText)) {
            Toast.makeText(context, R.string.inbox_ai_export_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        String stem = baseName + "-" + stamp;
        String html = toHtmlDocument(title, plainText);
        Uri txtUri;
        try {
            txtUri = writeDownload(context, stem + ".txt", "text/plain",
                    plainText.getBytes(StandardCharsets.UTF_8));
            writeDownload(context, stem + ".html", "text/html",
                    html.getBytes(StandardCharsets.UTF_8));
            if (!TextUtils.isEmpty(csvOptional)) {
                writeDownload(context, stem + ".csv", "text/csv",
                        csvOptional.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            Toast.makeText(context, R.string.inbox_ai_export_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        if (txtUri == null) {
            Toast.makeText(context, R.string.inbox_ai_export_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        Toast.makeText(context,
                context.getString(R.string.inbox_journal_export_file_done, stem),
                Toast.LENGTH_LONG).show();
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, title);
        share.putExtra(Intent.EXTRA_STREAM, txtUri);
        share.putExtra(Intent.EXTRA_TEXT, context.getString(
                R.string.inbox_journal_export_file_hint, stem));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            context.startActivity(Intent.createChooser(share,
                    context.getString(R.string.inbox_journal_export_share)));
        } catch (Exception ignored) {
            ClipboardManager cm = context.getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(title, plainText));
            }
        }
        return true;
    }

    private static Uri writeDownload(Context context, String displayName, String mime, byte[] bytes)
            throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri uri = context.getContentResolver().insert(collection, values);
            if (uri == null) {
                throw new IllegalStateException("insert failed");
            }
            try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    throw new IllegalStateException("no stream");
                }
                out.write(bytes);
                out.flush();
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            context.getContentResolver().update(uri, values, null, null);
            return uri;
        }
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.exists() && !dir.mkdirs()) {
            dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (dir == null) {
                dir = context.getFilesDir();
            }
        }
        File file = new File(dir, displayName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
            out.flush();
        }
        return Uri.fromFile(file);
    }

    private static String toHtmlDocument(String title, String plain) {
        String escaped = TextUtils.htmlEncode(plain == null ? "" : plain);
        return "<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">"
                + "<title>" + TextUtils.htmlEncode(title) + "</title>"
                + "<style>body{font-family:Segoe UI,Arial,sans-serif;max-width:800px;"
                + "margin:24px auto;padding:0 16px;line-height:1.45;color:#222}"
                + "h1{font-size:1.4rem}</style></head><body>"
                + "<h1>" + TextUtils.htmlEncode(title) + "</h1>"
                + "<pre style=\"white-space:pre-wrap;font-family:inherit\">"
                + escaped + "</pre></body></html>\n";
    }

    private static String stamp() {
        return "Exported: " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                .format(new Date());
    }

    private static String safe(String value) {
        return TextUtils.isEmpty(value) ? "-" : value;
    }

    private static String csvCell(String value) {
        String v = value == null ? "" : value.replace("\"", "\"\"");
        return "\"" + v + "\"";
    }
}
