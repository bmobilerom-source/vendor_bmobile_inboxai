/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.app.Activity;
import android.app.Application;

/**
 * Keeps Inbox AI / Safety Journal on the fixed System AI blue tokens.
 * Monet DynamicColors made toggles/surfaces purple and hurt contrast.
 */
public final class InboxTheme {

    private InboxTheme() {}

    public static void applyToApplication(Application app) {
        // Fixed Theme.InboxJournal / colors — do not apply Monet.
    }

    public static void applyActivityTheme(Activity activity) {
        // Fixed theme from manifest / setTheme — do not apply Monet.
    }
}
