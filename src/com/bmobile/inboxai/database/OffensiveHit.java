/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.database;

public final class OffensiveHit {
    public long id;
    public long timestamp;
    public String word;
    public String packageName;
    public String sender;
    public String direction;
    public long messageId;
    public String snippet;
}
