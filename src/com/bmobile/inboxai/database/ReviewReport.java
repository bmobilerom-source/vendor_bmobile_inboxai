/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

public final class ReviewReport {
    public static final String KIND_WEEK = "WEEK";
    public static final String KIND_MONTH = "MONTH";
    public static final String SOURCE_AI = "AI";
    public static final String SOURCE_HEURISTIC = "HEURISTIC";

    public long id;
    public String kind;
    public long periodStart;
    public long periodEnd;
    public String title;
    public String body;
    public String source;
    public long createdAt;
    public boolean pinned;
}
