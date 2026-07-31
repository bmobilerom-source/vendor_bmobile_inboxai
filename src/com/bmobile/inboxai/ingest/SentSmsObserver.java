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

/**
 * Watches {@link Telephony.Sms} for new inbox (IN) and sent (OUT) rows.
 * More reliable than {@code SMS_RECEIVED} ordered broadcasts, which higher-priority
 * receivers (e.g. Find My Device) can abort before Inbox AI runs.
 */
public final class SentSmsObserver {

    private static final String TAG = "InboxSentSms";
    private static final Uri SMS_URI = Telephony.Sms.CONTENT_URI;
    private static final String PREFS = "inbox_sent_sms";
    private static final String KEY_LAST_IN = "last_inbox_id";
    private static final String KEY_LAST_OUT = "last_sent_id";

    private static SentSmsObserver sInstance;
    private final Context mApp;
    private final Handler mHandler;
    private final ContentObserver mObserver;
    private long mLastInboxId;
    private long mLastSentId;

    private SentSmsObserver(Context context) {
        mApp = context.getApplicationContext();
        HandlerThread thread = new HandlerThread("InboxSmsWatch");
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                scanNew();
            }
        };
        mLastInboxId = loadWatermark(KEY_LAST_IN);
        mLastSentId = loadWatermark(KEY_LAST_OUT);
    }

    public static synchronized void start(Context context) {
        if (sInstance == null) {
            sInstance = new SentSmsObserver(context);
        }
        sInstance.register();
    }

    private boolean mRegistered;

    private void register() {
        try {
            if (mApp.checkSelfPermission(android.Manifest.permission.READ_SMS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "READ_SMS not granted — SMS watch inactive until allowed");
                return;
            }
            if (mRegistered) {
                mHandler.post(this::scanNew);
                return;
            }
            mApp.getContentResolver().registerContentObserver(SMS_URI, true, mObserver);
            mRegistered = true;
            mHandler.post(this::scanNew);
            Log.i(TAG, "Registered SMS inbox+sent observer");
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot register SMS observer", e);
        }
    }

    private void scanNew() {
        if (!InboxSettings.isEnabled(mApp)) {
            return;
        }
        seedWatermarksIfNeeded();
        SummaryWorkQueue.init(mApp);
        scanType(Telephony.Sms.MESSAGE_TYPE_INBOX, true);
        if (JournalSettings.isEnabled(mApp) && JournalSettings.ingestOutgoing(mApp)) {
            scanType(Telephony.Sms.MESSAGE_TYPE_SENT, false);
        }
    }

    private void scanType(int smsType, boolean incoming) {
        long watermark = incoming ? mLastInboxId : mLastSentId;
        String[] projection = new String[] {
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE
        };
        String selection = Telephony.Sms.TYPE + "=? AND " + Telephony.Sms._ID + ">?";
        String[] args = new String[] {Integer.toString(smsType), Long.toString(watermark)};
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
                if (incoming) {
                    mLastInboxId = Math.max(mLastInboxId, id);
                } else {
                    mLastSentId = Math.max(mLastSentId, id);
                }
                if (TextUtils.isEmpty(body) && TextUtils.isEmpty(address)) {
                    continue;
                }
                String who = TextUtils.isEmpty(address) ? "Unknown" : address;
                String direction = incoming
                        ? MessageRecord.DIRECTION_IN : MessageRecord.DIRECTION_OUT;
                String keyPrefix = incoming ? "sms_in:" : "sms_out:";
                SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                        InboxSettings.SOURCE_SMS,
                        "sms",
                        who,
                        who,
                        body == null ? "" : body,
                        keyPrefix + id,
                        null,
                        date > 0 ? date : System.currentTimeMillis(),
                        direction));
                if (InboxSettings.diagnostics(mApp)) {
                    Log.i(TAG, (incoming ? "IN" : "OUT") + " sms id=" + id + " from=" + who);
                }
                if (++seen >= 40) {
                    break;
                }
            }
            if (incoming) {
                saveWatermark(KEY_LAST_IN, mLastInboxId);
            } else {
                saveWatermark(KEY_LAST_OUT, mLastSentId);
            }
        } catch (SecurityException e) {
            Log.w(TAG, "SMS query denied", e);
        } catch (Exception e) {
            Log.w(TAG, "SMS scan failed type=" + smsType, e);
        }
    }

    private long loadWatermark(String key) {
        return mApp.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key, -1L);
    }

    private void saveWatermark(String key, long id) {
        mApp.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(key, id).apply();
    }

    /** First run: seed to newest ids so history is not bulk-ingested. */
    private void seedWatermarksIfNeeded() {
        if (mLastInboxId < 0) {
            mLastInboxId = newestId(Telephony.Sms.MESSAGE_TYPE_INBOX);
            saveWatermark(KEY_LAST_IN, mLastInboxId);
            Log.i(TAG, "Seeded inbox SMS watermark id=" + mLastInboxId);
        }
        if (mLastSentId < 0) {
            // Migrate legacy single watermark if present.
            long legacy = mApp.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getLong("last_id", -1L);
            if (legacy >= 0) {
                mLastSentId = legacy;
            } else {
                mLastSentId = newestId(Telephony.Sms.MESSAGE_TYPE_SENT);
            }
            saveWatermark(KEY_LAST_OUT, mLastSentId);
            Log.i(TAG, "Seeded sent SMS watermark id=" + mLastSentId);
        }
    }

    private long newestId(int smsType) {
        try (Cursor c = mApp.getContentResolver().query(SMS_URI,
                new String[] {Telephony.Sms._ID},
                Telephony.Sms.TYPE + "=?",
                new String[] {Integer.toString(smsType)},
                Telephony.Sms._ID + " DESC")) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }
}
