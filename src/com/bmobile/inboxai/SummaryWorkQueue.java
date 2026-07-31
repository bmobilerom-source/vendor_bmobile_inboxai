/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai;

/** Background worker for ingest + heuristic summary. */
public final class SummaryWorkQueue {

    private static SummaryPipeline sPipeline;

    private SummaryWorkQueue() {}

    public static void init(android.content.Context context) {
        if (sPipeline == null) {
            sPipeline = new SummaryPipeline(context.getApplicationContext());
        }
    }

    public static void submit(SummaryPipeline.IngestRequest request) {
        if (sPipeline == null) {
            return;
        }
        sPipeline.submit(request);
    }
}
