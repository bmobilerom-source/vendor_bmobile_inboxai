/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

public final class MessageRecord {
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
}
