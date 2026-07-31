/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.privacy;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;

/**
 * Device-credential / biometric gate for Safety Journal (parent lock).
 * Uses the system lock screen — no separate PIN store in the app.
 */
public final class JournalParentGate {

    public static final int REQUEST_CONFIRM = 7101;

    private JournalParentGate() {}

    /** {@code null} when the device has no secure lock screen. */
    public static Intent createConfirmIntent(Context context) {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        if (km == null) {
            return null;
        }
        return km.createConfirmDeviceCredentialIntent(
                context.getString(com.bmobile.inboxai.R.string.inbox_journal_parent_lock_title),
                context.getString(com.bmobile.inboxai.R.string.inbox_journal_parent_lock_subtitle));
    }

    public static boolean deviceHasSecureLock(Context context) {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceSecure();
    }
}
