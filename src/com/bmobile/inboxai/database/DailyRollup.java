/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

public final class DailyRollup {
    public String dayKey;
    public String packageName;
    public int inCount;
    public int outCount;
    public int urgentCount;
    public int hitCount;

    public int totalCount() {
        return inCount + outCount;
    }
}
