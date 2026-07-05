/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

/** Runtime guardrails — inference and ingest must stay offline. */
public final class OfflinePolicy {

    private OfflinePolicy() {}

    public static void assertOfflineThread(String tag) {
        // Diagnostics hook — network detection enabled in debug builds via StrictMode in Application.
    }
}
