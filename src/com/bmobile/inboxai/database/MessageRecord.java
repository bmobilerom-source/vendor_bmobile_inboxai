/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

public final class MessageRecord {
    public static final int URGENCY_LOW = 0;
    public static final int URGENCY_NORMAL = 1;
    public static final int URGENCY_ACTION = 2;
    public static final int URGENCY_URGENT = 3;

    public static final String DIRECTION_IN = "IN";
    public static final String DIRECTION_OUT = "OUT";

    public long id;
    public String sourceType;
    public String packageName;
    public String sender;
    public String title;
    public String rawBody;
    public String summary;
    public long timestamp;
    public String sourceKey;
    public String contentHash;
    public boolean saved;
    public long savedAt;
    public int urgency;
    public String threadKey;
    public String notificationKey;
    public boolean handled;
    public long snoozedUntil;
    public int callCount;
    /** {@link #DIRECTION_IN} or {@link #DIRECTION_OUT}. */
    public String direction = DIRECTION_IN;
}
