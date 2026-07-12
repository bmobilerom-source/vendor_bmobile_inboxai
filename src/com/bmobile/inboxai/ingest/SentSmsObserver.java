/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Telephony;
import android.text.TextUtils;
import android.util.Log;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.SummaryPipeline;
import com.bmobile.inboxai.SummaryWorkQueue;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.journal.JournalSettings;

/** Watches the SMS Sent box for outgoing texts (parent journal scope). */
public final class SentSmsObserver {

    private static final String TAG = "InboxSentSms";
    private static final Uri SMS_URI = Telephony.Sms.CONTENT_URI;

    private static SentSmsObserver sInstance;
    private final Context mApp;
    private final Handler mHandler;
    private final ContentObserver mObserver;
    private long mLastSeenId;

    private SentSmsObserver(Context context) {
        mApp = context.getApplicationContext();
        HandlerThread thread = new HandlerThread("InboxSentSms");
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                scanSent();
            }
        };
        mLastSeenId = loadWatermark();
    }

    public static synchronized void start(Context context) {
        if (sInstance == null) {
            sInstance = new SentSmsObserver(context);
        }
        sInstance.register();
    }

    private void register() {
        try {
            if (mApp.checkSelfPermission(android.Manifest.permission.READ_SMS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "READ_SMS not granted — outgoing SMS watch inactive until allowed");
                return;
            }
            mApp.getContentResolver().registerContentObserver(SMS_URI, true, mObserver);
            mHandler.post(this::scanSent);
            Log.i(TAG, "Registered SMS sent observer");
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot register SMS observer", e);
        }
    }

    private void scanSent() {
        if (!InboxSettings.isEnabled(mApp) || !JournalSettings.isEnabled(mApp)
                || !JournalSettings.ingestOutgoing(mApp)) {
            return;
        }
        seedWatermarkIfNeeded();
        SummaryWorkQueue.init(mApp);
        String[] projection = new String[] {
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE
        };
        String selection = Telephony.Sms.TYPE + "=? AND " + Telephony.Sms._ID + ">?";
        String[] args = new String[] {
                Integer.toString(Telephony.Sms.MESSAGE_TYPE_SENT),
                Long.toString(mLastSeenId)
        };
        int seen = 0;
        try (Cursor c = mApp.getContentResolver().query(SMS_URI, projection, selection, args,
                Telephony.Sms._ID + " ASC")) {
            if (c == null) {
                return;
            }
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String address = c.getString(1);
                String body = c.getString(2);
                long date = c.getLong(3);
                mLastSeenId = Math.max(mLastSeenId, id);
                if (TextUtils.isEmpty(body) && TextUtils.isEmpty(address)) {
                    continue;
                }
                String who = TextUtils.isEmpty(address) ? "Unknown" : address;
                SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                        InboxSettings.SOURCE_SMS,
                        "sms",
                        who,
                        who,
                        body == null ? "" : body,
                        "sms_out:" + id,
                        null,
                        date > 0 ? date : System.currentTimeMillis(),
                        MessageRecord.DIRECTION_OUT));
                if (++seen >= 40) {
                    break;
                }
            }
            saveWatermark(mLastSeenId);
        } catch (SecurityException e) {
            Log.w(TAG, "SMS query denied", e);
        } catch (Exception e) {
            Log.w(TAG, "SMS scan failed", e);
        }
    }

    private long loadWatermark() {
        return mApp.getSharedPreferences("inbox_sent_sms", Context.MODE_PRIVATE)
                .getLong("last_id", -1L);
    }

    private void saveWatermark(long id) {
        mApp.getSharedPreferences("inbox_sent_sms", Context.MODE_PRIVATE)
                .edit().putLong("last_id", id).apply();
    }

    /** First run: seed watermark to newest sent id so history is not bulk-ingested. */
    private void seedWatermarkIfNeeded() {
        if (mLastSeenId >= 0) {
            return;
        }
        try (Cursor c = mApp.getContentResolver().query(SMS_URI,
                new String[] {Telephony.Sms._ID},
                Telephony.Sms.TYPE + "=?",
                new String[] {Integer.toString(Telephony.Sms.MESSAGE_TYPE_SENT)},
                Telephony.Sms._ID + " DESC")) {
            if (c != null && c.moveToFirst()) {
                mLastSeenId = c.getLong(0);
            } else {
                mLastSeenId = 0;
            }
            saveWatermark(mLastSeenId);
            Log.i(TAG, "Seeded sent SMS watermark id=" + mLastSeenId);
        } catch (Exception e) {
            mLastSeenId = 0;
            saveWatermark(0);
        }
    }
}
