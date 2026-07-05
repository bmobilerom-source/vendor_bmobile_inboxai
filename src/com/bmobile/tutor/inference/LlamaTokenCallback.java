/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.tutor.inference;

/** Receives streamed tokens from llama.cpp JNI. */
public interface LlamaTokenCallback {
    void onToken(String token);
    boolean isCancelled();
}
