/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.util.Calendar;

public final class InboxDigestScheduler {

    private static final String TAG = "InboxDigest";
    private static final int REQ_MORNING = 7001;
    private static final int REQ_EVENING = 7002;

    private InboxDigestScheduler() {}

    public static void reschedule(Context context) {
        cancel(context);
        if (!InboxSettings.digestEnabled(context)) {
            return;
        }
        scheduleHour(context, InboxSettings.digestMorningHour(context), REQ_MORNING, "morning");
        scheduleHour(context, InboxSettings.digestEveningHour(context), REQ_EVENING, "evening");
    }

    private static void scheduleHour(Context context, int hour, int requestCode, String slot) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        Intent intent = new Intent(context, InboxDigestReceiver.class);
        intent.setAction(InboxSettings.ACTION_DIGEST_ALARM);
        intent.putExtra("slot", slot);
        PendingIntent pi = PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY, pi);
        Log.d(TAG, "Scheduled " + slot + " digest at hour " + hour);
    }

    public static void cancel(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        for (int code : new int[] {REQ_MORNING, REQ_EVENING}) {
            Intent intent = new Intent(context, InboxDigestReceiver.class);
            intent.setAction(InboxSettings.ACTION_DIGEST_ALARM);
            PendingIntent pi = PendingIntent.getBroadcast(context, code, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
        }
    }
}
