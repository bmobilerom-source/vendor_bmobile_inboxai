/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.download;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/** Loads verified model entries from bundled assets/model_catalog.json. */
public final class ModelCatalog {

    private static final String TAG = "ModelCatalog";
    private static final String ASSET_PATH = "model_catalog.json";

    private ModelCatalog() {}

    public static ModelEntry getForMode(Context context, int mode) {
        for (ModelEntry entry : loadAll(context)) {
            if (entry.mode == mode) {
                return entry;
            }
        }
        return null;
    }

    public static List<ModelEntry> loadAll(Context context) {
        List<ModelEntry> entries = new ArrayList<>();
        try (InputStream in = context.getAssets().open(ASSET_PATH);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONArray models = root.getJSONArray("models");
            for (int i = 0; i < models.length(); i++) {
                entries.add(ModelEntry.fromJson(models.getJSONObject(i)));
            }
        } catch (IOException | JSONException e) {
            Log.e(TAG, "Failed to load model catalog", e);
        }
        return entries;
    }

    public static final class ModelEntry {
        public final String id;
        public final int mode;
        public final String label;
        public final String filename;
        public final String url;
        public final List<String> mirrorUrls;
        public final String sha256;
        public final long sizeBytes;
        public final int contextSize;
        public final int maxTokens;
        public final String promptFamily;
        public final float temperature;
        /** Minimum device RAM (MB) to offer in Settings; 0 = any device. */
        public final int minRamMb;

        ModelEntry(String id, int mode, String label, String filename, String url,
                List<String> mirrorUrls, String sha256, long sizeBytes, int contextSize,
                int maxTokens, String promptFamily, float temperature, int minRamMb) {
            this.id = id;
            this.mode = mode;
            this.label = label;
            this.filename = filename;
            this.url = url;
            this.mirrorUrls = mirrorUrls == null
                    ? Collections.<String>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(mirrorUrls));
            this.sha256 = sha256;
            this.sizeBytes = sizeBytes;
            this.contextSize = contextSize;
            this.maxTokens = maxTokens;
            this.promptFamily = promptFamily;
            this.temperature = temperature;
            this.minRamMb = minRamMb;
        }

        /** Primary + catalog mirrors + auto hf-mirror twin for Hugging Face hosts. */
        public List<String> allUrls() {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            addUrl(out, url);
            for (String mirror : mirrorUrls) {
                addUrl(out, mirror);
            }
            return new ArrayList<>(out);
        }

        private static void addUrl(LinkedHashSet<String> out, String candidate) {
            if (TextUtils.isEmpty(candidate)) {
                return;
            }
            out.add(candidate);
            String twin = toHfMirror(candidate);
            if (twin != null) {
                out.add(twin);
            }
        }

        public static String toHfMirror(String sourceUrl) {
            if (TextUtils.isEmpty(sourceUrl)) {
                return null;
            }
            if (sourceUrl.contains("://huggingface.co/")) {
                return sourceUrl.replace("://huggingface.co/", "://hf-mirror.com/");
            }
            if (sourceUrl.contains("://www.huggingface.co/")) {
                return sourceUrl.replace("://www.huggingface.co/", "://hf-mirror.com/");
            }
            return null;
        }

        static ModelEntry fromJson(JSONObject obj) throws JSONException {
            String family = obj.optString("prompt_family", "chatml");
            float temp = (float) obj.optDouble("temperature", 0.4d);
            int minRamMb = obj.optInt("min_ram_mb", 0);
            List<String> mirrors = new ArrayList<>();
            JSONArray mirrorArr = obj.optJSONArray("mirror_urls");
            if (mirrorArr != null) {
                for (int i = 0; i < mirrorArr.length(); i++) {
                    String m = mirrorArr.optString(i, "");
                    if (!TextUtils.isEmpty(m)) {
                        mirrors.add(m);
                    }
                }
            }
            return new ModelEntry(
                    obj.getString("id"),
                    obj.getInt("mode"),
                    obj.getString("label"),
                    obj.getString("filename"),
                    obj.getString("url"),
                    mirrors,
                    obj.getString("sha256"),
                    obj.getLong("size_bytes"),
                    obj.getInt("context_size"),
                    obj.getInt("max_tokens"),
                    family,
                    temp,
                    minRamMb);
        }

        public boolean hasPinnedSha256() {
            return sha256 != null
                    && !sha256.isEmpty()
                    && !sha256.startsWith("REPLACE_WITH");
        }
    }
}
