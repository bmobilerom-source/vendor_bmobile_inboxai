/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.journal;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.bmobile.inboxai.database.ReviewReport;

import java.util.Calendar;

public final class JournalReportScheduler {

    private static final String TAG = "InboxJournal";
    private static final int REQ_WEEKLY = 7201;
    private static final int REQ_MONTHLY = 7202;

    private JournalReportScheduler() {}

    public static void reschedule(Context context) {
        cancel(context);
        if (!JournalSettings.isEnabled(context)) {
            return;
        }
        if (JournalSettings.weeklyEnabled(context)) {
            scheduleWeekly(context);
        }
        if (JournalSettings.monthlyEnabled(context)) {
            scheduleMonthly(context);
        }
    }

    private static void scheduleWeekly(Context context) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, JournalSettings.hour(context));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int want = JournalSettings.weekday(context); // Calendar.SUNDAY=1 ... 
        int mapped = want;
        if (mapped < Calendar.SUNDAY || mapped > Calendar.SATURDAY) {
            mapped = Calendar.MONDAY;
        }
        while (cal.get(Calendar.DAY_OF_WEEK) != mapped
                || cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        Intent intent = new Intent(context, JournalReportReceiver.class);
        intent.setAction(JournalSettings.ACTION_JOURNAL_ALARM);
        intent.putExtra(JournalSettings.EXTRA_KIND, ReviewReport.KIND_WEEK);
        PendingIntent pi = PendingIntent.getBroadcast(context, REQ_WEEKLY, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY * 7, pi);
        Log.d(TAG, "Scheduled weekly journal");
    }

    private static void scheduleMonthly(Context context) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, JournalSettings.hour(context));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.DAY_OF_MONTH, 1);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.MONTH, 1);
        }
        Intent intent = new Intent(context, JournalReportReceiver.class);
        intent.setAction(JournalSettings.ACTION_JOURNAL_ALARM);
        intent.putExtra(JournalSettings.EXTRA_KIND, ReviewReport.KIND_MONTH);
        PendingIntent pi = PendingIntent.getBroadcast(context, REQ_MONTHLY, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        // Approximate monthly with 30-day repeat; receiver also gates by last run.
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY * 30, pi);
        Log.d(TAG, "Scheduled monthly journal");
    }

    public static void cancel(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        for (int code : new int[] {REQ_WEEKLY, REQ_MONTHLY}) {
            Intent intent = new Intent(context, JournalReportReceiver.class);
            intent.setAction(JournalSettings.ACTION_JOURNAL_ALARM);
            PendingIntent pi = PendingIntent.getBroadcast(context, code, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
        }
    }
}
