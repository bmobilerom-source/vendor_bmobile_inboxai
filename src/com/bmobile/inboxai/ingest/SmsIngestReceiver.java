/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ingest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.text.TextUtils;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.SummaryPipeline;
import com.bmobile.inboxai.SummaryWorkQueue;

public final class SmsIngestReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !InboxSettings.isEnabled(context)) {
            return;
        }
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) {
            return;
        }
        Bundle bundle = intent.getExtras();
        if (bundle == null) {
            return;
        }
        Object[] pdus = (Object[]) bundle.get("pdus");
        if (pdus == null || pdus.length == 0) {
            return;
        }
        String format = bundle.getString("format");
        StringBuilder body = new StringBuilder();
        String sender = "";
        long ts = System.currentTimeMillis();
        for (Object pdu : pdus) {
            SmsMessage message = SmsMessage.createFromPdu((byte[]) pdu, format);
            if (message == null) {
                continue;
            }
            if (TextUtils.isEmpty(sender)) {
                sender = message.getDisplayOriginatingAddress();
            }
            body.append(message.getMessageBody());
            ts = message.getTimestampMillis();
        }
        SummaryWorkQueue.submit(new SummaryPipeline.IngestRequest(
                InboxSettings.SOURCE_SMS,
                "sms",
                sender,
                sender,
                body.toString(),
                "sms:" + sender,
                ts));
    }
}
