/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

import android.app.NotificationManager;
import android.content.Context;
import android.os.PowerManager;
import android.provider.Settings;

public final class InboxContextGate {

    private InboxContextGate() {}

    public static boolean shouldSkipIngest(Context context) {
        if (gateScreenOffOnly(context) && isScreenOn(context)) {
            return true;
        }
        return gateDndOnly(context) && !isDndActive(context);
    }

    public static boolean gateScreenOffOnly(Context context) {
        return Settings.System.getInt(context.getContentResolver(),
                InboxSettings.KEY_GATE_SCREEN_OFF, 0) == 1;
    }

    public static boolean gateDndOnly(Context context) {
        return Settings.System.getInt(context.getContentResolver(),
                InboxSettings.KEY_GATE_DND, 0) == 1;
    }

    private static boolean isScreenOn(Context context) {
        PowerManager pm = context.getSystemService(PowerManager.class);
        return pm != null && pm.isInteractive();
    }

    private static boolean isDndActive(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return false;
        }
        return nm.getCurrentInterruptionFilter()
                != NotificationManager.INTERRUPTION_FILTER_ALL;
    }
}
